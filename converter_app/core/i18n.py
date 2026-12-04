"""Bilingual (ES/EN) localization helpers and translation dictionary for Video2GD."""

from __future__ import annotations

import json
import locale
import os
from pathlib import Path
from typing import Dict

SUPPORTED_LANGS = ("es", "en")


def _config_path() -> Path:
    base = os.environ.get("APPDATA") or str(Path.home())
    return Path(base) / "Video2GD" / "config.json"


def detect_default_lang() -> str:
    """Load persisted language preference or infer from system locale."""
    cfg = _config_path()
    if cfg.is_file():
        try:
            data = json.loads(cfg.read_text(encoding="utf-8"))
            lang = data.get("lang")
            if lang in SUPPORTED_LANGS:
                return lang
        except Exception:
            pass

    try:
        loc, _ = locale.getlocale()
        if loc and loc.lower().startswith(("es", "spanish")):
            return "es"
    except Exception:
        pass
    return "en"


def save_lang(lang: str) -> None:
    """Persist user language choice in %APPDATA%/Video2GD/config.json."""
    if lang not in SUPPORTED_LANGS:
        return
    cfg = _config_path()
    try:
        cfg.parent.mkdir(parents=True, exist_ok=True)
        cfg.write_text(json.dumps({"lang": lang}, indent=2), encoding="utf-8")
    except Exception:
        pass


