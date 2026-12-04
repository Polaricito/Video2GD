"""CustomTkinter desktop GUI for converting videos into .gdvid and previewing .gdvid files."""

from __future__ import annotations

from pathlib import Path
import threading
import time
from tkinter import filedialog, messagebox
from typing import Dict, List, Optional, Tuple

import customtkinter as ctk
import numpy as np
from PIL import Image, ImageTk

from core.audio_preview import AudioPreviewPlayer
from core.estimator import EstimateReport, estimate_level_stats
from core.file_assoc import register_gdvid_association
from core.gdvid_format import (
    MODE_RUNTIME_RGB,
    MODE_VANILLA_RECTS,
    MODE_VANILLA_RGB,
    read_gdvid,
    write_gdvid,
)
from core.i18n import detect_default_lang, save_lang, tr
from core.mod_installer import find_gd_dir, install_latest_geode_mod
from core.processor import (
    build_greedy_frames,
    reconstruct_rects_frame,
    validate_mode_limits,
)
from core.video_loader import (
    VideoInfo,
    extract_audio_mp3,
    extract_frames,
    probe_video,
)


MODE_SPECS: List[Tuple[str, int]] = [
    ("mode_runtime", MODE_RUNTIME_RGB),
    ("mode_vanilla_rgb", MODE_VANILLA_RGB),
    ("mode_vanilla_rects", MODE_VANILLA_RECTS),
]

FIT_SPECS: List[Tuple[str, str]] = [
    ("fit_contain", "contain"),
    ("fit_cover", "cover"),
    ("fit_stretch", "stretch"),
]

PRESET_SPECS: List[Tuple[str, Tuple[int, int, int, float, int, int, bool]]] = [
    ("preset_rt_64", (MODE_RUNTIME_RGB, 64, 36, 24.0, 12, 8, False)),
    ("preset_rt_96", (MODE_RUNTIME_RGB, 96, 54, 24.0, 12, 8, False)),
    ("preset_rt_128", (MODE_RUNTIME_RGB, 128, 72, 24.0, 12, 8, False)),
    ("preset_rt_160", (MODE_RUNTIME_RGB, 160, 90, 24.0, 12, 8, False)),
    ("preset_rt_128_30", (MODE_RUNTIME_RGB, 128, 72, 30.0, 12, 8, False)),
    ("preset_vrgb_32", (MODE_VANILLA_RGB, 32, 18, 12.0, 14, 8, False)),
    ("preset_vrgb_38", (MODE_VANILLA_RGB, 38, 21, 10.0, 16, 8, False)),
    ("preset_ba_64", (MODE_VANILLA_RECTS, 64, 36, 15.0, 12, 2, True)),
    ("preset_anime_56", (MODE_VANILLA_RECTS, 56, 32, 12.0, 12, 12, False)),
]

PIXEL_OBJ_SPECS: List[Tuple[str, int]] = [
    ("obj_solid", 211),
    ("obj_classic", 1),
    ("obj_circle", 1764),
    ("obj_glow", 1888),
    ("obj_orb", 725),
]


