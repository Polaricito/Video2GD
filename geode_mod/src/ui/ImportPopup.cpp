#include "ImportPopup.hpp"

#include <Geode/binding/ButtonSprite.hpp>
#include <Geode/binding/CCMenuItemToggler.hpp>
#include <Geode/binding/GJSearchObject.hpp>
#include <Geode/loader/Dirs.hpp>
#include <Geode/loader/Mod.hpp>
#include <Geode/ui/Notification.hpp>
#include <Geode/ui/ScrollLayer.hpp>
#include <Geode/utils/async.hpp>
#include <Geode/utils/file.hpp>
#include <algorithm>
#include <array>
#include <cctype>
#include <functional>
#include <iomanip>
#include <sstream>
#include <unordered_set>
#include <vector>

using namespace geode::prelude;

namespace vgd {

namespace {

struct ZLayerChoice {
    int value;
    char const* name;
};

constexpr std::array<ZLayerChoice, 4> kZLayers = {{
    {-3, "B4 (Fondo)"},
    {3, "B1 (Detras)"},
    {5, "T1 (Frente)"},
    {9, "T3 (Encima)"},
}};

constexpr std::array<float, 4> kScales = {0.5f, 0.75f, 1.0f, 1.25f};
constexpr std::array<char const*, 4> kScaleNames = {"0.5x", "0.75x", "1.0x", "1.25x"};

constexpr std::array<float, 4> kZooms = {0.60f, 0.75f, 0.85f, 1.00f};
constexpr std::array<char const*, 4> kZoomNames = {"0.60x", "0.75x", "0.85x", "1.00x"};

std::string modeToLabel(GdvidMode mode) {
    switch (mode) {
        case GdvidMode::RuntimeRgb: return "Tiempo Real (Mod)";
        case GdvidMode::VanillaRgb: return "Vanilla RGB (899)";
        case GdvidMode::VanillaRects: return "Vanilla Rects (1049)";
    }
    return "Desconocido";
}

bool endsWithGdvidCI(std::string const& s) {
    if (s.size() < 6) return false;
    std::string ext = s.substr(s.size() - 6);
    for (char& ch : ext) ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    return ext == ".gdvid";
}

struct GdvidCandidate {
    std::filesystem::path path;
    std::string sourceTag;
    uintmax_t sizeBytes = 0;
    std::filesystem::file_time_type mtime{};
};

std::vector<GdvidCandidate> scanLocalGdvidFiles() {
    std::vector<std::pair<std::filesystem::path, std::string>> roots;
    std::error_code ec;

    auto geodeVideoDir = std::filesystem::path(geode::dirs::getGeodeDir().string()) / "video2gd";
    std::filesystem::create_directories(geodeVideoDir, ec);
    roots.push_back({geodeVideoDir, "Geode"});

    auto modVideosDir = std::filesystem::path(Mod::get()->getSaveDir().string()) / "videos";
    roots.push_back({modVideosDir, "Guardado"});

#ifdef GEODE_IS_ANDROID
    roots.push_back({"/storage/emulated/0/Download/Video2GD", "Download/Video2GD"});
    roots.push_back({"/storage/emulated/0/Download", "Download"});
    roots.push_back({"/sdcard/Download/Video2GD", "Download/Video2GD"});
    roots.push_back({"/sdcard/Download", "Download"});
#endif

    std::vector<GdvidCandidate> out;
    std::unordered_set<std::string> seen;

    for (auto const& [dir, tag] : roots) {
        if (!std::filesystem::exists(dir, ec) || !std::filesystem::is_directory(dir, ec)) {
            continue;
        }
        for (auto const& entry : std::filesystem::directory_iterator(dir, ec)) {
            if (ec) break;
            if (!entry.is_regular_file(ec)) continue;
            auto p = entry.path();
            if (!endsWithGdvidCI(p.filename().string())) continue;

            std::string key = p.string();
            if (auto canon = std::filesystem::weakly_canonical(p, ec); !ec) {
                key = canon.string();
            }
            if (!seen.insert(key).second) continue;

            GdvidCandidate cand;
            cand.path = p;
            cand.sourceTag = tag;
            cand.sizeBytes = entry.file_size(ec);
            cand.mtime = entry.last_write_time(ec);
            out.push_back(std::move(cand));
        }
    }

    std::sort(out.begin(), out.end(), [](auto const& a, auto const& b) {
        return a.mtime > b.mtime;
    });
    return out;
}

class GdvidListPopup : public geode::Popup {
public:
    static GdvidListPopup* create(std::function<void(std::filesystem::path const&)> onPick) {
        auto* ret = new GdvidListPopup();
        if (ret && ret->initWithCallback(std::move(onPick))) {
            ret->autorelease();
            return ret;
        }
        CC_SAFE_DELETE(ret);
        return nullptr;
    }

protected:
    std::function<void(std::filesystem::path const&)> m_onPick;
    std::vector<GdvidCandidate> m_items;

