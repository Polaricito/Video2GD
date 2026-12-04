#include "LevelBuilder.hpp"

#include <Geode/binding/EditorUI.hpp>
#include <Geode/binding/GJSpriteColor.hpp>
#include <Geode/binding/GameObject.hpp>
#include <Geode/binding/LocalLevelManager.hpp>
#include <Geode/cocos/support/zip_support/ZipUtils.h>
#include <Geode/utils/cocos.hpp>
#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <fstream>
#include <iomanip>
#include <sstream>
#include <utility>

using namespace geode::prelude;

namespace vgd {

namespace {

constexpr float kBlockSize = 30.0f;
constexpr float kPlayer1xSpeed = 311.58f;
constexpr float kBaseViewportWidth = 480.0f;
constexpr float kBaseViewportHeight = 270.0f;
constexpr float kShowcaseCenterX = 450.0f;
constexpr float kShowcaseCenterY = 450.0f;
// GD renders m_objectLayer shifted +90 units above ground (y=0), so Static Camera targets Y + 90
constexpr float kGroundCameraOffsetY = 90.0f;
constexpr float kTriggerStartX = 0.0f;

std::string fmtFloat(float v) {
    std::ostringstream oss;
    oss << std::fixed << std::setprecision(4) << v;
    std::string s = oss.str();
    auto dot = s.find('.');
    if (dot != std::string::npos) {
        while (!s.empty() && s.back() == '0') s.pop_back();
        if (!s.empty() && s.back() == '.') s.pop_back();
    }
    if (s == "-0") return "0";
    return s;
}

std::string transliterateForGdFont(std::string input) {
    static constexpr std::pair<char const*, char const*> kMap[] = {
        {"á", "a"}, {"é", "e"}, {"í", "i"}, {"ó", "o"}, {"ú", "u"},
        {"ü", "u"}, {"ñ", "n"}, {"Á", "A"}, {"É", "E"}, {"Í", "I"},
        {"Ó", "O"}, {"Ú", "U"}, {"Ü", "U"}, {"Ñ", "N"}, {"¡", ""},
        {"¿", ""}, {"×", "x"},
    };
    for (auto const& [from, to] : kMap) {
        size_t pos = 0;
        std::string_view fv(from);
        std::string_view tv(to);
        while ((pos = input.find(fv, pos)) != std::string::npos) {
            input.replace(pos, fv.size(), tv);
            pos += tv.size();
        }
    }
    std::string ascii;
    ascii.reserve(input.size());
    for (unsigned char ch : input) {
        if (ch >= 32 && ch <= 126) {
            ascii.push_back(static_cast<char>(ch));
        }
    }
    return ascii.empty() ? "Video2GD" : ascii;
}

int levelLengthFromSeconds(float seconds) {
    if (seconds < 10.0f) return 0;   // Tiny
    if (seconds < 30.0f) return 1;   // Short
    if (seconds < 60.0f) return 2;   // Medium
    if (seconds < 120.0f) return 3;  // Long
    return 4;                        // XL
}

std::string buildDefaultLevelHeader() {
    // Black BG (1000), dark ground (1001), cube 1x speed, dark line
    return "kS38,1_0_2_0_3_0_11_255_12_255_13_255_4_-1_6_1000_7_1_15_1_18_0_8_1|"
           "1_0_2_0_3_0_11_255_12_255_13_255_4_-1_6_1001_7_1_15_1_18_0_8_1|"
           "1_0_2_0_3_0_11_255_12_255_13_255_4_-1_6_1009_7_1_15_1_18_0_8_1|"
           ",kA13,0,kA15,0,kA16,0,kA14,,kA6,0,kA7,0,kA25,0,kA17,0,kA18,0,kS39,0,"
           "kA2,0,kA3,0,kA8,0,kA4,0,kA9,0,kA10,0,kA22,0,kA23,0,kA24,0,kA27,1,kA40,1,"
           "kA41,1,kA42,1,kA28,0,kA29,0,kA31,1,kA32,1,kA36,0,kA43,0,kA44,0,kA45,1,"
           "kA46,0,kA33,1,kA34,1,kA35,0,kA37,1,kA38,1,kA39,1,kA19,0,kA26,0,kA20,0,kA21,0,kA11,0;";
}

geode::Result<> writeNongSong(GdvidFile const& vid, int songId) {
    if (vid.audioMp3.empty()) {
        return Err("El archivo .gdvid no contiene audio MP3 embebido.");
    }
    if (songId <= 0) {
        return Err("El Song ID NONG debe ser un entero positivo.");
    }
    char* localAppDataRaw = nullptr;
    size_t localAppDataLen = 0;
    if (_dupenv_s(&localAppDataRaw, &localAppDataLen, "LOCALAPPDATA") != 0 || !localAppDataRaw || !*localAppDataRaw) {
        if (localAppDataRaw) std::free(localAppDataRaw);
        return Err("No se encontró LOCALAPPDATA para escribir la canción NONG.");
    }
    std::filesystem::path gdSongsDir = std::filesystem::path(localAppDataRaw) / "GeometryDash";
    std::free(localAppDataRaw);

    std::error_code ec;
    std::filesystem::create_directories(gdSongsDir, ec);
    if (ec) {
        return Err("No se pudo crear la carpeta local de Geometry Dash: {}", ec.message());
    }
    auto mp3Path = gdSongsDir / (std::to_string(songId) + ".mp3");
    std::ofstream ofs(mp3Path, std::ios::binary | std::ios::trunc);
    if (!ofs.is_open()) {
        return Err("No se pudo escribir la canción NONG en {}", mp3Path.string());
    }
    ofs.write(
        reinterpret_cast<char const*>(vid.audioMp3.data()),
        static_cast<std::streamsize>(vid.audioMp3.size())
    );
    return Ok();
}

void appendMoveTrigger(
    std::string& out,
    float x,
    float y,
    int targetGroup,
    bool lockCameraX,
    bool lockCameraY,
    size_t* objCount
) {
    // Object 901 = Move Trigger; 51 = Target Group, 10 = duration, 141 = lock camera X, 142 = lock camera Y
    out += "1,901,2,";
    out += fmtFloat(x);
    out += ",3,";
    out += fmtFloat(y);
    out += ",10,9999,51,";
    out += std::to_string(targetGroup);
    if (lockCameraX) out += ",141,1";
    if (lockCameraY) out += ",142,1";
    out += ";";
    if (objCount) ++(*objCount);
}

void appendColorTrigger(
    std::string& out,
    float x,
    float y,
    int channelId,
    uint8_t r,
    uint8_t g,
    uint8_t b,
    size_t* objCount
) {
    // Object 899 = Color Trigger; 7=R, 8=G, 9=B, 10=duration, 23=target color ID, 35=opacity
    out += "1,899,2,";
    out += fmtFloat(x);
    out += ",3,";
    out += fmtFloat(y);
    out += ",7,";
    out += std::to_string(r);
    out += ",8,";
    out += std::to_string(g);
    out += ",9,";
    out += std::to_string(b);
    out += ",10,0,23,";
    out += std::to_string(channelId);
    out += ",35,1;";
    if (objCount) ++(*objCount);
}

void appendToggleTrigger(
    std::string& out,
    float x,
    float y,
    int groupId,
    bool activate,
    size_t* objCount
) {
    // Object 1049 = Toggle Trigger; 51=target group, 56=activate group (1 or 0)
    out += "1,1049,2,";
    out += fmtFloat(x);
    out += ",3,";
    out += fmtFloat(y);
    out += ",51,";
    out += std::to_string(groupId);
    out += ",56,";
    out += (activate ? "1" : "0");
    out += ";";
    if (objCount) ++(*objCount);
}

} // namespace

UsedIdScan scanUsedIds(LevelEditorLayer* editor) {
    UsedIdScan scan;
    if (!editor || !editor->m_objects) return scan;

    for (auto* obj : CCArrayExt<GameObject*>(editor->m_objects)) {
        if (!obj) continue;
        if (obj->m_groups && obj->m_groupCount > 0) {
            int count = std::min<int>(obj->m_groupCount, 10);
            for (int i = 0; i < count; ++i) {
                scan.maxGroupId = std::max<int>(scan.maxGroupId, (*obj->m_groups)[i]);
            }
        }
        if (obj->m_baseColor) {
            int cid = obj->m_baseColor->m_colorID;
            if (cid > 0 && cid < 1000) {
                scan.maxColorId = std::max(scan.maxColorId, cid);
            }
        }
        if (obj->m_detailColor) {
            int cid = obj->m_detailColor->m_colorID;
            if (cid > 0 && cid < 1000) {
                scan.maxColorId = std::max(scan.maxColorId, cid);
            }
        }
        if (obj->m_targetColor > 0 && obj->m_targetColor < 1000) {
            scan.maxColorId = std::max(scan.maxColorId, obj->m_targetColor);
        }
    }
    return scan;
}

std::string buildObjectString(
    GdvidFile const& vid,
    std::string const& videoId,
    ImportConfig const& cfg,
    int baseGroup,
    int baseColor,
    size_t* outObjCount
) {
    size_t objCount = 0;
    std::string out;
    out.reserve(vid.frameCount * 64 + static_cast<size_t>(vid.width) * vid.height * 48);

    const float scaleMult = std::clamp(cfg.screenScale, 0.2f, 3.0f);
    const float camZoom = std::clamp(cfg.cameraZoom, 0.25f, 2.0f);
    const float maxW = kBaseViewportWidth * scaleMult;
    const float maxH = kBaseViewportHeight * scaleMult;
    const float pixelSize = std::min(maxW / static_cast<float>(vid.width), maxH / static_cast<float>(vid.height));
    // Slight 4% overlap eliminates hairline seams between grid pixels
    const float uniformScale = (pixelSize / kBlockSize) * 1.04f;

    const float totalW = pixelSize * static_cast<float>(vid.width);
    const float totalH = pixelSize * static_cast<float>(vid.height);

    float centerX = cfg.isEditorInsert ? std::max(cfg.fixedWorldX, totalW * 0.5f + 90.0f) : kShowcaseCenterX;
    float centerY = cfg.isEditorInsert ? std::max(cfg.fixedWorldY, totalH * 0.5f + 60.0f) : kShowcaseCenterY;
    const float originLeft = centerX - totalW * 0.5f;
    const float originTop = centerY + totalH * 0.5f;

    const int screenGroup = baseGroup;
    const int anchorGroup = baseGroup + 1;
    const int firstRectGroup = cfg.isEditorInsert ? (baseGroup + 1) : (baseGroup + 2);
    const float triggerStartX = cfg.isEditorInsert ? std::max(0.0f, centerX - 135.0f) : kTriggerStartX;
    const float startTimeSec = triggerStartX / kPlayer1xSpeed;

    float camTargetX = centerX;
    float camTargetY = centerY + kGroundCameraOffsetY;

    if (!cfg.isEditorInsert) {
        // Stationary anchor shifted +90Y for GD's ground height so Static Camera (1914) centers video at 50% vertical
        out += "1,1,2,";
        out += fmtFloat(camTargetX);
        out += ",3,";
        out += fmtFloat(camTargetY);
        out += ",57,";
        out += std::to_string(anchorGroup);
        out += ",64,1,67,1,135,1;";
        ++objCount;

        // Static Camera Trigger (1914) targeting anchorGroup
        out += "1,1914,2,0,3,-90,10,0,71,";
        out += std::to_string(anchorGroup);
        out += ",110,0;";
        ++objCount;

        // Zoom Trigger (1913) so the entire video screen is comfortably framed
        out += "1,1913,2,0,3,-60,10,0,371,";
        out += fmtFloat(camZoom);
        out += ";";
        ++objCount;
    } else if (cfg.followPlayerX || cfg.followPlayerY) {
        // In editor mode, lock screenGroup smoothly to the camera
        appendMoveTrigger(
            out,
            triggerStartX,
            -120.0f,
            screenGroup,
            cfg.followPlayerX,
            cfg.followPlayerY,
            &objCount
        );
    }

    if (vid.mode == GdvidMode::RuntimeRgb) {
        // Place W x H grid of tintable objects on screenGroup (no color channel override)
        const std::string scaleStr = fmtFloat(uniformScale);
        const std::string zLayerStr = std::to_string(cfg.zLayer);
        const std::string objIdStr = std::to_string(vid.pixelObjectId);
        const std::string grpStr = std::to_string(screenGroup);

        for (uint16_t row = 0; row < vid.height; ++row) {
            float py = originTop - (static_cast<float>(row) + 0.5f) * pixelSize;
            std::string pyStr = fmtFloat(py);
            for (uint16_t col = 0; col < vid.width; ++col) {
                float px = originLeft + (static_cast<float>(col) + 0.5f) * pixelSize;
                out += "1,";
                out += objIdStr;
                out += ",2,";
                out += fmtFloat(px);
                out += ",3,";
                out += pyStr;
                out += ",21,0,24,";
                out += zLayerStr;
                out += ",25,1,32,";
                out += scaleStr;
                out += ",57,";
                out += grpStr;
                out += ",64,1,67,1;";
                ++objCount;
            }
        }

        // Hidden metadata Text Object (914) parsed by VideoRuntimeManager
        std::ostringstream meta;
        meta << "GDVID1|" << videoId << "|" << vid.width << "|" << vid.height << "|"
             << fmtFloat(vid.fps) << "|" << screenGroup << "|" << vid.pixelObjectId << "|"
             << fmtFloat(startTimeSec) << "|" << (vid.hasAudio() ? 1 : 0) << "|"
             << (cfg.isEditorInsert ? 0 : 1) << "|" << fmtFloat(camTargetX) << "|"
             << fmtFloat(camTargetY) << "|" << fmtFloat(camZoom);
        std::string b64 = cocos2d::ZipUtils::base64URLEncode(meta.str());

        out += "1,914,2,60,3,600,31,";
        out += b64;
        out += ",64,1,67,1,135,1;";
        ++objCount;

        if (outObjCount) *outObjCount = objCount;
        return out;
    }

    if (vid.mode == GdvidMode::VanillaRgb) {
        const std::string scaleStr = fmtFloat(uniformScale);
        const std::string zLayerStr = std::to_string(cfg.zLayer);
        const std::string objIdStr = std::to_string(vid.pixelObjectId);
        const std::string grpStr = std::to_string(screenGroup);
        const size_t totalPixels = static_cast<size_t>(vid.width) * static_cast<size_t>(vid.height);

        for (uint16_t row = 0; row < vid.height; ++row) {
            float py = originTop - (static_cast<float>(row) + 0.5f) * pixelSize;
            std::string pyStr = fmtFloat(py);
            for (uint16_t col = 0; col < vid.width; ++col) {
                size_t idx = static_cast<size_t>(row) * vid.width + col;
                int ch = baseColor + static_cast<int>(idx);
                float px = originLeft + (static_cast<float>(col) + 0.5f) * pixelSize;
                out += "1,";
                out += objIdStr;
                out += ",2,";
                out += fmtFloat(px);
                out += ",3,";
                out += pyStr;
                out += ",21,";
                out += std::to_string(ch);
                out += ",24,";
                out += zLayerStr;
                out += ",25,1,32,";
                out += scaleStr;
                out += ",57,";
                out += grpStr;
                out += ",64,1,67,1;";
                ++objCount;
            }
        }

        std::vector<uint8_t> lastSent(totalPixels * 3, 0);
        const int thr = static_cast<int>(vid.deltaThreshold);
        const size_t frameStride = totalPixels * 3;

        for (uint32_t f = 0; f < vid.frameCount; ++f) {
            float tx = triggerStartX + (static_cast<float>(f) / vid.fps) * kPlayer1xSpeed;
            uint8_t const* framePtr = vid.rgbFrames.data() + static_cast<size_t>(f) * frameStride;
            int stackIdx = 0;
            for (size_t i = 0; i < totalPixels; ++i) {
                uint8_t r = framePtr[i * 3];
                uint8_t g = framePtr[i * 3 + 1];
                uint8_t b = framePtr[i * 3 + 2];

                bool emit = (f == 0);
                if (!emit) {
                    int dr = std::abs(static_cast<int>(r) - static_cast<int>(lastSent[i * 3]));
                    int dg = std::abs(static_cast<int>(g) - static_cast<int>(lastSent[i * 3 + 1]));
                    int db = std::abs(static_cast<int>(b) - static_cast<int>(lastSent[i * 3 + 2]));
                    int maxDiff = std::max({dr, dg, db});
                    emit = (thr <= 0) ? (maxDiff > 0) : (maxDiff >= thr);
                }
                if (emit) {
                    float ty = -180.0f - static_cast<float>(stackIdx % 32) * 18.0f;
                    appendColorTrigger(out, tx, ty, baseColor + static_cast<int>(i), r, g, b, &objCount);
                    lastSent[i * 3] = r;
                    lastSent[i * 3 + 1] = g;
                    lastSent[i * 3 + 2] = b;
                    ++stackIdx;
                }
            }
        }

        if (outObjCount) *outObjCount = objCount;
        return out;
    }

    // Mode 2: Vanilla Greedy Rectangles (1049 Toggle Triggers + 128/129 non-uniform scale)
    for (uint16_t c = 0; c < vid.palette.size(); ++c) {
        auto const& col = vid.palette[c];
        appendColorTrigger(
            out,
            triggerStartX,
            -180.0f - static_cast<float>(c) * 18.0f,
            baseColor + static_cast<int>(c),
            col.r,
            col.g,
            col.b,
            &objCount
        );
    }

    const std::string zLayerStr = std::to_string(cfg.zLayer);
    const std::string objIdStr = std::to_string(vid.pixelObjectId);
    const std::string screenGrpStr = std::to_string(screenGroup);

    for (uint32_t f = 0; f < vid.frameCount; ++f) {
        int frameGroup = firstRectGroup + static_cast<int>(f);
        std::string frameGroupStr = std::to_string(frameGroup);

        if (f > 0) {
            appendToggleTrigger(
                out,
                triggerStartX,
                -240.0f - static_cast<float>(f % 24) * 12.0f,
                frameGroup,
                false,
                &objCount
            );
            float fx = triggerStartX + (static_cast<float>(f) / vid.fps) * kPlayer1xSpeed;
            appendToggleTrigger(out, fx, -150.0f, frameGroup - 1, false, &objCount);
            appendToggleTrigger(out, fx, -180.0f, frameGroup, true, &objCount);
        }

        auto const& rects = vid.rectFrames[f];
        for (size_t rIdx = 0; rIdx < rects.size(); ++rIdx) {
            auto const& r = rects[rIdx];
            float rx = originLeft + (static_cast<float>(r.x) + static_cast<float>(r.w) * 0.5f) * pixelSize;
            float ry = originTop - (static_cast<float>(r.y) + static_cast<float>(r.h) * 0.5f) * pixelSize;
            float sx = ((static_cast<float>(r.w) * pixelSize) / kBlockSize) + 0.015f;
            float sy = ((static_cast<float>(r.h) * pixelSize) / kBlockSize) + 0.015f;
            int colorCh = baseColor + static_cast<int>(r.colorIdx);
            int zOrder = (rIdx == 0 && r.w == vid.width && r.h == vid.height) ? 1 : 2;

            out += "1,";
            out += objIdStr;
            out += ",2,";
            out += fmtFloat(rx);
            out += ",3,";
            out += fmtFloat(ry);
            out += ",21,";
            out += std::to_string(colorCh);
            out += ",24,";
            out += zLayerStr;
            out += ",25,";
            out += std::to_string(zOrder);
            out += ",57,";
            out += screenGrpStr;
            out += ".";
            out += frameGroupStr;
            out += ",64,1,67,1,128,";
            out += fmtFloat(sx);
            out += ",129,";
            out += fmtFloat(sy);
            out += ";";
            ++objCount;
        }
    }

    if (outObjCount) *outObjCount = objCount;
    return out;
}

Result<BuildStats> createShowcaseLevel(
    GdvidFile const& vid,
    std::string const& videoId,
    ImportConfig const& cfg
) {
    if (vid.mode == GdvidMode::VanillaRgb &&
        static_cast<size_t>(vid.width) * static_cast<size_t>(vid.height) > 950) {
        return Err("Vanilla RGB supera el límite de 950 canales de color.");
    }
    if (vid.mode == GdvidMode::VanillaRects && vid.frameCount > 9000) {
        return Err("Vanilla Rectángulos supera el límite de 9000 grupos.");
    }

    BuildStats stats;
    stats.baseGroupId = 1;
    stats.baseColorId = 1;

    if (cfg.exportNongAudio && vid.hasAudio()) {
        auto res = writeNongSong(vid, cfg.nongSongId);
        if (res.isErr()) return Err(res.unwrapErr());
        stats.wroteNongAudio = true;
    }

    std::string levelStr = buildDefaultLevelHeader();
    // Hide player trigger (1612) at x = 0 so the screen looks clean
    levelStr += "1,1612,2,0,3,-30;";
    ++stats.objectCountEstimate;

    size_t vidObjCount = 0;
    ImportConfig showcaseCfg = cfg;
    showcaseCfg.isEditorInsert = false;
    levelStr += buildObjectString(vid, videoId, showcaseCfg, 1, 1, &vidObjCount);
    stats.objectCountEstimate += vidObjCount;

    // Hidden end-of-level marker past video duration so GD plays the entire video cleanly
    float endX = kTriggerStartX + vid.durationSeconds() * kPlayer1xSpeed + 300.0f;
    levelStr += "1,1,2,";
    levelStr += fmtFloat(endX);
    levelStr += ",3,-600,64,1,67,1,135,1;";
    ++stats.objectCountEstimate;

    std::string compressed = cocos2d::ZipUtils::compressString(levelStr, false, 6, 11);
    if (compressed.empty()) {
        return Err("Error al comprimir el string del nivel.");
    }

    auto* level = GJGameLevel::create();
    if (!level) {
        return Err("No se pudo crear GJGameLevel.");
    }

    level->m_levelName = transliterateForGdFont(vid.name);
    level->m_levelString = compressed;
    level->m_levelType = GJLevelType::Editor;
    level->m_isEditable = true;
    level->m_levelLength = levelLengthFromSeconds(vid.durationSeconds());
    level->m_objectCount = static_cast<int>(stats.objectCountEstimate);
    if (stats.wroteNongAudio) {
        level->m_songID = cfg.nongSongId;
    }

    auto* llm = LocalLevelManager::get();
    if (!llm || !llm->m_localLevels) {
        return Err("LocalLevelManager no está disponible.");
    }
    llm->m_localLevels->insertObject(level, 0);

    return Ok(stats);
}

Result<BuildStats> insertIntoEditor(
    LevelEditorLayer* editor,
    GdvidFile const& vid,
    std::string const& videoId,
    ImportConfig const& cfg
) {
    if (!editor) {
        return Err("LevelEditorLayer inválido.");
    }
    UsedIdScan used = scanUsedIds(editor);
    int baseGroup = used.maxGroupId + 1;
    int baseColor = used.maxColorId + 1;

    if (vid.mode == GdvidMode::VanillaRgb) {
        size_t needed = static_cast<size_t>(vid.width) * static_cast<size_t>(vid.height);
        if (baseColor + static_cast<int>(needed) > 999) {
            return Err(
                "No quedan suficientes Color Channels libres ({} necesarios, inicio en {}).",
                needed,
                baseColor
            );
        }
    }
    if (vid.mode == GdvidMode::VanillaRects) {
        if (baseGroup + 1 + static_cast<int>(vid.frameCount) > 9999) {
            return Err("No quedan suficientes Group IDs libres en este nivel.");
        }
        if (baseColor + static_cast<int>(vid.palette.size()) > 999) {
            return Err("No quedan suficientes Color Channels libres para la paleta.");
        }
    }

    BuildStats stats;
    stats.baseGroupId = baseGroup;
    stats.baseColorId = baseColor;

    if (cfg.exportNongAudio && vid.hasAudio()) {
        auto res = writeNongSong(vid, cfg.nongSongId);
        if (res.isErr()) return Err(res.unwrapErr());
        stats.wroteNongAudio = true;
        if (editor->m_level) {
            editor->m_level->m_songID = cfg.nongSongId;
        }
    }

    size_t objCount = 0;
    ImportConfig editorCfg = cfg;
    editorCfg.isEditorInsert = true;
    std::string objStr = buildObjectString(vid, videoId, editorCfg, baseGroup, baseColor, &objCount);
    stats.objectCountEstimate = objCount;

    editor->createObjectsFromString(objStr, false, true);
    if (editor->m_editorUI) {
        editor->m_editorUI->updateButtons();
    }

    return Ok(stats);
}

} // namespace vgd
