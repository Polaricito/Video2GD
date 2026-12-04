#include "../runtime/VideoRuntimeManager.hpp"
#include "ImportPopup.hpp"

#include <Geode/Geode.hpp>
#include <Geode/binding/EditorPauseLayer.hpp>
#include <Geode/binding/GJSearchObject.hpp>
#include <Geode/binding/LevelBrowserLayer.hpp>
#include <Geode/binding/LevelEditorLayer.hpp>
#include <Geode/binding/PlayLayer.hpp>
#include <Geode/modify/EditorPauseLayer.hpp>
#include <Geode/modify/LevelBrowserLayer.hpp>
#include <Geode/modify/PlayLayer.hpp>
#include <Geode/ui/BasedButtonSprite.hpp>

using namespace geode::prelude;

class $modify(VgdLevelBrowserLayer, LevelBrowserLayer) {
    bool init(GJSearchObject* searchObj) {
        if (!LevelBrowserLayer::init(searchObj)) return false;

        if (searchObj && searchObj->m_searchType == SearchType::MyLevels) {
            auto* spr = CircleButtonSprite::createWithSpriteFrameName(
                "GJ_playBtn2_001.png",
                0.75f,
                CircleBaseColor::Blue,
                CircleBaseSize::Medium
            );
            auto* btn = CCMenuItemSpriteExtra::create(
                spr,
                this,
                menu_selector(VgdLevelBrowserLayer::onOpenVideoImport)
            );
            btn->setID("video2gd-import-btn"_spr);

            if (auto* leftMenu = this->getChildByID("left-menu")) {
                leftMenu->addChild(btn);
                leftMenu->updateLayout();
            } else {
                auto win = CCDirector::sharedDirector()->getWinSize();
                auto* menu = CCMenu::create();
                menu->setPosition({30.f, win.height * 0.52f});
                menu->addChild(btn);
                this->addChild(menu, 10);
            }
        }
        return true;
    }

    void onOpenVideoImport(CCObject*) {
        if (auto* popup = vgd::ImportPopup::createForMyLevels(this)) {
            popup->show();
        }
    }
};

class $modify(VgdEditorPauseLayer, EditorPauseLayer) {
    struct Fields {
        LevelEditorLayer* editor = nullptr;
    };

    bool init(LevelEditorLayer* editor) {
        if (!EditorPauseLayer::init(editor)) return false;
        m_fields->editor = editor;

        auto* spr = CircleButtonSprite::createWithSpriteFrameName(
            "GJ_playBtn2_001.png",
            0.75f,
            CircleBaseColor::Cyan,
            CircleBaseSize::Small
        );
        auto* btn = CCMenuItemSpriteExtra::create(
            spr,
            this,
            menu_selector(VgdEditorPauseLayer::onInsertVideo)
        );
        btn->setID("video2gd-editor-btn"_spr);

        if (auto* actionsMenu = this->getChildByID("actions-menu")) {
            actionsMenu->addChild(btn);
            actionsMenu->updateLayout();
        } else {
            auto win = CCDirector::sharedDirector()->getWinSize();
            auto* menu = CCMenu::create();
            menu->setPosition({36.f, win.height * 0.50f});
            menu->addChild(btn);
            this->addChild(menu, 10);
        }

        return true;
    }

    void onInsertVideo(CCObject*) {
        if (auto* popup = vgd::ImportPopup::createForEditor(m_fields->editor)) {
            popup->show();
        }
    }
};

class $modify(VgdPlayLayer, PlayLayer) {
    struct Fields {
        vgd::VideoRuntimeManager runtime;
    };

    void setupHasCompleted() {
        PlayLayer::setupHasCompleted();
        m_fields->runtime.initFromPlayLayer(this);
    }

    void updateVisibility(float dt) {
        PlayLayer::updateVisibility(dt);
        m_fields->runtime.applyPixelColors(this);
    }

    void postUpdate(float dt) {
        PlayLayer::postUpdate(dt);
        m_fields->runtime.update(this);
    }

    void pauseGame(bool unfocused) {
        PlayLayer::pauseGame(unfocused);
        m_fields->runtime.onPause();
    }

    void resume() {
        PlayLayer::resume();
        m_fields->runtime.onResume(this);
    }

    void resumeAndRestart(bool fromStart) {
        PlayLayer::resumeAndRestart(fromStart);
        m_fields->runtime.onReset(this);
    }

    void resetLevel() {
        PlayLayer::resetLevel();
        m_fields->runtime.onReset(this);
    }

    void onQuit() {
        m_fields->runtime.cleanup();
        PlayLayer::onQuit();
    }
};