class VideoConverterApp(ctk.CTk):
    def __init__(self, initial_gdvid: Optional[Path] = None) -> None:
        super().__init__()
        ctk.set_appearance_mode("dark")
        ctk.set_default_color_theme("blue")

        self.lang: str = detect_default_lang()
        self.geometry("1200x800")
        self.minsize(1040, 700)

        icon_path = Path(__file__).resolve().parents[1] / "assets" / "app_icon.ico"
        if icon_path.is_file():
            try:
                self.iconbitmap(str(icon_path))
            except Exception:
                pass

        self.video_info: Optional[VideoInfo] = None
        self.loaded_gdvid_audio: bytes = b""
        self.loaded_gdvid_meta: Optional[Tuple[str, int, int, float, bool]] = None
        self.last_report: Optional[EstimateReport] = None
        self.preview_frames: Optional[np.ndarray] = None
        self.preview_rects: Optional[List[List[Tuple[int, int, int, int, int]]]] = None
        self.preview_palette: Optional[List[Tuple[int, int, int]]] = None
        self.preview_fps: float = 24.0
        self.preview_idx: int = 0
        self.is_playing: bool = False
        self._play_after_id: Optional[str] = None
        self._play_start_wall: float = 0.0
        self._play_start_frame: int = 0
        self._busy: bool = False
        self._photo_ref: Optional[ImageTk.PhotoImage] = None
        self.audio_player = AudioPreviewPlayer()

        # Logical selection state independent of UI language
        self.selected_mode: int = MODE_RUNTIME_RGB
        self.selected_fit: str = "contain"
        self.selected_preset_key: str = "preset_rt_128"
        self.selected_obj_key: str = "obj_solid"

        self._build_ui()
        self._apply_language()
        self.protocol("WM_DELETE_WINDOW", self._on_close)

        if initial_gdvid is not None:
            self.after(150, lambda p=initial_gdvid: self.open_gdvid_file(p))

    def _t(self, key: str, **kwargs) -> str:
        return tr(self.lang, key, **kwargs)

    def _build_ui(self) -> None:
        self.grid_columnconfigure(0, weight=0, minsize=465)
        self.grid_columnconfigure(1, weight=1)
        self.grid_rowconfigure(0, weight=1)

        left = ctk.CTkScrollableFrame(self, width=455, corner_radius=10)
        left.grid(row=0, column=0, padx=(14, 7), pady=14, sticky="nsew")
        left.grid_columnconfigure(1, weight=1)

        row = 0
        header_row = ctk.CTkFrame(left, fg_color="transparent")
        header_row.grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 10), sticky="ew")
        header_row.grid_columnconfigure(0, weight=1)
        self.left_header_lbl = ctk.CTkLabel(
            header_row, text="", font=ctk.CTkFont(size=18, weight="bold")
        )
        self.left_header_lbl.grid(row=0, column=0, sticky="w")

        self.lang_switch = ctk.CTkSegmentedButton(
            header_row,
            values=["Español", "English"],
            width=136,
            command=self._on_lang_switch,
        )
        self.lang_switch.set("Español" if self.lang == "es" else "English")
        self.lang_switch.grid(row=0, column=1, sticky="e")
        row += 1

        top_btns = ctk.CTkFrame(left, fg_color="transparent")
        top_btns.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        top_btns.grid_columnconfigure((0, 1), weight=1)
        self.file_btn = ctk.CTkButton(top_btns, text="", command=self._on_pick_video)
        self.file_btn.grid(row=0, column=0, padx=(0, 4), sticky="ew")
        self.open_gdvid_btn = ctk.CTkButton(
            top_btns, text="", fg_color="#0F766E", hover_color="#0D9488", command=self._on_pick_gdvid
        )
        self.open_gdvid_btn.grid(row=0, column=1, padx=(4, 0), sticky="ew")
        row += 1

        self.file_label = ctk.CTkLabel(
            left, text="", text_color="#9CA3AF", wraplength=410, justify="left"
        )
        self.file_label.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="w")
        row += 1

        self.level_name_lbl = ctk.CTkLabel(left, text="")
        self.level_name_lbl.grid(row=row, column=0, padx=10, pady=4, sticky="w")
        self.name_var = ctk.StringVar(value=self._t("default_level_name"))
        ctk.CTkEntry(left, textvariable=self.name_var).grid(row=row, column=1, padx=10, pady=4, sticky="ew")
        row += 1

        trim_frame = ctk.CTkFrame(left, fg_color="transparent")
        trim_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=4, sticky="ew")
        trim_frame.grid_columnconfigure((1, 3), weight=1)
        self.start_lbl = ctk.CTkLabel(trim_frame, text="")
        self.start_lbl.grid(row=0, column=0, padx=(0, 4), sticky="w")
        self.start_var = ctk.StringVar(value="0.0")
        ctk.CTkEntry(trim_frame, textvariable=self.start_var, width=75).grid(row=0, column=1, padx=(0, 10), sticky="ew")
        self.end_lbl = ctk.CTkLabel(trim_frame, text="")
        self.end_lbl.grid(row=0, column=2, padx=(0, 4), sticky="w")
        self.end_var = ctk.StringVar(value="10.0")
        ctk.CTkEntry(trim_frame, textvariable=self.end_var, width=75).grid(row=0, column=3, sticky="ew")
        row += 1

        self.preset_lbl = ctk.CTkLabel(left, text="")
        self.preset_lbl.grid(row=row, column=0, padx=10, pady=4, sticky="w")
        self.preset_var = ctk.StringVar(value="")
        self.preset_menu = ctk.CTkOptionMenu(
            left, values=[""], variable=self.preset_var, command=self._apply_preset
        )
        self.preset_menu.grid(row=row, column=1, padx=10, pady=4, sticky="ew")
        row += 1

        self.export_mode_lbl = ctk.CTkLabel(left, text="")
        self.export_mode_lbl.grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 2), sticky="w")
        row += 1
        self.mode_var = ctk.StringVar(value="")
        self.mode_menu = ctk.CTkOptionMenu(
            left, values=[""], variable=self.mode_var, command=self._on_mode_selected
        )
        self.mode_menu.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="ew")
        row += 1

        dim_frame = ctk.CTkFrame(left, fg_color="transparent")
        dim_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=4, sticky="ew")
        dim_frame.grid_columnconfigure((1, 3, 5), weight=1)
        self.width_lbl = ctk.CTkLabel(dim_frame, text="")
        self.width_lbl.grid(row=0, column=0, padx=(0, 4))
        self.width_var = ctk.StringVar(value="128")
        ctk.CTkEntry(dim_frame, textvariable=self.width_var, width=52).grid(row=0, column=1, padx=(0, 6), sticky="ew")
        self.height_lbl = ctk.CTkLabel(dim_frame, text="")
        self.height_lbl.grid(row=0, column=2, padx=(0, 4))
        self.height_var = ctk.StringVar(value="72")
        ctk.CTkEntry(dim_frame, textvariable=self.height_var, width=52).grid(row=0, column=3, padx=(0, 6), sticky="ew")
        self.fps_lbl = ctk.CTkLabel(dim_frame, text="")
        self.fps_lbl.grid(row=0, column=4, padx=(0, 4))
        self.fps_var = ctk.StringVar(value="24")
        ctk.CTkEntry(dim_frame, textvariable=self.fps_var, width=48).grid(row=0, column=5, sticky="ew")
        row += 1

        fit_frame = ctk.CTkFrame(left, fg_color="transparent")
        fit_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=4, sticky="ew")
        fit_frame.grid_columnconfigure(1, weight=1)
        self.fit_lbl = ctk.CTkLabel(fit_frame, text="")
        self.fit_lbl.grid(row=0, column=0, padx=(0, 6))
        self.fit_var = ctk.StringVar(value="")
        self.fit_menu = ctk.CTkOptionMenu(
            fit_frame, values=[""], variable=self.fit_var, command=self._on_fit_selected
        )
        self.fit_menu.grid(row=0, column=1, padx=(0, 6), sticky="ew")
        self.auto_ratio_btn = ctk.CTkButton(fit_frame, text="", width=92, command=self._auto_aspect_height)
        self.auto_ratio_btn.grid(row=0, column=2)
        row += 1

        self.delta_label = ctk.CTkLabel(left, text="")
        self.delta_label.grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 0), sticky="w")
        row += 1
        self.delta_slider = ctk.CTkSlider(
            left, from_=0, to=48, number_of_steps=48, command=self._on_delta_slide
        )
        self.delta_slider.set(12)
        self.delta_slider.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        row += 1

        self.palette_label = ctk.CTkLabel(left, text="")
        self.palette_label.grid(row=row, column=0, columnspan=2, padx=10, pady=(6, 0), sticky="w")
        row += 1
        self.palette_slider = ctk.CTkSlider(
            left, from_=2, to=32, number_of_steps=30, command=self._on_palette_slide
        )
        self.palette_slider.set(8)
        self.palette_slider.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        row += 1

        flags_frame = ctk.CTkFrame(left, fg_color="transparent")
        flags_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=2, sticky="ew")
        self.bw_var = ctk.BooleanVar(value=False)
        self.skip_bg_var = ctk.BooleanVar(value=True)
        self.dither_var = ctk.BooleanVar(value=False)
        self.chk_bw = ctk.CTkCheckBox(flags_frame, text="", variable=self.bw_var, command=self._on_settings_changed)
        self.chk_bw.pack(side="left", padx=(0, 10))
        self.chk_skip_bg = ctk.CTkCheckBox(flags_frame, text="", variable=self.skip_bg_var)
        self.chk_skip_bg.pack(side="left", padx=(0, 10))
        self.chk_dither = ctk.CTkCheckBox(flags_frame, text="", variable=self.dither_var)
        self.chk_dither.pack(side="left")
        row += 1

        self.gd_item_lbl = ctk.CTkLabel(left, text="")
        self.gd_item_lbl.grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 2), sticky="w")
        row += 1
        self.obj_preset_var = ctk.StringVar(value="")
        self.obj_preset_menu = ctk.CTkOptionMenu(
            left, values=[""], variable=self.obj_preset_var, command=self._on_obj_preset_changed
        )
        self.obj_preset_menu.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 4), sticky="ew")
        row += 1

        obj_id_frame = ctk.CTkFrame(left, fg_color="transparent")
        obj_id_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=2, sticky="ew")
        self.obj_id_lbl = ctk.CTkLabel(obj_id_frame, text="")
        self.obj_id_lbl.pack(side="left", padx=(0, 8))
        self.obj_id_var = ctk.StringVar(value="211")
        ctk.CTkEntry(obj_id_frame, textvariable=self.obj_id_var, width=85).pack(side="left")
        row += 1

        self.include_audio_var = ctk.BooleanVar(value=True)
        self.export_mp3_var = ctk.BooleanVar(value=False)
        self.chk_include_audio = ctk.CTkCheckBox(left, text="", variable=self.include_audio_var)
        self.chk_include_audio.grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 2), sticky="w")
        row += 1
        self.chk_export_mp3 = ctk.CTkCheckBox(left, text="", variable=self.export_mp3_var)
        self.chk_export_mp3.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="w")
        row += 1

        self.preview_btn = ctk.CTkButton(
            left, text="", fg_color="#374151", hover_color="#4B5563", command=self._on_generate_preview
        )
        self.preview_btn.grid(row=row, column=0, columnspan=2, padx=10, pady=(4, 6), sticky="ew")
        row += 1

        self.export_btn = ctk.CTkButton(
            left, text="", height=40, font=ctk.CTkFont(size=14, weight="bold"), command=self._on_export
        )
        self.export_btn.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        row += 1

        util_btns = ctk.CTkFrame(left, fg_color="transparent")
        util_btns.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        util_btns.grid_columnconfigure((0, 1), weight=1)
        self.extract_mp3_btn = ctk.CTkButton(
            util_btns, text="", fg_color="#4B5563", hover_color="#6B7280",
            command=self._on_extract_mp3, state="disabled"
        )
        self.extract_mp3_btn.grid(row=0, column=0, padx=(0, 4), sticky="ew")
        self.assoc_btn = ctk.CTkButton(
            util_btns, text="", fg_color="#1D4ED8", hover_color="#2563EB",
            command=self._on_associate_gdvid
        )
        self.assoc_btn.grid(row=0, column=1, padx=(4, 0), sticky="ew")
        row += 1

        self.install_mod_btn = ctk.CTkButton(
            left,
            text="",
            fg_color="#6D28D9",
            hover_color="#7C3AED",
            command=self._on_install_geode_mod,
        )
        self.install_mod_btn.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        row += 1

        self.progress = ctk.CTkProgressBar(left)
        self.progress.set(0)
        self.progress.grid(row=row, column=0, columnspan=2, padx=10, pady=(2, 4), sticky="ew")
        row += 1

        self.status_label = ctk.CTkLabel(left, text="", text_color="#9CA3AF", wraplength=410, justify="left")
        self.status_label.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="w")

        # --- Right preview & estimator column ---
        right = ctk.CTkFrame(self, corner_radius=10)
        right.grid(row=0, column=1, padx=(7, 14), pady=14, sticky="nsew")
        right.grid_rowconfigure(1, weight=1)
        right.grid_columnconfigure(0, weight=1)

        self.right_header_lbl = ctk.CTkLabel(
            right, text="", font=ctk.CTkFont(size=17, weight="bold")
        )
        self.right_header_lbl.grid(row=0, column=0, padx=14, pady=(12, 6), sticky="w")

        self.preview_canvas = ctk.CTkLabel(
            right, text="", fg_color="#111827", corner_radius=8
        )
        self.preview_canvas.grid(row=1, column=0, padx=14, pady=6, sticky="nsew")

        ctrl = ctk.CTkFrame(right, fg_color="transparent")
        ctrl.grid(row=2, column=0, padx=14, pady=(4, 8), sticky="ew")
        ctrl.grid_columnconfigure(1, weight=1)
        self.play_btn = ctk.CTkButton(ctrl, text="", width=115, command=self._toggle_play)
        self.play_btn.grid(row=0, column=0, padx=(0, 10))
        self.scrub_slider = ctk.CTkSlider(ctrl, from_=0, to=1, command=self._on_scrub)
        self.scrub_slider.set(0)
        self.scrub_slider.grid(row=0, column=1, sticky="ew")
        self.frame_info_label = ctk.CTkLabel(ctrl, text="0 / 0", width=95)
        self.frame_info_label.grid(row=0, column=2, padx=(10, 0))

        self.est_card = ctk.CTkFrame(right, corner_radius=8, fg_color="#1F2937")
        self.est_card.grid(row=3, column=0, padx=14, pady=(4, 14), sticky="ew")
        self.est_title = ctk.CTkLabel(
            self.est_card, text="", font=ctk.CTkFont(size=14, weight="bold")
        )
        self.est_title.pack(anchor="w", padx=12, pady=(8, 2))
        self.est_body = ctk.CTkLabel(
            self.est_card, text="", justify="left", text_color="#D1D5DB"
        )
        self.est_body.pack(anchor="w", padx=12, pady=(0, 8))

    def _on_lang_switch(self, choice: str) -> None:
        new_lang = "es" if choice == "Español" else "en"
        if new_lang == self.lang:
            return
        old_default = tr(self.lang, "default_level_name")
        self.lang = new_lang
        save_lang(new_lang)
        if self.name_var.get() == old_default:
            self.name_var.set(self._t("default_level_name"))
        self._apply_language()

    def _apply_language(self) -> None:
        self.title(self._t("window_title"))
        self.left_header_lbl.configure(text=self._t("left_header"))
        self.file_btn.configure(text=self._t("btn_pick_video"))
        self.open_gdvid_btn.configure(text=self._t("btn_open_gdvid"))
        self.level_name_lbl.configure(text=self._t("lbl_level_name"))
        self.start_lbl.configure(text=self._t("lbl_start_s"))
        self.end_lbl.configure(text=self._t("lbl_end_s"))
        self.preset_lbl.configure(text=self._t("lbl_preset"))
        self.export_mode_lbl.configure(text=self._t("lbl_export_mode"))
        self.width_lbl.configure(text=self._t("lbl_width"))
        self.height_lbl.configure(text=self._t("lbl_height"))
        self.fps_lbl.configure(text=self._t("lbl_fps"))
        self.fit_lbl.configure(text=self._t("lbl_fit"))
        self.auto_ratio_btn.configure(text=self._t("btn_auto_ratio"))
        self.delta_label.configure(text=self._t("lbl_delta", val=int(round(self.delta_slider.get()))))
        self.palette_label.configure(text=self._t("lbl_palette", val=int(round(self.palette_slider.get()))))
        self.chk_bw.configure(text=self._t("chk_bw"))
        self.chk_skip_bg.configure(text=self._t("chk_skip_bg"))
        self.chk_dither.configure(text=self._t("chk_dither"))
        self.gd_item_lbl.configure(text=self._t("lbl_gd_item"))
        self.obj_id_lbl.configure(text=self._t("lbl_object_id"))
        self.chk_include_audio.configure(text=self._t("chk_include_audio"))
        self.chk_export_mp3.configure(text=self._t("chk_export_mp3"))
        self.preview_btn.configure(text=self._t("btn_preview"))
        self.export_btn.configure(text=self._t("btn_export"))
        self.extract_mp3_btn.configure(text=self._t("btn_extract_mp3"))
        self.assoc_btn.configure(text=self._t("btn_assoc"))
        self.install_mod_btn.configure(text=self._t("btn_install_mod"))
        self.right_header_lbl.configure(text=self._t("right_header"))
        self.play_btn.configure(text=self._t("btn_pause" if self.is_playing else "btn_play"))

        if self.preview_frames is None:
            self.preview_canvas.configure(text=self._t("preview_placeholder"))

        # Update dropdown options preserving logical selections
        preset_labels = [self._t(k) for k, _ in PRESET_SPECS]
        self.preset_menu.configure(values=preset_labels)
        self.preset_var.set(self._t(self.selected_preset_key))

        mode_labels = [self._t(k) for k, _ in MODE_SPECS]
        self.mode_menu.configure(values=mode_labels)
        for k, m in MODE_SPECS:
            if m == self.selected_mode:
                self.mode_var.set(self._t(k))
                break

        fit_labels = [self._t(k) for k, _ in FIT_SPECS]
        self.fit_menu.configure(values=fit_labels)
        for k, f in FIT_SPECS:
            if f == self.selected_fit:
                self.fit_var.set(self._t(k))
                break

        obj_labels = [self._t(k) for k, _ in PIXEL_OBJ_SPECS] + [self._t("custom_obj_id")]
        self.obj_preset_menu.configure(values=obj_labels)
        self.obj_preset_var.set(self._t(self.selected_obj_key))

        # Refresh file info & estimator labels
        if self.video_info is not None:
            info = self.video_info
            aud_txt = self._t("with_audio" if info.has_audio else "without_audio")
            self.file_label.configure(
                text=f"{info.path.name} ({info.width}×{info.height}, {info.fps:.1f} fps, {info.duration:.2f}s, {aud_txt})",
                text_color="#E5E7EB",
            )
        elif self.loaded_gdvid_meta is not None:
            fname, w, h, dur, has_aud = self.loaded_gdvid_meta
            aud_txt = self._t("with_audio" if has_aud else "without_audio")
            self.file_label.configure(
                text=f"{self._t('viewer_tag')} {fname} ({w}×{h}, {self.preview_fps:.1f} fps, {dur:.2f}s, {aud_txt})",
                text_color="#34D399",
            )
        else:
            self.file_label.configure(text=self._t("no_file_loaded"), text_color="#9CA3AF")

        if not self._busy and self.preview_frames is None:
            self.status_label.configure(text=self._t("status_ready"))

        if self.last_report is not None:
            self._update_estimator_card(self.last_report)
        else:
            self.est_title.configure(text=self._t("est_title_default"), text_color="#D1D5DB")
            self.est_body.configure(text=self._t("est_body_default"))

        self._on_settings_changed()

    def _on_close(self) -> None:
        self._stop_playback()
        self.audio_player.close()
        self.destroy()

    def _current_mode(self) -> int:
        return self.selected_mode

    def _current_fit_mode(self) -> str:
        return self.selected_fit

    def _on_mode_selected(self, label: str) -> None:
        for k, m in MODE_SPECS:
            if self._t(k) == label:
                self.selected_mode = m
                break
        self._on_settings_changed()

    def _on_fit_selected(self, label: str) -> None:
        for k, f in FIT_SPECS:
            if self._t(k) == label:
                self.selected_fit = f
                break

    def _auto_aspect_height(self) -> None:
        if not self.video_info or self.video_info.height <= 0:
            messagebox.showinfo(self._t("info_no_video_title"), self._t("info_no_video_ratio"))
            return
        try:
            w = max(2, min(256, int(self.width_var.get())))
        except ValueError:
            w = 128
        h = max(2, min(256, int(round(w * (self.video_info.height / self.video_info.width)))))
        self.height_var.set(str(h))

    def _apply_preset(self, label: str) -> None:
        for key, spec in PRESET_SPECS:
            if self._t(key) == label:
                self.selected_preset_key = key
                mode, w, h, fps, delta, pal, bw = spec
                self.selected_mode = mode
                for mk, mv in MODE_SPECS:
                    if mv == mode:
                        self.mode_var.set(self._t(mk))
                        break
                self.width_var.set(str(w))
                self.height_var.set(str(h))
                self.fps_var.set(str(int(fps) if fps.is_integer() else fps))
                self.delta_slider.set(delta)
                self.delta_label.configure(text=self._t("lbl_delta", val=delta))
                self.palette_slider.set(pal)
                self.palette_label.configure(text=self._t("lbl_palette", val=pal))
                self.bw_var.set(bw)
                self._on_settings_changed()
                break

    def _on_delta_slide(self, value: float) -> None:
        self.delta_label.configure(text=self._t("lbl_delta", val=int(round(value))))

    def _on_palette_slide(self, value: float) -> None:
        self.palette_label.configure(text=self._t("lbl_palette", val=int(round(value))))

    def _on_obj_preset_changed(self, choice: str) -> None:
        for key, obj_id in PIXEL_OBJ_SPECS:
            if self._t(key) == choice:
                self.selected_obj_key = key
                self.obj_id_var.set(str(obj_id))
                return
        self.selected_obj_key = "custom_obj_id"

    def _on_settings_changed(self) -> None:
        mode = self._current_mode()
        self.delta_slider.configure(state="normal" if mode == MODE_VANILLA_RGB else "disabled")
        self.palette_slider.configure(state="normal" if (mode == MODE_VANILLA_RECTS and not self.bw_var.get()) else "disabled")

    def _parse_params(self) -> Tuple[int, int, int, float, float, float, int, int, int]:
        mode = self._current_mode()
        w = max(2, min(256, int(self.width_var.get())))
        h = max(2, min(256, int(self.height_var.get())))
        fps = max(1.0, min(60.0, float(self.fps_var.get())))
        start_s = max(0.0, float(self.start_var.get()))
        end_s = max(start_s + 0.1, float(self.end_var.get()))
        delta = int(round(self.delta_slider.get()))
        pal = int(round(self.palette_slider.get()))
        obj_id = max(1, int(self.obj_id_var.get()))
        return mode, w, h, fps, start_s, end_s, delta, pal, obj_id

    def _on_pick_video(self) -> None:
        path = filedialog.askopenfilename(
            title=self._t("dlg_select_video"),
            filetypes=[
                (self._t("dlg_videos"), "*.mp4 *.mkv *.webm *.mov *.avi *.gif"),
                (self._t("dlg_all_files"), "*.*"),
            ],
        )
        if not path:
            return
        try:
            info = probe_video(path)
        except Exception as exc:
            messagebox.showerror(self._t("err_read_video"), str(exc))
            return

        self.video_info = info
        self.loaded_gdvid_meta = None
        self.loaded_gdvid_audio = b""
        self.extract_mp3_btn.configure(state="disabled")
        aud_txt = self._t("with_audio" if info.has_audio else "without_audio")
        self.file_label.configure(
            text=f"{info.path.name} ({info.width}×{info.height}, {info.fps:.1f} fps, {info.duration:.2f}s, {aud_txt})",
            text_color="#E5E7EB",
        )
        self.name_var.set(info.path.stem[:32])
        self.start_var.set("0.0")
        default_end = info.duration if info.duration > 0 else 10.0
        if self._current_mode() != MODE_RUNTIME_RGB:
            default_end = min(default_end, 20.0)
        self.end_var.set(f"{default_end:.2f}")
        self.status_label.configure(text=self._t("status_video_loaded"))

    def _on_pick_gdvid(self) -> None:
        path = filedialog.askopenfilename(
            title=self._t("dlg_open_gdvid"),
            filetypes=[("GD Video (.gdvid)", "*.gdvid"), (self._t("dlg_all_files"), "*.*")],
        )
        if not path:
            return
        self.open_gdvid_file(Path(path))

    def open_gdvid_file(self, gdvid_path: Path) -> None:
        if self._busy:
            return
        self._stop_playback()
        self._set_busy(True, self._t("status_loading_gdvid", name=gdvid_path.name))
        self.progress.set(0.3)
        cur_lang = self.lang

        def worker() -> None:
            try:
                data = read_gdvid(gdvid_path)
                if data.mode == MODE_VANILLA_RECTS:
                    assert data.palette is not None and data.frames_rects is not None
                    disp = np.stack(
                        [reconstruct_rects_frame(r, data.palette, data.width, data.height) for r in data.frames_rects],
                        axis=0,
                    )
                else:
                    assert data.frames_rgb is not None
                    disp = data.frames_rgb

                report = estimate_level_stats(
                    mode=data.mode,
                    width=data.width,
                    height=data.height,
                    frame_count=data.frame_count,
                    frames_rgb=data.frames_rgb,
                    delta_threshold=data.delta_threshold,
                    palette_size=len(data.palette) if data.palette else 8,
                    frames_rects=data.frames_rects,
                    audio_bytes_len=len(data.audio_mp3),
                    lang=cur_lang,
                )
                self.after(0, lambda: self._on_gdvid_loaded(gdvid_path, data, disp, report))
            except Exception as exc:
                self.after(0, lambda e=exc: self._on_worker_error(self._t("err_open_gdvid", err=e)))

        threading.Thread(target=worker, daemon=True).start()

    def _on_gdvid_loaded(self, gdvid_path: Path, data, disp: np.ndarray, report: EstimateReport) -> None:
        self.video_info = None
        self.loaded_gdvid_audio = data.audio_mp3
        self.selected_mode = data.mode
        for mk, mv in MODE_SPECS:
            if mv == data.mode:
                self.mode_var.set(self._t(mk))
                break
        self.name_var.set(data.name)
        self.width_var.set(str(data.width))
        self.height_var.set(str(data.height))
        self.fps_var.set(f"{data.fps:.2f}".rstrip("0").rstrip("."))
        self.obj_id_var.set(str(data.pixel_object_id))
        self._on_settings_changed()

        dur = data.frame_count / max(1.0, data.fps)
        self.loaded_gdvid_meta = (gdvid_path.name, data.width, data.height, dur, bool(data.audio_mp3))
        aud_txt = self._t("with_audio" if data.audio_mp3 else "without_audio")
        self.file_label.configure(
            text=f"{self._t('viewer_tag')} {gdvid_path.name} ({data.width}×{data.height}, {data.fps:.1f} fps, {dur:.2f}s, {aud_txt})",
            text_color="#34D399",
        )
        self._on_preview_ready(disp, data.palette, data.frames_rects, data.fps, report, data.audio_mp3)
        self.status_label.configure(text=self._t("status_gdvid_loaded", name=gdvid_path.name))

    def _on_extract_mp3(self) -> None:
        if not self.loaded_gdvid_audio:
            messagebox.showinfo(self._t("info_no_audio_title"), self._t("info_no_audio_body"))
            return
        default_mp3 = (self.name_var.get().strip() or "audio") + ".mp3"
        out = filedialog.asksaveasfilename(
            title=self._t("dlg_save_mp3"),
            defaultextension=".mp3",
            initialfile=default_mp3,
            filetypes=[("MP3 Audio", "*.mp3")],
        )
        if not out:
            return
        Path(out).write_bytes(self.loaded_gdvid_audio)
        messagebox.showinfo(self._t("info_mp3_saved_title"), self._t("info_mp3_saved_body", path=out))

    def _on_associate_gdvid(self) -> None:
        try:
            cmd = register_gdvid_association()
            messagebox.showinfo(self._t("info_assoc_title"), self._t("info_assoc_body", cmd=cmd))
        except Exception as exc:
            messagebox.showerror(self._t("err_assoc_title"), str(exc))

    def _on_install_geode_mod(self) -> None:
        if self._busy:
            return
        gd_dir = find_gd_dir()
        if gd_dir is None:
            chosen = filedialog.askdirectory(title=self._t("dlg_select_gd_dir"))
            if not chosen:
                return
            gd_dir = Path(chosen)

        self._set_busy(True, self._t("status_installing_mod"))
        self.progress.set(0.35)

        def worker() -> None:
            try:
                tag, dest = install_latest_geode_mod(gd_dir)

                def done() -> None:
                    self._set_busy(False, self._t("status_ready"))
                    self.progress.set(1.0)
                    messagebox.showinfo(
                        self._t("info_mod_installed_title"),
                        self._t("info_mod_installed_body", tag=tag, path=str(dest)),
                    )

                self.after(0, done)
            except Exception as exc:
                self.after(
                    0,
                    lambda e=exc: (
                        self._set_busy(False, self._t("status_error", msg=e)),
                        self.progress.set(0),
                        messagebox.showerror(self._t("err_install_mod_title"), str(e)),
                    ),
                )

        threading.Thread(target=worker, daemon=True).start()

    def _set_busy(self, busy: bool, message: str = "") -> None:
        self._busy = busy
        state = "disabled" if busy else "normal"
        self.file_btn.configure(state=state)
        self.open_gdvid_btn.configure(state=state)
        self.preview_btn.configure(state=state)
        self.export_btn.configure(state=state)
        self.install_mod_btn.configure(state=state)
        if message:
            self.status_label.configure(text=message)

    def _process_video_data(
        self,
        *,
        mode: int,
        w: int,
        h: int,
        fps: float,
        start_s: float,
        end_s: float,
        delta: int,
        pal_size: int,
        fit_mode: str,
        lang: str,
    ):
        assert self.video_info is not None
        frames_rgb = extract_frames(
            self.video_info.path, w, h, fps, start_s, end_s, fit_mode=fit_mode
        )
        warning = validate_mode_limits(mode, w, h, int(frames_rgb.shape[0]), lang=lang)
        if warning:
            raise ValueError(warning)

        palette: Optional[List[Tuple[int, int, int]]] = None
        frames_rects: Optional[List[List[Tuple[int, int, int, int, int]]]] = None
        display_frames = frames_rgb

        if mode == MODE_VANILLA_RECTS:
            palette, frames_rects, _bg = build_greedy_frames(
                frames_rgb,
                palette_size=pal_size,
                bw_mode=self.bw_var.get(),
                dither=self.dither_var.get(),
                skip_bg=self.skip_bg_var.get(),
            )
            display_frames = np.stack(
                [reconstruct_rects_frame(r, palette, w, h) for r in frames_rects],
                axis=0,
            )

        audio_bytes = b""
        if self.include_audio_var.get() and self.video_info.has_audio:
            audio_bytes = extract_audio_mp3(self.video_info.path, start_s, end_s)

        report = estimate_level_stats(
            mode=mode,
            width=w,
            height=h,
            frame_count=int(frames_rgb.shape[0]),
            frames_rgb=frames_rgb,
            delta_threshold=delta,
            palette_size=len(palette) if palette else pal_size,
            frames_rects=frames_rects,
            audio_bytes_len=len(audio_bytes),
            lang=lang,
        )
        return frames_rgb, display_frames, palette, frames_rects, audio_bytes, report

    def _on_generate_preview(self) -> None:
        if self._busy:
            return
        if not self.video_info:
            messagebox.showinfo(self._t("info_missing_video_title"), self._t("info_missing_video_prev"))
            return
        try:
            params = self._parse_params()
        except ValueError:
            messagebox.showerror(self._t("err_invalid_params_title"), self._t("err_invalid_params_prev"))
            return

        mode, w, h, fps, start_s, end_s, delta, pal_size, _obj_id = params
        fit_mode = self._current_fit_mode()
        cur_lang = self.lang
        self._stop_playback()
        self._set_busy(True, self._t("status_extracting"))
        self.progress.set(0.25)

        def worker() -> None:
            try:
                _raw, disp, pal, rects, aud, report = self._process_video_data(
                    mode=mode, w=w, h=h, fps=fps, start_s=start_s, end_s=end_s,
                    delta=delta, pal_size=pal_size, fit_mode=fit_mode, lang=cur_lang
                )
                self.after(0, lambda: self._on_preview_ready(disp, pal, rects, fps, report, aud))
            except Exception as exc:
                self.after(0, lambda e=exc: self._on_worker_error(str(e)))

        threading.Thread(target=worker, daemon=True).start()

    def _on_preview_ready(
        self,
        disp: np.ndarray,
        pal: Optional[List[Tuple[int, int, int]]],
        rects: Optional[List[List[Tuple[int, int, int, int, int]]]],
        fps: float,
        report: EstimateReport,
        audio_bytes: bytes = b"",
    ) -> None:
        self._set_busy(False, self._t("status_preview_ready", count=disp.shape[0]))
        self.progress.set(1.0)
        self.preview_frames = disp
        self.preview_palette = pal
        self.preview_rects = rects
        self.preview_fps = fps
        self.preview_idx = 0
        self.loaded_gdvid_audio = audio_bytes
        self.audio_player.load_mp3_bytes(audio_bytes)
        self.extract_mp3_btn.configure(state="normal" if audio_bytes else "disabled")

        max_idx = max(1, int(disp.shape[0]) - 1)
        self.scrub_slider.configure(to=max_idx, number_of_steps=max_idx)
        self.scrub_slider.set(0)
        self._render_preview_frame(0)
        self._update_estimator_card(report)

    def _on_worker_error(self, msg: str) -> None:
        self._set_busy(False, self._t("status_error", msg=msg))
        self.progress.set(0)
        messagebox.showerror(self._t("err_title"), msg)

    def _update_estimator_card(self, report: EstimateReport) -> None:
        self.last_report = report
        color_map = {"green": "#22C55E", "yellow": "#F59E0B", "red": "#EF4444"}
        accent = color_map.get(report.severity, "#D1D5DB")
        self.est_title.configure(
            text=self._t("est_title_fmt", label=report.status_label), text_color=accent
        )
        self.est_body.configure(
            text=self._t(
                "est_body_fmt",
                screen=report.screen_objects,
                triggers=report.trigger_objects,
                total=report.total_objects,
                channels=report.color_channels_used,
                groups=report.group_ids_used,
                kb=report.estimated_gdvid_kb,
            )
        )

    def _render_preview_frame(self, idx: int) -> None:
        if self.preview_frames is None or self.preview_frames.shape[0] == 0:
            return
        total = int(self.preview_frames.shape[0])
        idx = max(0, min(total - 1, idx))
        self.preview_idx = idx
        arr = self.preview_frames[idx]
        img = Image.fromarray(arr, mode="RGB")

        cw = max(320, self.preview_canvas.winfo_width() - 16)
        ch = max(200, self.preview_canvas.winfo_height() - 16)
        ih, iw = arr.shape[:2]
        scale = min(cw / iw, ch / ih)
        tw = max(1, int(iw * scale))
        th = max(1, int(ih * scale))
        resized = img.resize((tw, th), Image.Resampling.NEAREST)
        photo = ImageTk.PhotoImage(resized)
        self._photo_ref = photo
        self.preview_canvas.configure(image=photo, text="")
        self.frame_info_label.configure(text=f"{idx + 1} / {total}")

    def _on_scrub(self, val: float) -> None:
        if self.preview_frames is None:
            return
        if self.is_playing:
            self._stop_playback()
        self._render_preview_frame(int(round(val)))

    def _toggle_play(self) -> None:
        if self.preview_frames is None or self.preview_frames.shape[0] <= 1:
            return
        if self.is_playing:
            self._stop_playback()
        else:
            self.is_playing = True
            self.play_btn.configure(text=self._t("btn_pause"))
            self._play_start_frame = self.preview_idx
            self._play_start_wall = time.perf_counter()
            start_ms = int((self.preview_idx / max(1.0, self.preview_fps)) * 1000.0)
            self.audio_player.play(start_ms)
            self._play_tick()

    def _stop_playback(self) -> None:
        self.is_playing = False
        self.play_btn.configure(text=self._t("btn_play"))
        self.audio_player.pause()
        if self._play_after_id is not None:
            self.after_cancel(self._play_after_id)
            self._play_after_id = None

    def _play_tick(self) -> None:
        if not self.is_playing or self.preview_frames is None:
            return
        total = int(self.preview_frames.shape[0])
        elapsed = time.perf_counter() - self._play_start_wall
        target_idx = self._play_start_frame + int(elapsed * self.preview_fps)
        if target_idx >= total:
            self._play_start_frame = 0
            self._play_start_wall = time.perf_counter()
            target_idx = 0
            self.audio_player.play(0)
        self.scrub_slider.set(target_idx)
        self._render_preview_frame(target_idx)
        delay_ms = max(12, int(1000.0 / max(1.0, self.preview_fps) * 0.5))
        self._play_after_id = self.after(delay_ms, self._play_tick)

    def _on_export(self) -> None:
        if self._busy:
            return
        if not self.video_info:
            messagebox.showinfo(self._t("info_missing_video_title"), self._t("info_missing_video_exp"))
            return
        try:
            params = self._parse_params()
        except ValueError:
            messagebox.showerror(self._t("err_invalid_params_title"), self._t("err_invalid_params_exp"))
            return

        default_name = (self.name_var.get().strip() or "video") + ".gdvid"
        out_path = filedialog.asksaveasfilename(
            title=self._t("dlg_save_gdvid"),
            defaultextension=".gdvid",
            initialfile=default_name,
            filetypes=[("GD Video (.gdvid)", "*.gdvid")],
        )
        if not out_path:
            return

        mode, w, h, fps, start_s, end_s, delta, pal_size, obj_id = params
        fit_mode = self._current_fit_mode()
        cur_lang = self.lang
        level_name = self.name_var.get().strip() or Path(out_path).stem
        save_mp3_sidecar = self.export_mp3_var.get()

        self._stop_playback()
        self._set_busy(True, self._t("status_exporting"))
        self.progress.set(0.2)

        def worker() -> None:
            try:
                raw_frames, disp, pal, rects, audio_bytes, report = self._process_video_data(
                    mode=mode, w=w, h=h, fps=fps, start_s=start_s, end_s=end_s,
                    delta=delta, pal_size=pal_size, fit_mode=fit_mode, lang=cur_lang
                )
                self.after(0, lambda: self.progress.set(0.75))
                bytes_written = write_gdvid(
                    out_path,
                    mode=mode,
                    width=w,
                    height=h,
                    fps=fps,
                    pixel_object_id=obj_id,
                    delta_threshold=delta,
                    name=level_name,
                    audio_mp3=audio_bytes,
                    palette=pal,
                    frames_rgb=raw_frames if mode != MODE_VANILLA_RECTS else None,
                    frames_rects=rects if mode == MODE_VANILLA_RECTS else None,
                    use_rle=True,
                )
                mp3_note = ""
                if save_mp3_sidecar and audio_bytes:
                    mp3_path = Path(out_path).with_suffix(".mp3")
                    mp3_path.write_bytes(audio_bytes)
                    mp3_note = self._t("info_export_mp3_note", name=mp3_path.name)

                def done() -> None:
                    self._on_preview_ready(disp, pal, rects, fps, report, audio_bytes)
                    kb = bytes_written / 1024.0
                    self.status_label.configure(
                        text=self._t("status_exported", name=Path(out_path).name, kb=kb)
                    )
                    messagebox.showinfo(
                        self._t("info_export_title"),
                        self._t(
                            "info_export_body",
                            path=out_path,
                            kb=kb,
                            total=report.total_objects,
                            mp3_note=mp3_note,
                        ),
                    )

                self.after(0, done)
            except Exception as exc:
                self.after(0, lambda e=exc: self._on_worker_error(str(e)))

        threading.Thread(target=worker, daemon=True).start()