    bool initWithCallback(std::function<void(std::filesystem::path const&)> onPick) {
        m_onPick = std::move(onPick);
        if (!Popup::init(420.f, 260.f)) return false;

        setTitle("Archivos .gdvid Detectados");
        auto size = m_mainLayer->getContentSize();
        m_items = scanLocalGdvidFiles();

        if (m_items.empty()) {
            auto geodeDir = (std::filesystem::path(geode::dirs::getGeodeDir().string()) / "video2gd").string();
            auto* emptyLbl = CCLabelBMFont::create(
                ("No se encontraron archivos .gdvid.\n\n"
                 "Exporta un video desde la app Video2GD o copia tus .gdvid a:\n" +
                 geodeDir + "\no Download/Video2GD")
                    .c_str(),
                "chatFont.fnt"
            );
            emptyLbl->setAlignment(CCTextAlignment::kCCTextAlignmentCenter);
            emptyLbl->setScale(0.60f);
            emptyLbl->setPosition({size.width * 0.5f, size.height * 0.50f});
            emptyLbl->limitLabelWidth(375.f, 0.60f, 0.35f);
            m_mainLayer->addChild(emptyLbl);
            return true;
        }

        cocos2d::CCSize scrollSize{376.f, 182.f};
        auto* scroll = geode::ScrollLayer::create(scrollSize);
        scroll->setPosition({(size.width - scrollSize.width) * 0.5f, 22.f});
        m_mainLayer->addChild(scroll);

        constexpr float rowH = 38.f;
        float totalH = std::max(scrollSize.height, static_cast<float>(m_items.size()) * rowH + 8.f);
        scroll->m_contentLayer->setContentSize({scrollSize.width, totalH});

        auto* menu = CCMenu::create();
        menu->setPosition({0.f, 0.f});
        menu->setContentSize({scrollSize.width, totalH});
        scroll->m_contentLayer->addChild(menu);

        for (size_t i = 0; i < m_items.size(); ++i) {
            auto const& item = m_items[i];
            std::ostringstream lbl;
            lbl << item.path.filename().string() << "  (" << (item.sizeBytes / 1024) << " KB - " << item.sourceTag << ")";
            auto* spr = ButtonSprite::create(lbl.str().c_str(), 330, true, "chatFont.fnt", "GJ_button_05.png", 30.f, 0.55f);
            auto* btn = CCMenuItemSpriteExtra::create(spr, this, menu_selector(GdvidListPopup::onSelectRow));
            btn->setTag(static_cast<int>(i));
            btn->setPosition({scrollSize.width * 0.5f, totalH - (static_cast<float>(i) + 0.5f) * rowH - 4.f});
            menu->addChild(btn);
        }

        scroll->scrollToTop();
        return true;
    }

