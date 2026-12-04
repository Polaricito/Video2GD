#pragma once

#include "../gdvid/GdvidReader.hpp"
#include <Geode/binding/GameObject.hpp>
#include <Geode/binding/PlayLayer.hpp>
#include <Geode/fmod/fmod.hpp>
#include <string>
#include <vector>

namespace vgd {

struct RuntimeScreenInstance {
    std::string videoId;
    uint16_t width = 0;
    uint16_t height = 0;
    float fps = 15.0f;
    int screenGroup = 0;
    int pixelObjectId = 211;
    float startTimeSec = 0.0f;
    bool hasAudio = false;

    bool isShowcase = false;
    float showcaseCenterX = 450.0f;
    float showcaseCenterY = 540.0f;
    float cameraZoom = 0.85f;

    GdvidFile fileData;
    std::vector<GameObject*> pixels; // row-major top-to-bottom, size = width * height
    std::vector<uint8_t> currentFrameRgb;
    int lastFrameIdx = -1;

    FMOD::Sound* sound = nullptr;
    FMOD::Channel* channel = nullptr;
    bool audioStarted = false;
};

class VideoRuntimeManager {
public:
    void initFromPlayLayer(PlayLayer* playLayer);
    void update(PlayLayer* playLayer);
    void applyPixelColors(PlayLayer* playLayer);
    void onPause();
    void onResume(PlayLayer* playLayer);
    void onReset(PlayLayer* playLayer);
    void cleanup();

    bool isActive() const { return !m_screens.empty(); }

private:
    std::vector<RuntimeScreenInstance> m_screens;

    void applyShowcaseCamera(PlayLayer* playLayer, RuntimeScreenInstance const& scr);
    void startOrSeekAudio(RuntimeScreenInstance& scr, double videoTimeSec, bool paused);
    void syncAudioVolume(RuntimeScreenInstance& scr);
};

} // namespace vgd