TRANSLATIONS: Dict[str, Dict[str, str]] = {
    "es": {
        "window_title": "Video2GD (.gdvid) — Conversor y Visor para Geode",
        "left_header": "Conversor y Visor .gdvid",
        "btn_pick_video": "Elegir Video (.mp4/.gif)",
        "btn_open_gdvid": "Abrir .gdvid (Visor)",
        "no_file_loaded": "Ningún video o .gdvid cargado",
        "lbl_level_name": "Nombre del nivel:",
        "default_level_name": "Mi Video2GD",
        "lbl_start_s": "Inicio (s):",
        "lbl_end_s": "Fin (s):",
        "lbl_preset": "Preset rápido:",
        "lbl_export_mode": "Modo de exportación:",
        "lbl_width": "Ancho:",
        "lbl_height": "Alto:",
        "lbl_fps": "FPS:",
        "lbl_fit": "Ajuste:",
        "btn_auto_ratio": "Auto Ratio",
        "lbl_delta": "Umbral Delta RGB (Modo Vanilla RGB): {val}",
        "lbl_palette": "Colores de paleta (Modo Rectángulos): {val}",
        "chk_bw": "Blanco/Negro (2 col.)",
        "chk_skip_bg": "Optimizar fondo",
        "chk_dither": "Dither",
        "lbl_gd_item": "Item de GD para píxeles:",
        "custom_obj_id": "ID Personalizado...",
        "lbl_object_id": "Object ID:",
        "chk_include_audio": "Incluir audio (.mp3 dentro del .gdvid)",
        "chk_export_mp3": "Exportar también archivo .mp3 separado (para NONG)",
        "btn_preview": "Generar Vista Previa y Calcular Objetos",
        "btn_export": "Exportar Archivo .gdvid",
        "btn_extract_mp3": "Extraer .mp3",
        "btn_assoc": "Asociar .gdvid a App",
        "btn_install_mod": "Instalar / Actualizar Mod en GD",
        "status_installing_mod": "Descargando última versión del mod de Geode...",
        "dlg_select_gd_dir": "Selecciona la carpeta de Geometry Dash",
        "info_mod_installed_title": "Mod de Geode instalado",
        "info_mod_installed_body": "Se instaló Video2GD ({tag}) en:\n{path}\n\nReinicia Geometry Dash si estaba abierto.",
        "err_install_mod_title": "Error al instalar el mod",
        "status_ready": "Listo.",
        "right_header": "Vista Previa Pixelada (Cómo se verá en GD)",
        "preview_placeholder": "Carga un video o abre un .gdvid para previsualizar",
        "btn_play": "▶ Reproducir",
        "btn_pause": "⏸ Pausar",
        "est_title_default": "Estimador de Nivel de Geometry Dash",
        "est_body_default": "Genera la vista previa o abre un .gdvid para ver el peso y estadísticas del nivel.",
        "est_title_fmt": "Estimador GD — {label}",
        "est_body_fmt": (
            "Objetos de pantalla: {screen:,}   |   Triggers: {triggers:,}\n"
            "Total de objetos en nivel: {total:,}   |   "
            "Color Channels: {channels}   |   Group IDs: {groups}\n"
            "Tamaño estimado .gdvid: {kb:,.1f} KB"
        ),
        "mode_runtime": "Tiempo Real (Mod — Alta calidad y duración)",
        "mode_vanilla_rgb": "Vanilla RGB (Color Triggers 899 — 100% compartible)",
        "mode_vanilla_rects": "Vanilla Rectángulos (Toggle Triggers 1049 — Estilo Bad Apple/Anime)",
        "fit_contain": "Contener (Bordes negros)",
        "fit_cover": "Llenar (Sin bordes / Recortar)",
        "fit_stretch": "Estirar",
        "preset_rt_64": "Tiempo Real 64×36 @ 24fps",
        "preset_rt_96": "Tiempo Real HD 96×54 @ 24fps",
        "preset_rt_128": "Tiempo Real Full 128×72 @ 24fps",
        "preset_rt_160": "Tiempo Real Ultra 160×90 @ 24fps",
        "preset_rt_128_30": "Tiempo Real Fluido 128×72 @ 30fps",
        "preset_vrgb_32": "Vanilla RGB 32×18 @ 12fps",
        "preset_vrgb_38": "Vanilla RGB 38×21 @ 10fps",
        "preset_ba_64": "Vanilla Bad Apple 64×36 @ 15fps (B/N)",
        "preset_anime_56": "Vanilla Anime 56×32 @ 12fps (12 colores)",
        "obj_solid": "Bloque Sólido Blanco (ID 211)",
        "obj_classic": "Bloque Clásico Tintable (ID 1)",
        "obj_circle": "Círculo / Punto Sólido (ID 1764)",
        "obj_glow": "Glow Cuadrado Suave (ID 1888)",
        "obj_orb": "Píxel Pequeño / Orbe Decorativo (ID 725)",
        "with_audio": "con audio",
        "without_audio": "sin audio",
        "dlg_select_video": "Seleccionar Video",
        "dlg_videos": "Videos",
        "dlg_all_files": "Todos los archivos",
        "dlg_open_gdvid": "Abrir Archivo .gdvid",
        "dlg_save_gdvid": "Guardar archivo .gdvid",
        "dlg_save_mp3": "Guardar audio MP3",
        "err_read_video": "Error al leer video",
        "info_no_video_title": "Sin video",
        "info_no_video_ratio": "Carga un video primero para ajustar su proporción.",
        "info_missing_video_title": "Falta video",
        "info_missing_video_prev": "Selecciona un archivo de video o abre un .gdvid existente.",
        "info_missing_video_exp": "Primero selecciona un archivo de video.",
        "err_invalid_params_title": "Parámetros inválidos",
        "err_invalid_params_prev": "Verifica que resolución, FPS, inicio/fin y Object ID sean números válidos.",
        "err_invalid_params_exp": "Verifica los campos numéricos.",
        "status_video_loaded": "Video cargado. Genera la vista previa o exporta directamente.",
        "status_loading_gdvid": "Cargando {name}...",
        "status_gdvid_loaded": "Archivo .gdvid cargado: {name}",
        "status_extracting": "Extrayendo fotogramas y calculando objetos...",
        "status_preview_ready": "Vista previa lista ({count} fotogramas).",
        "status_exporting": "Procesando y exportando .gdvid...",
        "status_exported": "¡Exportado! {name} ({kb:.1f} KB)",
        "status_error": "Error: {msg}",
        "err_open_gdvid": "No se pudo abrir .gdvid: {err}",
        "err_title": "Error",
        "info_no_audio_title": "Sin audio",
        "info_no_audio_body": "Este .gdvid no contiene audio MP3 embebido.",
        "info_mp3_saved_title": "Audio extraído",
        "info_mp3_saved_body": "Se guardó el audio en:\n{path}",
        "info_assoc_title": "Asociación registrada",
        "info_assoc_body": "Los archivos .gdvid ahora se abrirán con Video2GD al hacer doble clic.\n\nComando:\n{cmd}",
        "err_assoc_title": "Error al asociar .gdvid",
        "info_export_title": "Exportación completa",
        "info_export_body": "Archivo guardado en:\n{path}\nTamaño: {kb:.1f} KB\nTotal de objetos GD: {total:,}{mp3_note}",
        "info_export_mp3_note": "\nAudio NONG exportado: {name}",
        "viewer_tag": "[VISOR .gdvid]",
    },
    "en": {
        "window_title": "Video2GD (.gdvid) — Geode Converter & Viewer",
        "left_header": ".gdvid Converter & Viewer",
        "btn_pick_video": "Choose Video (.mp4/.gif)",
        "btn_open_gdvid": "Open .gdvid (Viewer)",
        "no_file_loaded": "No video or .gdvid loaded",
        "lbl_level_name": "Level name:",
        "default_level_name": "My Video2GD",
        "lbl_start_s": "Start (s):",
        "lbl_end_s": "End (s):",
        "lbl_preset": "Quick preset:",
        "lbl_export_mode": "Export mode:",
        "lbl_width": "Width:",
        "lbl_height": "Height:",
        "lbl_fps": "FPS:",
        "lbl_fit": "Fit:",
        "btn_auto_ratio": "Auto Ratio",
        "lbl_delta": "RGB Delta Threshold (Vanilla RGB): {val}",
        "lbl_palette": "Palette colors (Rectangles mode): {val}",
        "chk_bw": "Black & White (2 col.)",
        "chk_skip_bg": "Optimize BG",
        "chk_dither": "Dither",
        "lbl_gd_item": "GD item for pixels:",
        "custom_obj_id": "Custom ID...",
        "lbl_object_id": "Object ID:",
        "chk_include_audio": "Include audio (.mp3 inside .gdvid)",
        "chk_export_mp3": "Also export separate .mp3 file (for NONG)",
        "btn_preview": "Generate Preview & Estimate Objects",
        "btn_export": "Export .gdvid File",
        "btn_extract_mp3": "Extract .mp3",
        "btn_assoc": "Associate .gdvid to App",
        "btn_install_mod": "Install / Update Mod in GD",
        "status_installing_mod": "Downloading latest Geode mod release...",
        "dlg_select_gd_dir": "Select your Geometry Dash folder",
        "info_mod_installed_title": "Geode Mod Installed",
        "info_mod_installed_body": "Installed Video2GD ({tag}) to:\n{path}\n\nRestart Geometry Dash if it is currently running.",
        "err_install_mod_title": "Failed to install Geode mod",
        "status_ready": "Ready.",
        "right_header": "Pixelated Preview (How it will look in GD)",
        "preview_placeholder": "Load a video or open a .gdvid file to preview",
        "btn_play": "▶ Play",
        "btn_pause": "⏸ Pause",
        "est_title_default": "Geometry Dash Level Estimator",
        "est_body_default": "Generate a preview or open a .gdvid file to inspect object count and stats.",
        "est_title_fmt": "GD Estimator — {label}",
        "est_body_fmt": (
            "Screen objects: {screen:,}   |   Triggers: {triggers:,}\n"
            "Total level objects: {total:,}   |   "
            "Color Channels: {channels}   |   Group IDs: {groups}\n"
            "Estimated .gdvid size: {kb:,.1f} KB"
        ),
        "mode_runtime": "Realtime (Mod — High quality & unlimited length)",
        "mode_vanilla_rgb": "Vanilla RGB (Color Triggers 899 — 100% shareable)",
        "mode_vanilla_rects": "Vanilla Rectangles (Toggle Triggers 1049 — Bad Apple/Anime)",
        "fit_contain": "Contain (Black bars)",
        "fit_cover": "Cover (Fill / Crop)",
        "fit_stretch": "Stretch",
        "preset_rt_64": "Realtime 64×36 @ 24fps",
        "preset_rt_96": "Realtime HD 96×54 @ 24fps",
        "preset_rt_128": "Realtime Full 128×72 @ 24fps",
        "preset_rt_160": "Realtime Ultra 160×90 @ 24fps",
        "preset_rt_128_30": "Realtime Smooth 128×72 @ 30fps",
        "preset_vrgb_32": "Vanilla RGB 32×18 @ 12fps",
        "preset_vrgb_38": "Vanilla RGB 38×21 @ 10fps",
        "preset_ba_64": "Vanilla Bad Apple 64×36 @ 15fps (B/W)",
        "preset_anime_56": "Vanilla Anime 56×32 @ 12fps (12 colors)",
        "obj_solid": "White Solid Block (ID 211)",
        "obj_classic": "Tintable Classic Block (ID 1)",
        "obj_circle": "Solid Circle / Dot (ID 1764)",
        "obj_glow": "Soft Square Glow (ID 1888)",
        "obj_orb": "Small Pixel / Deco Orb (ID 725)",
        "with_audio": "with audio",
        "without_audio": "no audio",
        "dlg_select_video": "Select Video",
        "dlg_videos": "Videos",
        "dlg_all_files": "All files",
        "dlg_open_gdvid": "Open .gdvid File",
        "dlg_save_gdvid": "Save .gdvid File",
        "dlg_save_mp3": "Save MP3 Audio",
        "err_read_video": "Failed to read video",
        "info_no_video_title": "No video",
        "info_no_video_ratio": "Load a video first to match its aspect ratio.",
        "info_missing_video_title": "Missing video",
        "info_missing_video_prev": "Select a video file or open an existing .gdvid.",
        "info_missing_video_exp": "Select a video file first.",
        "err_invalid_params_title": "Invalid parameters",
        "err_invalid_params_prev": "Make sure width, height, FPS, start/end, and Object ID are valid numbers.",
        "err_invalid_params_exp": "Check numeric fields.",
        "status_video_loaded": "Video loaded. Generate preview or export directly.",
        "status_loading_gdvid": "Loading {name}...",
        "status_gdvid_loaded": ".gdvid file loaded: {name}",
        "status_extracting": "Extracting frames and computing objects...",
        "status_preview_ready": "Preview ready ({count} frames).",
        "status_exporting": "Processing and exporting .gdvid...",
        "status_exported": "Exported! {name} ({kb:.1f} KB)",
        "status_error": "Error: {msg}",
        "err_open_gdvid": "Could not open .gdvid: {err}",
        "err_title": "Error",
        "info_no_audio_title": "No audio",
        "info_no_audio_body": "This .gdvid file has no embedded MP3 audio.",
        "info_mp3_saved_title": "Audio extracted",
        "info_mp3_saved_body": "Audio saved to:\n{path}",
        "info_assoc_title": "Association registered",
        "info_assoc_body": ".gdvid files will now open with Video2GD on double-click.\n\nCommand:\n{cmd}",
        "err_assoc_title": "Failed to associate .gdvid",
        "info_export_title": "Export complete",
        "info_export_body": "File saved to:\n{path}\nSize: {kb:.1f} KB\nTotal GD objects: {total:,}{mp3_note}",
        "info_export_mp3_note": "\nExported NONG audio: {name}",
        "viewer_tag": "[.gdvid VIEWER]",
    },
}


def tr(lang: str, key: str, **kwargs) -> str:
    table = TRANSLATIONS.get(lang) or TRANSLATIONS["en"]
    text = table.get(key) or TRANSLATIONS["en"].get(key, key)
    return text.format(**kwargs) if kwargs else text