    void onSelectRow(CCObject* sender) {
        int idx = sender ? sender->getTag() : -1;
        if (idx >= 0 && idx < static_cast<int>(m_items.size()) && m_onPick) {
            auto chosen = m_items[idx].path;
            this->onClose(nullptr);
            m_onPick(chosen);
        }
    }
};

} // namespace

ImportPopup* ImportPopup::createForMyLevels(LevelBrowserLayer* browser) {
    auto* ret = new ImportPopup();
    if (ret && ret->initWithContext(browser, nullptr)) {
        ret->autorelease();
        return ret;
    }
    CC_SAFE_DELETE(ret);
    return nullptr;
}

ImportPopup* ImportPopup::createForEditor(LevelEditorLayer* editor) {
    auto* ret = new ImportPopup();
    if (ret && ret->initWithContext(nullptr, editor)) {
        ret->autorelease();
        return ret;
    }
    CC_SAFE_DELETE(ret);
    return nullptr;
}

bool ImportPopup::initWithContext(LevelBrowserLayer* browser, LevelEditorLayer* editor) {
    m_browser = browser;
    m_editor = editor;
    m_isEditorMode = (editor != nullptr);
    m_config.isEditorInsert = m_isEditorMode;
    m_config.zLayer = kZLayers[m_zLayerIdx].value;
    m_config.screenScale = kScales[m_scaleIdx];
    m_config.cameraZoom = kZooms[m_zoomIdx];

    if (!Popup::init(450.f, m_isEditorMode ? 290.f : 275.f)) {
        return false;
    }

    setTitle(m_isEditorMode ? "Insertar Video (.gdvid)" : "Crear Nivel desde Video (.gdvid)");

    auto size = m_mainLayer->getContentSize();
    float cx = size.width * 0.5f;

    auto* listSpr = ButtonSprite::create("Lista .gdvid (App)", "goldFont.fnt", "GJ_button_01.png", 0.65f);
    auto* listBtn = CCMenuItemSpriteExtra::create(listSpr, this, menu_selector(ImportPopup::onOpenLocalList));
    listBtn->setPosition({cx - 95.f, size.height - 62.f});
    m_buttonMenu->addChild(listBtn);

    auto* pickSpr = ButtonSprite::create("Explorador", "goldFont.fnt", "GJ_button_04.png", 0.65f);
    auto* pickBtn = CCMenuItemSpriteExtra::create(pickSpr, this, menu_selector(ImportPopup::onPickFile));
    pickBtn->setPosition({cx + 115.f, size.height - 62.f});
    m_buttonMenu->addChild(pickBtn);

    m_fileLabel = CCLabelBMFont::create("Ningun archivo seleccionado", "chatFont.fnt");
    m_fileLabel->setScale(0.68f);
    m_fileLabel->setPosition({cx, size.height - 90.f});
    m_fileLabel->limitLabelWidth(400.f, 0.68f, 0.4f);
    m_mainLayer->addChild(m_fileLabel);

    m_infoLabel = CCLabelBMFont::create("Carga un .gdvid creado con la app Video2GD.", "chatFont.fnt");
    m_infoLabel->setScale(0.62f);
    m_infoLabel->setColor({200, 220, 255});
    m_infoLabel->setPosition({cx, size.height - 114.f});
    m_infoLabel->limitLabelWidth(410.f, 0.62f, 0.38f);
    m_mainLayer->addChild(m_infoLabel);

    // Row of controls: Capa Z | Escala | Zoom | NONG MP3
    float rowY = size.height - 152.f;

    auto* zBtnSpr = ButtonSprite::create("Capa Z", "bigFont.fnt", "GJ_button_04.png", 0.48f);
    auto* zBtn = CCMenuItemSpriteExtra::create(zBtnSpr, this, menu_selector(ImportPopup::onCycleZLayer));
    zBtn->setPosition({72.f, rowY});
    m_buttonMenu->addChild(zBtn);

    m_zLayerLabel = CCLabelBMFont::create(kZLayers[m_zLayerIdx].name, "chatFont.fnt");
    m_zLayerLabel->setScale(0.58f);
    m_zLayerLabel->setPosition({72.f, rowY - 22.f});
    m_mainLayer->addChild(m_zLayerLabel);

    auto* scBtnSpr = ButtonSprite::create("Escala", "bigFont.fnt", "GJ_button_04.png", 0.48f);
    auto* scBtn = CCMenuItemSpriteExtra::create(scBtnSpr, this, menu_selector(ImportPopup::onCycleScale));
    scBtn->setPosition({166.f, rowY});
    m_buttonMenu->addChild(scBtn);

    m_scaleLabel = CCLabelBMFont::create(kScaleNames[m_scaleIdx], "chatFont.fnt");
    m_scaleLabel->setScale(0.58f);
    m_scaleLabel->setPosition({166.f, rowY - 22.f});
    m_mainLayer->addChild(m_scaleLabel);

    auto* zmBtnSpr = ButtonSprite::create("Zoom", "bigFont.fnt", "GJ_button_04.png", 0.48f);
    auto* zmBtn = CCMenuItemSpriteExtra::create(zmBtnSpr, this, menu_selector(ImportPopup::onCycleZoom));
    zmBtn->setPosition({254.f, rowY});
    m_buttonMenu->addChild(zmBtn);

    m_zoomLabel = CCLabelBMFont::create(kZoomNames[m_zoomIdx], "chatFont.fnt");
    m_zoomLabel->setScale(0.58f);
    m_zoomLabel->setPosition({254.f, rowY - 22.f});
    m_mainLayer->addChild(m_zoomLabel);
    if (m_isEditorMode) {
        zmBtn->setEnabled(false);
        zmBtn->setOpacity(110);
        m_zoomLabel->setString("Editor");
    }

    auto* nongToggle = CCMenuItemToggler::createWithStandardSprites(
        this, menu_selector(ImportPopup::onToggleNong), 0.62f
    );
    nongToggle->setPosition({330.f, rowY + 4.f});
    m_buttonMenu->addChild(nongToggle);

    auto* nongLbl = CCLabelBMFont::create("NONG MP3", "chatFont.fnt");
    nongLbl->setScale(0.55f);
    nongLbl->setPosition({380.f, rowY + 4.f});
    m_mainLayer->addChild(nongLbl);

    m_songIdInput = TextInput::create(95.f, "Song ID", "chatFont.fnt");
    m_songIdInput->setFilter("0123456789");
    m_songIdInput->setString("900001");
    m_songIdInput->setPosition({362.f, rowY - 22.f});
    m_mainLayer->addChild(m_songIdInput);

    if (m_isEditorMode) {
        float edY = rowY - 54.f;
        auto* fxToggle = CCMenuItemToggler::createWithStandardSprites(
            this, menu_selector(ImportPopup::onToggleFollowX), 0.6f
        );
        fxToggle->toggle(m_config.followPlayerX);
        fxToggle->setPosition({115.f, edY});
        m_buttonMenu->addChild(fxToggle);

        auto* fxLbl = CCLabelBMFont::create("Seguir Camara X", "chatFont.fnt");
        fxLbl->setScale(0.55f);
        fxLbl->setPosition({178.f, edY});
        m_mainLayer->addChild(fxLbl);

        auto* fyToggle = CCMenuItemToggler::createWithStandardSprites(
            this, menu_selector(ImportPopup::onToggleFollowY), 0.6f
        );
        fyToggle->toggle(m_config.followPlayerY);
        fyToggle->setPosition({272.f, edY});
        m_buttonMenu->addChild(fyToggle);

        auto* fyLbl = CCLabelBMFont::create("Seguir Camara Y", "chatFont.fnt");
        fyLbl->setScale(0.55f);
        fyLbl->setPosition({335.f, edY});
        m_mainLayer->addChild(fyLbl);
    }

    auto* impSpr = ButtonSprite::create(
        m_isEditorMode ? "Insertar en Editor" : "Crear Nivel Showcase",
        "goldFont.fnt",
        "GJ_button_01.png",
        0.8f
    );
    m_importBtn = CCMenuItemSpriteExtra::create(impSpr, this, menu_selector(ImportPopup::onImport));
    m_importBtn->setPosition({cx, 32.f});
    m_buttonMenu->addChild(m_importBtn);

    return true;
}

void ImportPopup::onOpenLocalList(CCObject*) {
    Ref<ImportPopup> self = this;
    if (auto* listPopup = GdvidListPopup::create([self](std::filesystem::path const& chosen) {
            if (self) self->loadSelectedPath(chosen);
        })) {
        listPopup->show();
    }
}

void ImportPopup::loadSelectedPath(std::filesystem::path const& picked) {
    auto parsed = loadGdvidFromFile(picked, false);
    if (parsed.isErr()) {
        FLAlertLayer::create("Archivo inválido", parsed.unwrapErr(), "OK")->show();
        return;
    }
    m_selectedPath = picked;
    m_loadedFile = std::move(parsed).unwrap();
    refreshInfoLabel();
}

void ImportPopup::onPickFile(CCObject*) {
    file::FilePickOptions opts;
#ifndef GEODE_IS_ANDROID
    opts.filters.push_back({"GD Video (.gdvid)", {"*.gdvid"}});
#endif

    Ref<ImportPopup> self = this;
    async::spawn(
        file::pick(file::PickMode::OpenFile, std::move(opts)),
        [self](file::PickResult res) {
            if (!self) return;
            if (res.isErr()) {
                FLAlertLayer::create("Error", res.unwrapErr(), "OK")->show();
                return;
            }
            auto opt = res.unwrap();
            if (!opt) return;

            self->loadSelectedPath(std::filesystem::path(opt->string()));
        }
    );
}

void ImportPopup::refreshInfoLabel() {
    if (!m_loadedFile || !m_selectedPath) return;
    auto const& f = *m_loadedFile;
    m_fileLabel->setString(m_selectedPath->filename().string().c_str());
    m_fileLabel->limitLabelWidth(400.f, 0.68f, 0.4f);

    std::ostringstream oss;
    oss << modeToLabel(f.mode) << " | " << f.width << "x" << f.height
        << " @ " << static_cast<int>(f.fps) << "fps | "
        << f.frameCount << " frames | Obj ID " << f.pixelObjectId
        << (f.hasAudio() ? " | Con Audio" : " | Sin Audio");
    m_infoLabel->setString(oss.str().c_str());
    m_infoLabel->limitLabelWidth(410.f, 0.62f, 0.38f);
}

void ImportPopup::onCycleZLayer(CCObject*) {
    m_zLayerIdx = (m_zLayerIdx + 1) % static_cast<int>(kZLayers.size());
    m_config.zLayer = kZLayers[m_zLayerIdx].value;
    m_zLayerLabel->setString(kZLayers[m_zLayerIdx].name);
}

void ImportPopup::onCycleScale(CCObject*) {
    m_scaleIdx = (m_scaleIdx + 1) % static_cast<int>(kScales.size());
    m_config.screenScale = kScales[m_scaleIdx];
    m_scaleLabel->setString(kScaleNames[m_scaleIdx]);
}

void ImportPopup::onCycleZoom(CCObject*) {
    m_zoomIdx = (m_zoomIdx + 1) % static_cast<int>(kZooms.size());
    m_config.cameraZoom = kZooms[m_zoomIdx];
    m_zoomLabel->setString(kZoomNames[m_zoomIdx]);
}

void ImportPopup::onToggleFollowX(CCObject* sender) {
    auto* toggler = typeinfo_cast<CCMenuItemToggler*>(sender);
    if (toggler) {
        m_config.followPlayerX = !toggler->isToggled();
    }
}

void ImportPopup::onToggleFollowY(CCObject* sender) {
    auto* toggler = typeinfo_cast<CCMenuItemToggler*>(sender);
    if (toggler) {
        m_config.followPlayerY = !toggler->isToggled();
    }
}

void ImportPopup::onToggleNong(CCObject* sender) {
    auto* toggler = typeinfo_cast<CCMenuItemToggler*>(sender);
    if (toggler) {
        m_config.exportNongAudio = !toggler->isToggled();
    }
}

void ImportPopup::onImport(CCObject*) {
    if (!m_loadedFile || !m_selectedPath) {
        Notification::create("Primero selecciona un archivo .gdvid", NotificationIcon::Warning)->show();
        return;
    }

    if (m_songIdInput) {
        try {
            m_config.nongSongId = std::stoi(m_songIdInput->getString());
        } catch (...) {
            m_config.nongSongId = 900001;
        }
    }

    auto installed = installManagedAssets(*m_selectedPath, *m_loadedFile);
    if (installed.isErr()) {
        FLAlertLayer::create("Error al guardar assets", installed.unwrapErr(), "OK")->show();
        return;
    }
    std::string videoId = std::move(installed).unwrap();

    if (m_isEditorMode && m_editor) {
        auto centerPos = m_editor->m_gameState.m_cameraPosition;
        if (centerPos.x == 0.0f && centerPos.y == 0.0f) {
            centerPos = cocos2d::CCPoint{450.0f, 450.0f};
        }
        m_config.fixedWorldX = centerPos.x;
        m_config.fixedWorldY = centerPos.y;
        auto res = insertIntoEditor(m_editor, *m_loadedFile, videoId, m_config);
        if (res.isErr()) {
            FLAlertLayer::create("Error al insertar", res.unwrapErr(), "OK")->show();
            return;
        }
        auto stats = res.unwrap();
        std::ostringstream msg;
        msg << "Video insertado en el nivel.\n"
            << "Objetos creados: " << stats.objectCountEstimate << "\n"
            << "Grupo base: " << stats.baseGroupId << " | Color base: " << stats.baseColorId;
        if (stats.wroteNongAudio) {
            msg << "\nAudio NONG guardado como ID " << m_config.nongSongId;
        }
        Notification::create("Video insertado correctamente", NotificationIcon::Success)->show();
        FLAlertLayer::create("Video2GD", msg.str(), "OK")->show();
        this->onClose(nullptr);
        return;
    }

    auto res = createShowcaseLevel(*m_loadedFile, videoId, m_config);
    if (res.isErr()) {
        FLAlertLayer::create("Error al crear nivel", res.unwrapErr(), "OK")->show();
        return;
    }
    auto stats = res.unwrap();
    if (m_browser && m_browser->m_searchObject) {
        m_browser->loadPage(m_browser->m_searchObject);
    }

    std::ostringstream msg;
    msg << "Nivel '" << m_loadedFile->name << "' creado en Mis Niveles.\n"
        << "Objetos totales: " << stats.objectCountEstimate;
    if (m_loadedFile->mode == GdvidMode::RuntimeRgb && m_loadedFile->hasAudio()) {
        msg << "\nAudio sincronizado automaticamente en Tiempo Real.";
    } else if (stats.wroteNongAudio) {
        msg << "\nAudio NONG guardado como Song ID " << m_config.nongSongId << ".";
    }
    Notification::create("Nivel creado en Mis Niveles", NotificationIcon::Success)->show();
    FLAlertLayer::create("Video2GD", msg.str(), "OK")->show();
    this->onClose(nullptr);
}

} // namespace vgd
