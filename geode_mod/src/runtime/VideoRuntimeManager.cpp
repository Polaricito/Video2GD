#include "VideoRuntimeManager.hpp"

#include <Geode/binding/FMODAudioEngine.hpp>
#include <Geode/binding/TextGameObject.hpp>
#include <Geode/loader/Log.hpp>
#include <Geode/utils/cocos.hpp>
#include <algorithm>
#include <cmath>
#include <sstream>

using namespace geode::prelude;

namespace vgd {

namespace {

bool parseMetaText(std::string const& text, RuntimeScreenInstance& out) {
    if (!text.starts_with("GDVID1|")) return false;
    std::vector<std::string> parts;
    std::stringstream ss(text);
    std::string item;
    while (std::getline(ss, item, '|')) {
        parts.push_back(item);
    }
    if (parts.size() < 9) return false;
    try {
        out.videoId = parts[1];
        out.width = static_cast<uint16_t>(std::stoi(parts[2]));
        out.height = static_cast<uint16_t>(std::stoi(parts[3]));
        out.fps = std::stof(parts[4]);
        out.screenGroup = std::stoi(parts[5]);
        out.pixelObjectId = std::stoi(parts[6]);
        out.startTimeSec = std::stof(parts[7]);
        out.hasAudio = (std::stoi(parts[8]) != 0);
        if (parts.size() >= 13) {
            out.isShowcase = (std::stoi(parts[9]) != 0);
            out.showcaseCenterX = std::stof(parts[10]);
            out.showcaseCenterY = std::stof(parts[11]);
            out.cameraZoom = std::stof(parts[12]);
        }
    } catch (...) {
        return false;
    }
    return out.width > 0 && out.height > 0 && out.fps > 0.0f && out.screenGroup > 0;
}

bool objectHasGroup(GameObject* obj, int groupId) {
    if (!obj || !obj->m_groups || obj->m_groupCount <= 0) return false;
    int count = std::min<int>(obj->m_groupCount, 10);
    for (int i = 0; i < count; ++i) {
        if ((*obj->m_groups)[i] == groupId) return true;
    }
    return false;
}

} // namespace

void VideoRuntimeManager::applyShowcaseCamera(PlayLayer* playLayer, RuntimeScreenInstance const& scr) {
    if (!playLayer || !scr.isShowcase) return;
    playLayer->toggleHideAttempts(true);
    playLayer->updateStaticCameraPos(
        cocos2d::CCPoint{scr.showcaseCenterX, scr.showcaseCenterY},
        true,
        true,
        false,
        0.0f,
        0,
        2.0f
    );
    playLayer->updateZoom(scr.cameraZoom, 0.0f, 0, 2.0f, 0, 0);
}

void VideoRuntimeManager::initFromPlayLayer(PlayLayer* playLayer) {
    cleanup();
    if (!playLayer || !playLayer->m_objects) return;

    // 1. Scan for hidden GDVID1|... text objects
    for (auto* obj : CCArrayExt<GameObject*>(playLayer->m_objects)) {
        if (!obj || obj->m_objectID != 914) continue;
        auto* textObj = typeinfo_cast<TextGameObject*>(obj);
        if (!textObj) continue;

        RuntimeScreenInstance inst;
        if (!parseMetaText(textObj->m_text, inst)) continue;

        auto vidPath = getManagedVideoPath(inst.videoId);
        auto loaded = loadGdvidFromFile(vidPath, true);
        if (loaded.isErr()) {
            log::warn("Video2GD: No se pudo cargar {}: {}", vidPath.string(), loaded.unwrapErr());
            continue;
        }
        inst.fileData = std::move(loaded).unwrap();
        if (inst.fileData.mode != GdvidMode::RuntimeRgb) continue;

        // 2. Collect all pixel GameObjects belonging to this screenGroup & pixelObjectId
        for (auto* candidate : CCArrayExt<GameObject*>(playLayer->m_objects)) {
            if (!candidate) continue;
            if (candidate->m_objectID != inst.pixelObjectId) continue;
            if (!objectHasGroup(candidate, inst.screenGroup)) continue;
            candidate->m_skipVisibilityCulling = true;
            inst.pixels.push_back(candidate);
        }

        const size_t expected = static_cast<size_t>(inst.width) * static_cast<size_t>(inst.height);
        if (inst.pixels.size() != expected) {
            log::warn(
                "Video2GD: Conteo de píxeles no coincide para {} (esperados {}, encontrados {})",
                inst.videoId,
                expected,
                inst.pixels.size()
            );
            if (inst.pixels.size() < expected) continue;
        }

        // 3. Sort pixels deterministically: top-to-bottom (descending Y), then left-to-right (ascending X)
        std::sort(inst.pixels.begin(), inst.pixels.end(), [](GameObject* a, GameObject* b) {
            float ay = a->m_startPosition.y;
            float by = b->m_startPosition.y;
            if (std::abs(ay - by) > 0.25f) {
                return ay > by;
            }
            return a->m_startPosition.x < b->m_startPosition.x;
        });
        if (inst.pixels.size() > expected) {
            inst.pixels.resize(expected);
        }

        inst.currentFrameRgb.assign(expected * 3, 0);
        inst.lastFrameIdx = -1;

        // 4. Open FMOD audio stream if embedded MP3 was extracted
        if (inst.hasAudio) {
            auto audioPath = getManagedAudioPath(inst.videoId);
            auto* fmod = FMODAudioEngine::sharedEngine();
            if (fmod && fmod->m_system && std::filesystem::exists(audioPath)) {
                FMOD::Sound* snd = nullptr;
                std::string pathStr = audioPath.string();
                FMOD_RESULT res = fmod->m_system->createStream(pathStr.c_str(), FMOD_DEFAULT, nullptr, &snd);
                if (res == FMOD_OK && snd) {
                    inst.sound = snd;
                } else {
                    log::warn("Video2GD: FMOD createStream falló ({}) para {}", static_cast<int>(res), pathStr);
                }
            }
        }

        if (inst.isShowcase) {
            applyShowcaseCamera(playLayer, inst);
        }

        m_screens.push_back(std::move(inst));
    }

    if (!m_screens.empty()) {
        update(playLayer);
    }
}

void VideoRuntimeManager::startOrSeekAudio(RuntimeScreenInstance& scr, double videoTimeSec, bool paused) {
    if (!scr.sound) return;
    auto* fmod = FMODAudioEngine::sharedEngine();
    if (!fmod || !fmod->m_system) return;

    if (videoTimeSec < 0.0 || videoTimeSec >= static_cast<double>(scr.fileData.durationSeconds())) {
        if (scr.channel) {
            scr.channel->setPaused(true);
        }
        return;
    }

    unsigned int targetMs = static_cast<unsigned int>(std::max(0.0, videoTimeSec) * 1000.0);

    if (!scr.channel) {
        FMOD::Channel* ch = nullptr;
        if (fmod->m_system->playSound(scr.sound, nullptr, true, &ch) == FMOD_OK && ch) {
            scr.channel = ch;
            scr.channel->setPosition(targetMs, FMOD_TIMEUNIT_MS);
            syncAudioVolume(scr);
            scr.channel->setPaused(paused);
            scr.audioStarted = true;
        }
    } else {
        scr.channel->setPosition(targetMs, FMOD_TIMEUNIT_MS);
        syncAudioVolume(scr);
        scr.channel->setPaused(paused);
    }
}

void VideoRuntimeManager::syncAudioVolume(RuntimeScreenInstance& scr) {
    if (!scr.channel) return;
    auto* fmod = FMODAudioEngine::sharedEngine();
    if (fmod) {
        float vol = std::clamp(fmod->getBackgroundMusicVolume(), 0.0f, 1.0f);
        scr.channel->setVolume(vol);
    }
}

void VideoRuntimeManager::applyPixelColors(PlayLayer*) {
    for (auto& scr : m_screens) {
        const size_t pixelCount = scr.pixels.size();
        if (scr.currentFrameRgb.size() < pixelCount * 3) continue;
        uint8_t const* framePtr = scr.currentFrameRgb.data();

        for (size_t i = 0; i < pixelCount; ++i) {
            GameObject* obj = scr.pixels[i];
            if (!obj) continue;

            uint8_t r = framePtr[i * 3];
            uint8_t g = framePtr[i * 3 + 1];
            uint8_t b = framePtr[i * 3 + 2];

            // Compare against the live GameObject color because GD's updateVisibility resets 21,0 pixels to white
            auto const& cur = obj->getColor();
            if (cur.r != r || cur.g != g || cur.b != b) {
                cocos2d::ccColor3B col{r, g, b};
                obj->setObjectColor(col);
                if (obj->m_hasColorSprite) {
                    obj->setChildColor(col);
                }
            }
        }
    }
}

void VideoRuntimeManager::update(PlayLayer* playLayer) {
    if (!playLayer || m_screens.empty()) return;
    const double levelTime = playLayer->m_gameState.m_levelTime;

    for (auto& scr : m_screens) {
        double videoTime = levelTime - static_cast<double>(scr.startTimeSec);
        if (videoTime < 0.0) {
            if (scr.channel) scr.channel->setPaused(true);
            continue;
        }

        int frameIdx = static_cast<int>(std::floor(videoTime * static_cast<double>(scr.fps)));
        if (frameIdx < 0) frameIdx = 0;
        if (frameIdx >= static_cast<int>(scr.fileData.frameCount)) {
            frameIdx = static_cast<int>(scr.fileData.frameCount) - 1;
            if (scr.channel) scr.channel->setPaused(true);
        } else if (scr.sound) {
            if (!scr.channel) {
                startOrSeekAudio(scr, videoTime, false);
            } else {
                bool isPaused = false;
                scr.channel->getPaused(&isPaused);
                if (isPaused) {
                    scr.channel->setPaused(false);
                }
                unsigned int posMs = 0;
                if (scr.channel->getPosition(&posMs, FMOD_TIMEUNIT_MS) == FMOD_OK) {
                    double audioSec = static_cast<double>(posMs) / 1000.0;
                    if (std::abs(audioSec - videoTime) > 0.085) {
                        scr.channel->setPosition(
                            static_cast<unsigned int>(std::max(0.0, videoTime) * 1000.0),
                            FMOD_TIMEUNIT_MS
                        );
                    }
                }
                syncAudioVolume(scr);
            }
        }

        if (frameIdx != scr.lastFrameIdx) {
            if (scr.fileData.decodeRgbFrame(static_cast<uint32_t>(frameIdx), scr.currentFrameRgb)) {
                scr.lastFrameIdx = frameIdx;
            }
        }
    }

    applyPixelColors(playLayer);
}

void VideoRuntimeManager::onPause() {
    for (auto& scr : m_screens) {
        if (scr.channel) {
            scr.channel->setPaused(true);
        }
    }
}

void VideoRuntimeManager::onResume(PlayLayer* playLayer) {
    if (!playLayer) return;
    double levelTime = playLayer->m_gameState.m_levelTime;
    for (auto& scr : m_screens) {
        double videoTime = levelTime - static_cast<double>(scr.startTimeSec);
        if (scr.sound && videoTime >= 0.0 && videoTime < static_cast<double>(scr.fileData.durationSeconds())) {
            startOrSeekAudio(scr, videoTime, false);
        }
    }
}

void VideoRuntimeManager::onReset(PlayLayer* playLayer) {
    if (!playLayer) return;
    double levelTime = playLayer->m_gameState.m_levelTime;
    for (auto& scr : m_screens) {
        scr.lastFrameIdx = -1;
        if (scr.isShowcase) {
            applyShowcaseCamera(playLayer, scr);
        }
        if (scr.channel) {
            double videoTime = std::max(0.0, levelTime - static_cast<double>(scr.startTimeSec));
            scr.channel->setPosition(static_cast<unsigned int>(videoTime * 1000.0), FMOD_TIMEUNIT_MS);
            scr.channel->setPaused(levelTime < static_cast<double>(scr.startTimeSec));
        }
    }
    update(playLayer);
}

void VideoRuntimeManager::cleanup() {
    for (auto& scr : m_screens) {
        if (scr.channel) {
            scr.channel->stop();
            scr.channel = nullptr;
        }
        if (scr.sound) {
            scr.sound->release();
            scr.sound = nullptr;
        }
    }
    m_screens.clear();
}

} // namespace vgd
