#include "GdvidReader.hpp"

#include <Geode/loader/Mod.hpp>
#include <Geode/utils/file.hpp>
#include <algorithm>
#include <cctype>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <sstream>

using namespace geode::prelude;

namespace vgd {

namespace {

constexpr char kMagic[8] = {'G', 'D', 'V', 'I', 'D', '0', '0', '1'};
constexpr uint8_t kFlagRleRgb = 1 << 1;

template <typename T>
bool readPod(std::vector<uint8_t> const& buf, size_t& offset, T& out) {
    if (offset + sizeof(T) > buf.size()) return false;
    std::memcpy(&out, buf.data() + offset, sizeof(T));
    offset += sizeof(T);
    return true;
}

bool decodeRgbRleFrame(
    uint8_t const* src,
    size_t srcLen,
    size_t expectedPixels,
    uint8_t* dst
) {
    size_t pos = 0;
    size_t outPix = 0;
    while (pos < srcLen) {
        uint8_t ctrl = src[pos++];
        if (ctrl < 128) {
            size_t count = static_cast<size_t>(ctrl) + 1;
            size_t bytesNeeded = count * 3;
            if (pos + bytesNeeded > srcLen || outPix + count > expectedPixels) {
                return false;
            }
            std::memcpy(dst + outPix * 3, src + pos, bytesNeeded);
            pos += bytesNeeded;
            outPix += count;
        } else {
            size_t count = static_cast<size_t>(ctrl - 128) + 2;
            if (pos + 3 > srcLen || outPix + count > expectedPixels) {
                return false;
            }
            uint8_t r = src[pos];
            uint8_t g = src[pos + 1];
            uint8_t b = src[pos + 2];
            pos += 3;
            for (size_t i = 0; i < count; ++i) {
                size_t idx = (outPix + i) * 3;
                dst[idx] = r;
                dst[idx + 1] = g;
                dst[idx + 2] = b;
            }
            outPix += count;
        }
    }
    return outPix == expectedPixels;
}

std::string sanitizeStem(std::string const& input) {
    std::string out;
    out.reserve(input.size());
    for (unsigned char ch : input) {
        if (std::isalnum(ch) || ch == '_' || ch == '-') {
            out.push_back(static_cast<char>(std::tolower(ch)));
        } else if (ch == ' ') {
            out.push_back('_');
        }
    }
    if (out.empty()) out = "video";
    if (out.size() > 28) out.resize(28);
    return out;
}

uint32_t fnv1aHash(uint8_t const* data, size_t len) {
    uint32_t h = 2166136261u;
    for (size_t i = 0; i < len; ++i) {
        h ^= data[i];
        h *= 16777619u;
    }
    return h;
}

} // namespace

bool GdvidFile::decodeRgbFrame(uint32_t frameIdx, std::vector<uint8_t>& outRgb) const {
    if (frameIdx >= frameCount) return false;
    const size_t pixelsPerFrame = static_cast<size_t>(width) * static_cast<size_t>(height);
    const size_t bytesPerFrame = pixelsPerFrame * 3;
    outRgb.resize(bytesPerFrame);

    if (rgbIsCompressed) {
        if (frameIdx >= frameSlices.size()) return false;
        auto const& sl = frameSlices[frameIdx];
        if (sl.offset + sl.length > compressedRgbBlob.size()) return false;
        return decodeRgbRleFrame(
            compressedRgbBlob.data() + sl.offset,
            sl.length,
            pixelsPerFrame,
            outRgb.data()
        );
    }

    const size_t off = static_cast<size_t>(frameIdx) * bytesPerFrame;
    if (off + bytesPerFrame > rgbFrames.size()) return false;
    std::memcpy(outRgb.data(), rgbFrames.data() + off, bytesPerFrame);
    return true;
}

Result<GdvidFile> loadGdvidFromFile(
    std::filesystem::path const& path,
    bool keepCompressedForRuntime
) {
    std::ifstream ifs(path, std::ios::binary | std::ios::ate);
    if (!ifs.is_open()) {
        return Err("No se pudo abrir el archivo .gdvid");
    }
    auto endPos = ifs.tellg();
    if (endPos < 32) {
        return Err("El archivo es demasiado pequeño para ser un .gdvid válido");
    }
    std::vector<uint8_t> raw(static_cast<size_t>(endPos));
    ifs.seekg(0, std::ios::beg);
    if (!ifs.read(reinterpret_cast<char*>(raw.data()), static_cast<std::streamsize>(raw.size()))) {
        return Err("Error leyendo el archivo .gdvid");
    }

    if (std::memcmp(raw.data(), kMagic, sizeof(kMagic)) != 0) {
        return Err("Encabezado inválido (no es GDVID001)");
    }

    size_t offset = 8;
    GdvidFile out;
    uint8_t modeRaw = 0;
    uint8_t reserved[3] = {0, 0, 0};

    if (!readPod(raw, offset, out.version) ||
        !readPod(raw, offset, modeRaw) ||
        !readPod(raw, offset, out.flags) ||
        !readPod(raw, offset, out.width) ||
        !readPod(raw, offset, out.height) ||
        !readPod(raw, offset, out.fps) ||
        !readPod(raw, offset, out.frameCount) ||
        !readPod(raw, offset, out.pixelObjectId) ||
        !readPod(raw, offset, out.paletteSize) ||
        !readPod(raw, offset, out.deltaThreshold) ||
        !readPod(raw, offset, reserved)) {
        return Err("Encabezado .gdvid truncado");
    }

    if (out.version != 1) {
        return Err("Versión de .gdvid no soportada: {}", out.version);
    }
    if (modeRaw > 2) {
        return Err("Modo de .gdvid desconocido: {}", modeRaw);
    }
    out.mode = static_cast<GdvidMode>(modeRaw);

    if (out.width == 0 || out.height == 0 || out.frameCount == 0 || out.fps <= 0.0f) {
        return Err("Dimensiones, FPS o frameCount inválidos en .gdvid");
    }

    uint16_t nameLen = 0;
    if (!readPod(raw, offset, nameLen) || offset + nameLen > raw.size()) {
        return Err("Metadatos de nombre truncados");
    }
    out.name.assign(reinterpret_cast<char const*>(raw.data() + offset), nameLen);
    offset += nameLen;

    uint32_t audioLen = 0;
    if (!readPod(raw, offset, audioLen) || offset + audioLen > raw.size()) {
        return Err("Audio MP3 embebido truncado");
    }
    if (audioLen > 0) {
        out.audioMp3.assign(raw.begin() + offset, raw.begin() + offset + audioLen);
        offset += audioLen;
    }

    if (out.paletteSize > 0) {
        if (offset + static_cast<size_t>(out.paletteSize) * 3 > raw.size()) {
            return Err("Paleta de colores truncada");
        }
        out.palette.resize(out.paletteSize);
        for (uint16_t i = 0; i < out.paletteSize; ++i) {
            out.palette[i] = {raw[offset], raw[offset + 1], raw[offset + 2]};
            offset += 3;
        }
    }

    if (out.mode == GdvidMode::VanillaRects) {
        out.rectFrames.resize(out.frameCount);
        for (uint32_t f = 0; f < out.frameCount; ++f) {
            uint32_t rectCount = 0;
            if (!readPod(raw, offset, rectCount)) {
                return Err("Conteo de rectángulos truncado en frame {}", f);
            }
            if (offset + static_cast<size_t>(rectCount) * 9 > raw.size()) {
                return Err("Datos de rectángulos truncados en frame {}", f);
            }
            auto& rects = out.rectFrames[f];
            rects.resize(rectCount);
            for (uint32_t j = 0; j < rectCount; ++j) {
                readPod(raw, offset, rects[j].x);
                readPod(raw, offset, rects[j].y);
                readPod(raw, offset, rects[j].w);
                readPod(raw, offset, rects[j].h);
                readPod(raw, offset, rects[j].colorIdx);
            }
        }
        return Ok(std::move(out));
    }

    const size_t pixelsPerFrame = static_cast<size_t>(out.width) * static_cast<size_t>(out.height);
    const size_t bytesPerFrame = pixelsPerFrame * 3;
    const bool useRle = (out.flags & kFlagRleRgb) != 0;

    if (keepCompressedForRuntime && out.mode == GdvidMode::RuntimeRgb && useRle) {
        out.rgbIsCompressed = true;
        out.frameSlices.resize(out.frameCount);
        const size_t payloadStart = offset;
        size_t scan = offset;
        for (uint32_t f = 0; f < out.frameCount; ++f) {
            uint32_t byteLen = 0;
            if (!readPod(raw, scan, byteLen) || scan + byteLen > raw.size()) {
                return Err("Frame RLE truncado en índice {}", f);
            }
            out.frameSlices[f] = {scan - payloadStart, byteLen};
            scan += byteLen;
        }
        out.compressedRgbBlob.assign(raw.begin() + payloadStart, raw.begin() + scan);
        return Ok(std::move(out));
    }

    out.rgbFrames.resize(static_cast<size_t>(out.frameCount) * bytesPerFrame);
    for (uint32_t f = 0; f < out.frameCount; ++f) {
        uint8_t* dst = out.rgbFrames.data() + static_cast<size_t>(f) * bytesPerFrame;
        if (useRle) {
            uint32_t byteLen = 0;
            if (!readPod(raw, offset, byteLen) || offset + byteLen > raw.size()) {
                return Err("Frame RLE truncado en índice {}", f);
            }
            if (!decodeRgbRleFrame(raw.data() + offset, byteLen, pixelsPerFrame, dst)) {
                return Err("Error al decodificar RLE en frame {}", f);
            }
            offset += byteLen;
        } else {
            if (offset + bytesPerFrame > raw.size()) {
                return Err("Frame RGB crudo truncado en índice {}", f);
            }
            std::memcpy(dst, raw.data() + offset, bytesPerFrame);
            offset += bytesPerFrame;
        }
    }

    return Ok(std::move(out));
}

std::filesystem::path getManagedVideoPath(std::string const& videoId) {
    return std::filesystem::path(Mod::get()->getSaveDir().string()) / "videos" / (videoId + ".gdvid");
}

std::filesystem::path getManagedAudioPath(std::string const& videoId) {
    return std::filesystem::path(Mod::get()->getSaveDir().string()) / "audio" / (videoId + ".mp3");
}

Result<std::string> installManagedAssets(
    std::filesystem::path const& sourcePath,
    GdvidFile const& file
) {
    std::ifstream ifs(sourcePath, std::ios::binary | std::ios::ate);
    if (!ifs.is_open()) {
        return Err("No se pudo leer el archivo origen .gdvid");
    }
    auto len = static_cast<size_t>(ifs.tellg());
    std::vector<uint8_t> bytes(len);
    ifs.seekg(0, std::ios::beg);
    ifs.read(reinterpret_cast<char*>(bytes.data()), static_cast<std::streamsize>(len));

    uint32_t hash = fnv1aHash(bytes.data(), bytes.size());
    std::ostringstream oss;
    oss << sanitizeStem(file.name.empty() ? sourcePath.stem().string() : file.name)
        << "_" << std::hex << std::setw(8) << std::setfill('0') << hash;
    std::string videoId = oss.str();

    auto dstVid = getManagedVideoPath(videoId);
    std::error_code ec;
    std::filesystem::create_directories(dstVid.parent_path(), ec);
    if (ec) {
        return Err("No se pudo crear la carpeta de videos del mod: {}", ec.message());
    }

    {
        std::ofstream ofs(dstVid, std::ios::binary | std::ios::trunc);
        if (!ofs.is_open()) {
            return Err("No se pudo copiar .gdvid a la carpeta del mod");
        }
        ofs.write(reinterpret_cast<char const*>(bytes.data()), static_cast<std::streamsize>(bytes.size()));
    }

    if (!file.audioMp3.empty()) {
        auto dstAud = getManagedAudioPath(videoId);
        std::filesystem::create_directories(dstAud.parent_path(), ec);
        if (!ec) {
            std::ofstream aofs(dstAud, std::ios::binary | std::ios::trunc);
            if (aofs.is_open()) {
                aofs.write(
                    reinterpret_cast<char const*>(file.audioMp3.data()),
                    static_cast<std::streamsize>(file.audioMp3.size())
                );
            }
        }
    }

    return Ok(std::move(videoId));
}

} // namespace vgd
