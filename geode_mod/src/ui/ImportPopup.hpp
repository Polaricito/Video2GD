#pragma once

#include "../builder/LevelBuilder.hpp"
#include "../gdvid/GdvidReader.hpp"
#include <Geode/binding/LevelBrowserLayer.hpp>
#include <Geode/binding/LevelEditorLayer.hpp>
#include <Geode/ui/Popup.hpp>
#include <Geode/ui/TextInput.hpp>
#include <filesystem>
#include <optional>

namespace vgd {

class ImportPopup : public geode::Popup {
public:
    static ImportPopup* createForMyLevels(LevelBrowserLayer* browser);
    static ImportPopup* createForEditor(LevelEditorLayer* editor);

protected:
    bool initWithContext(LevelBrowserLayer* browser, LevelEditorLayer* editor);

    void onPickFile(cocos2d::CCObject*);
    void onOpenLocalList(cocos2d::CCObject*);
    void onCycleZLayer(cocos2d::CCObject*);
    void onCycleScale(cocos2d::CCObject*);
    void onCycleZoom(cocos2d::CCObject*);
    void onToggleFollowX(cocos2d::CCObject*);
    void onToggleFollowY(cocos2d::CCObject*);
    void onToggleNong(cocos2d::CCObject*);
    void onImport(cocos2d::CCObject*);
    void loadSelectedPath(std::filesystem::path const& picked);
    void refreshInfoLabel();

    LevelBrowserLayer* m_browser = nullptr;
    LevelEditorLayer* m_editor = nullptr;
    bool m_isEditorMode = false;

    std::optional<std::filesystem::path> m_selectedPath;
    std::optional<GdvidFile> m_loadedFile;

    ImportConfig m_config;
    int m_zLayerIdx = 0;
    int m_scaleIdx = 2; // 1.0x default
    int m_zoomIdx = 2;  // 0.85x default

    cocos2d::CCLabelBMFont* m_fileLabel = nullptr;
    cocos2d::CCLabelBMFont* m_infoLabel = nullptr;
    cocos2d::CCLabelBMFont* m_zLayerLabel = nullptr;
    cocos2d::CCLabelBMFont* m_scaleLabel = nullptr;
    cocos2d::CCLabelBMFont* m_zoomLabel = nullptr;
    geode::TextInput* m_songIdInput = nullptr;
    CCMenuItemSpriteExtra* m_importBtn = nullptr;
};

} // namespace vgd
