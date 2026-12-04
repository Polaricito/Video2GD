#pragma once

#include "../gdvid/GdvidReader.hpp"
#include <Geode/binding/GJGameLevel.hpp>
#include <Geode/binding/LevelEditorLayer.hpp>
#include <Geode/Result.hpp>
#include <string>

namespace vgd {

struct ImportConfig {
    bool isEditorInsert = false;
    bool followPlayerX = true;
    bool followPlayerY = false;
    float fixedWorldX = 450.0f;
    float fixedWorldY = 450.0f;
    int zLayer = -3; // ZLayer::B4 default
    float screenScale = 1.0f;
    float cameraZoom = 0.85f;
    bool exportNongAudio = false;
    int nongSongId = 900001;
};

struct UsedIdScan {
    int maxGroupId = 0;
    int maxColorId = 0;
};

struct BuildStats {
    int baseGroupId = 1;
    int baseColorId = 1;
    size_t objectCountEstimate = 0;
    bool wroteNongAudio = false;
};

UsedIdScan scanUsedIds(LevelEditorLayer* editor);

std::string buildObjectString(
    GdvidFile const& vid,
    std::string const& videoId,
    ImportConfig const& cfg,
    int baseGroup,
    int baseColor,
    size_t* outObjCount = nullptr
);

geode::Result<BuildStats> createShowcaseLevel(
    GdvidFile const& vid,
    std::string const& videoId,
    ImportConfig const& cfg
);

geode::Result<BuildStats> insertIntoEditor(
    LevelEditorLayer* editor,
    GdvidFile const& vid,
    std::string const& videoId,
    ImportConfig const& cfg
);

} // namespace vgd
