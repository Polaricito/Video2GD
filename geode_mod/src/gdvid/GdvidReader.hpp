#pragma once

#include <Geode/Result.hpp>
#include <cstdint>
#include <filesystem>
#include <string>
#include <vector>

namespace vgd {

enum class GdvidMode : uint8_t {
    RuntimeRgb = 0,
    VanillaRgb = 1,
    VanillaRects = 2,
};

struct GdvidRect {
    uint16_t x = 0;
    uint16_t y = 0;
    uint16_t w = 0;
    uint16_t h = 0;
    uint8_t colorIdx = 0;
};

struct GdvidRgbColor {
    uint8_t r = 0;
    uint8_t g = 0;
    uint8_t b = 0;
};

struct FrameSlice {
    size_t offset = 0;
    size_t length = 0;
};

struct GdvidFile {
    uint16_t version = 1;
    GdvidMode mode = GdvidMode::RuntimeRgb;
    uint8_t flags = 0;
    uint16_t width = 0;
    uint16_t height = 0;
    float fps = 15.0f;
    uint32_t frameCount = 0;
    uint16_t pixelObjectId = 211;
    uint16_t paletteSize = 0;
    uint8_t deltaThreshold = 12;

    std::string name;
    std::vector<uint8_t> audioMp3;
    std::vector<GdvidRgbColor> palette;

    // Modes 0 & 1 uncompressed: frameCount * width * height * 3 bytes (row-major top-to-bottom RGB)
    std::vector<uint8_t> rgbFrames;

    // Mode 0 on-demand RLE storage to keep RAM usage low on long/high-res videos
    bool rgbIsCompressed = false;
    std::vector<uint8_t> compressedRgbBlob;
    std::vector<FrameSlice> frameSlices;

    // Mode 2: frameCount vectors of merged rectangles
    std::vector<std::vector<GdvidRect>> rectFrames;

    bool hasAudio() const { return !audioMp3.empty(); }
    float durationSeconds() const {
        return fps > 0.0f ? static_cast<float>(frameCount) / fps : 0.0f;
    }

    bool decodeRgbFrame(uint32_t frameIdx, std::vector<uint8_t>& outRgb) const;
};

geode::Result<GdvidFile> loadGdvidFromFile(
    std::filesystem::path const& path,
    bool keepCompressedForRuntime = false
);

std::filesystem::path getManagedVideoPath(std::string const& videoId);
std::filesystem::path getManagedAudioPath(std::string const& videoId);

geode::Result<std::string> installManagedAssets(
    std::filesystem::path const& sourcePath,
    GdvidFile const& file
);

} // namespace vgd
