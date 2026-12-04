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
from core.processor import (
    PIXEL_OBJECT_PRESETS,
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


MODE_LABELS: Dict[str, int] = {
    "Tiempo Real (Mod — Alta calidad y duración)": MODE_RUNTIME_RGB,
    "Vanilla RGB (Color Triggers 899 — 100% compartible)": MODE_VANILLA_RGB,
    "Vanilla Rectángulos (Toggle Triggers 1049 — Estilo Bad Apple/Anime)": MODE_VANILLA_RECTS,
}

FIT_MODE_LABELS: Dict[str, str] = {
    "Contener (Bordes negros)": "contain",
    "Llenar (Sin bordes / Recortar)": "cover",
    "Estirar": "stretch",
}

PRESETS = {
    "Tiempo Real 64×36 @ 24fps": (MODE_RUNTIME_RGB, 64, 36, 24.0, 12, 8, False),
    "Tiempo Real HD 96×54 @ 24fps": (MODE_RUNTIME_RGB, 96, 54, 24.0, 12, 8, False),
    "Tiempo Real Full 128×72 @ 24fps": (MODE_RUNTIME_RGB, 128, 72, 24.0, 12, 8, False),
    "Tiempo Real Ultra 160×90 @ 24fps": (MODE_RUNTIME_RGB, 160, 90, 24.0, 12, 8, False),
    "Tiempo Real Fluido 128×72 @ 30fps": (MODE_RUNTIME_RGB, 128, 72, 30.0, 12, 8, False),
    "Vanilla RGB 32×18 @ 12fps": (MODE_VANILLA_RGB, 32, 18, 12.0, 14, 8, False),
    "Vanilla RGB 38×21 @ 10fps": (MODE_VANILLA_RGB, 38, 21, 10.0, 16, 8, False),
    "Vanilla Bad Apple 64×36 @ 15fps (B/N)": (MODE_VANILLA_RECTS, 64, 36, 15.0, 12, 2, True),
    "Vanilla Anime 56×32 @ 12fps (12 colores)": (MODE_VANILLA_RECTS, 56, 32, 12.0, 12, 12, False),
}


class VideoConverterApp(ctk.CTk):
    def __init__(self, initial_gdvid: Optional[Path] = None) -> None:
        super().__init__()
        ctk.set_appearance_mode("dark")
        ctk.set_default_color_theme("blue")

        self.title("Video2GD (.gdvid) — Conversor y Visor para Geode")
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
        self.preview_frames: Optional[np.ndarray] = None  # processed RGB (N, H, W, 3)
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

        self._build_ui()
        self.protocol("WM_DELETE_WINDOW", self._on_close)

        if initial_gdvid is not None:
            self.after(150, lambda p=initial_gdvid: self.open_gdvid_file(p))

    def _build_ui(self) -> None:
        self.grid_columnconfigure(0, weight=0, minsize=465)
        self.grid_columnconfigure(1, weight=1)
        self.grid_rowconfigure(0, weight=1)

        # --- Left scrollable settings column ---
        left = ctk.CTkScrollableFrame(self, width=455, corner_radius=10)
        left.grid(row=0, column=0, padx=(14, 7), pady=14, sticky="nsew")
        left.grid_columnconfigure(1, weight=1)

        row = 0
        ctk.CTkLabel(
            left, text="Conversor y Visor .gdvid", font=ctk.CTkFont(size=18, weight="bold")
        ).grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 10), sticky="w")
        row += 1

        # Top file action buttons: Pick Video | Open .gdvid
        top_btns = ctk.CTkFrame(left, fg_color="transparent")
        top_btns.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        top_btns.grid_columnconfigure((0, 1), weight=1)
        self.file_btn = ctk.CTkButton(
            top_btns, text="Elegir Video (.mp4/.gif)", command=self._on_pick_video
        )
        self.file_btn.grid(row=0, column=0, padx=(0, 4), sticky="ew")
        self.open_gdvid_btn = ctk.CTkButton(
            top_btns,
            text="Abrir .gdvid (Visor)",
            fg_color="#0F766E",
            hover_color="#0D9488",
            command=self._on_pick_gdvid,
        )
        self.open_gdvid_btn.grid(row=0, column=1, padx=(4, 0), sticky="ew")
        row += 1

        self.file_label = ctk.CTkLabel(
            left, text="Ningún video o .gdvid cargado", text_color="#9CA3AF", wraplength=410, justify="left"
        )
        self.file_label.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="w")
        row += 1

        # Level / Video Name
        ctk.CTkLabel(left, text="Nombre del nivel:").grid(row=row, column=0, padx=10, pady=4, sticky="w")
        self.name_var = ctk.StringVar(value="Mi Video2GD")
        ctk.CTkEntry(left, textvariable=self.name_var).grid(row=row, column=1, padx=10, pady=4, sticky="ew")
        row += 1

        # Trim Start / End
        trim_frame = ctk.CTkFrame(left, fg_color="transparent")
        trim_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=4, sticky="ew")
        trim_frame.grid_columnconfigure((1, 3), weight=1)
        ctk.CTkLabel(trim_frame, text="Inicio (s):").grid(row=0, column=0, padx=(0, 4), sticky="w")
        self.start_var = ctk.StringVar(value="0.0")
        ctk.CTkEntry(trim_frame, textvariable=self.start_var, width=75).grid(row=0, column=1, padx=(0, 10), sticky="ew")
        ctk.CTkLabel(trim_frame, text="Fin (s):").grid(row=0, column=2, padx=(0, 4), sticky="w")
        self.end_var = ctk.StringVar(value="10.0")
        ctk.CTkEntry(trim_frame, textvariable=self.end_var, width=75).grid(row=0, column=3, sticky="ew")
        row += 1

        # Preset selector
        ctk.CTkLabel(left, text="Preset rápido:").grid(row=row, column=0, padx=10, pady=4, sticky="w")
        self.preset_var = ctk.StringVar(value="Tiempo Real Full 128×72 @ 24fps")
        self.preset_menu = ctk.CTkOptionMenu(
            left, values=list(PRESETS.keys()), variable=self.preset_var, command=self._apply_preset
        )
        self.preset_menu.grid(row=row, column=1, padx=10, pady=4, sticky="ew")
        row += 1

        # Mode selector
        ctk.CTkLabel(left, text="Modo de exportación:").grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 2), sticky="w")
        row += 1
        self.mode_var = ctk.StringVar(value=list(MODE_LABELS.keys())[0])
        self.mode_menu = ctk.CTkOptionMenu(
            left, values=list(MODE_LABELS.keys()), variable=self.mode_var, command=lambda _: self._on_settings_changed()
        )
        self.mode_menu.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="ew")
        row += 1

        # Resolution & FPS
        dim_frame = ctk.CTkFrame(left, fg_color="transparent")
        dim_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=4, sticky="ew")
        dim_frame.grid_columnconfigure((1, 3, 5), weight=1)
        ctk.CTkLabel(dim_frame, text="Ancho:").grid(row=0, column=0, padx=(0, 4))
        self.width_var = ctk.StringVar(value="128")
        ctk.CTkEntry(dim_frame, textvariable=self.width_var, width=52).grid(row=0, column=1, padx=(0, 6), sticky="ew")
        ctk.CTkLabel(dim_frame, text="Alto:").grid(row=0, column=2, padx=(0, 4))
        self.height_var = ctk.StringVar(value="72")
        ctk.CTkEntry(dim_frame, textvariable=self.height_var, width=52).grid(row=0, column=3, padx=(0, 6), sticky="ew")
        ctk.CTkLabel(dim_frame, text="FPS:").grid(row=0, column=4, padx=(0, 4))
        self.fps_var = ctk.StringVar(value="24")
        ctk.CTkEntry(dim_frame, textvariable=self.fps_var, width=48).grid(row=0, column=5, sticky="ew")
        row += 1

        # Fit mode & Auto aspect ratio
        fit_frame = ctk.CTkFrame(left, fg_color="transparent")
        fit_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=4, sticky="ew")
        fit_frame.grid_columnconfigure(1, weight=1)
        ctk.CTkLabel(fit_frame, text="Ajuste:").grid(row=0, column=0, padx=(0, 6))
        self.fit_var = ctk.StringVar(value=list(FIT_MODE_LABELS.keys())[0])
        ctk.CTkOptionMenu(fit_frame, values=list(FIT_MODE_LABELS.keys()), variable=self.fit_var).grid(
            row=0, column=1, padx=(0, 6), sticky="ew"
        )
        ctk.CTkButton(fit_frame, text="Auto Ratio", width=88, command=self._auto_aspect_height).grid(row=0, column=2)
        row += 1

        # Mode 1 Delta threshold
        self.delta_label = ctk.CTkLabel(left, text="Umbral Delta RGB (Modo Vanilla RGB): 12")
        self.delta_label.grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 0), sticky="w")
        row += 1
        self.delta_slider = ctk.CTkSlider(
            left, from_=0, to=48, number_of_steps=48, command=self._on_delta_slide
        )
        self.delta_slider.set(12)
        self.delta_slider.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        row += 1

        # Mode 2 Palette & B/W & Skip BG
        self.palette_label = ctk.CTkLabel(left, text="Colores de paleta (Modo Rectángulos): 8")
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
        ctk.CTkCheckBox(flags_frame, text="Blanco/Negro (2 col.)", variable=self.bw_var, command=self._on_settings_changed).pack(side="left", padx=(0, 10))
        ctk.CTkCheckBox(flags_frame, text="Optimizar fondo", variable=self.skip_bg_var).pack(side="left", padx=(0, 10))
        ctk.CTkCheckBox(flags_frame, text="Dither", variable=self.dither_var).pack(side="left")
        row += 1

        # GD Pixel Object ID selector
        ctk.CTkLabel(left, text="Item de GD para píxeles:").grid(row=row, column=0, columnspan=2, padx=10, pady=(8, 2), sticky="w")
        row += 1
        preset_names = list(PIXEL_OBJECT_PRESETS.keys()) + ["ID Personalizado..."]
        self.obj_preset_var = ctk.StringVar(value=preset_names[0])
        ctk.CTkOptionMenu(
            left, values=preset_names, variable=self.obj_preset_var, command=self._on_obj_preset_changed
        ).grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 4), sticky="ew")
        row += 1

        obj_id_frame = ctk.CTkFrame(left, fg_color="transparent")
        obj_id_frame.grid(row=row, column=0, columnspan=2, padx=10, pady=2, sticky="ew")
        ctk.CTkLabel(obj_id_frame, text="Object ID:").pack(side="left", padx=(0, 8))
        self.obj_id_var = ctk.StringVar(value="211")
        ctk.CTkEntry(obj_id_frame, textvariable=self.obj_id_var, width=85).pack(side="left")
        row += 1

        # Audio options
        self.include_audio_var = ctk.BooleanVar(value=True)
        self.export_mp3_var = ctk.BooleanVar(value=False)
        ctk.CTkCheckBox(left, text="Incluir audio (.mp3 dentro del .gdvid)", variable=self.include_audio_var).grid(
            row=row, column=0, columnspan=2, padx=10, pady=(8, 2), sticky="w"
        )
        row += 1
        ctk.CTkCheckBox(left, text="Exportar también archivo .mp3 separado (para NONG)", variable=self.export_mp3_var).grid(
            row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="w"
        )
        row += 1

        # Action buttons
        self.preview_btn = ctk.CTkButton(
            left, text="Generar Vista Previa y Calcular Objetos", fg_color="#374151", hover_color="#4B5563",
            command=self._on_generate_preview
        )
        self.preview_btn.grid(row=row, column=0, columnspan=2, padx=10, pady=(4, 6), sticky="ew")
        row += 1

        self.export_btn = ctk.CTkButton(
            left, text="Exportar Archivo .gdvid", height=40, font=ctk.CTkFont(size=14, weight="bold"),
            command=self._on_export
        )
        self.export_btn.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        row += 1

        # Utilities: Extract MP3 from opened .gdvid | Associate .gdvid in Windows
        util_btns = ctk.CTkFrame(left, fg_color="transparent")
        util_btns.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 6), sticky="ew")
        util_btns.grid_columnconfigure((0, 1), weight=1)
        self.extract_mp3_btn = ctk.CTkButton(
            util_btns, text="Extraer .mp3", fg_color="#4B5563", hover_color="#6B7280",
            command=self._on_extract_mp3, state="disabled"
        )
        self.extract_mp3_btn.grid(row=0, column=0, padx=(0, 4), sticky="ew")
        self.assoc_btn = ctk.CTkButton(
            util_btns, text="Asociar .gdvid a App", fg_color="#1D4ED8", hover_color="#2563EB",
            command=self._on_associate_gdvid
        )
        self.assoc_btn.grid(row=0, column=1, padx=(4, 0), sticky="ew")
        row += 1

        self.progress = ctk.CTkProgressBar(left)
        self.progress.set(0)
        self.progress.grid(row=row, column=0, columnspan=2, padx=10, pady=(2, 4), sticky="ew")
        row += 1

        self.status_label = ctk.CTkLabel(left, text="Listo.", text_color="#9CA3AF", wraplength=410, justify="left")
        self.status_label.grid(row=row, column=0, columnspan=2, padx=10, pady=(0, 8), sticky="w")

        # --- Right preview & estimator column ---
        right = ctk.CTkFrame(self, corner_radius=10)
        right.grid(row=0, column=1, padx=(7, 14), pady=14, sticky="nsew")
        right.grid_rowconfigure(1, weight=1)
        right.grid_columnconfigure(0, weight=1)

        ctk.CTkLabel(
            right, text="Vista Previa Pixelada (Cómo se verá en GD)", font=ctk.CTkFont(size=17, weight="bold")
        ).grid(row=0, column=0, padx=14, pady=(12, 6), sticky="w")

        self.preview_canvas = ctk.CTkLabel(
            right, text="Carga un video o abre un .gdvid para previsualizar", fg_color="#111827", corner_radius=8
        )
        self.preview_canvas.grid(row=1, column=0, padx=14, pady=6, sticky="nsew")

        # Scrubber & playback controls
        ctrl = ctk.CTkFrame(right, fg_color="transparent")
        ctrl.grid(row=2, column=0, padx=14, pady=(4, 8), sticky="ew")
        ctrl.grid_columnconfigure(1, weight=1)
        self.play_btn = ctk.CTkButton(ctrl, text="▶ Reproducir", width=115, command=self._toggle_play)
        self.play_btn.grid(row=0, column=0, padx=(0, 10))
        self.scrub_slider = ctk.CTkSlider(ctrl, from_=0, to=1, command=self._on_scrub)
        self.scrub_slider.set(0)
        self.scrub_slider.grid(row=0, column=1, sticky="ew")
        self.frame_info_label = ctk.CTkLabel(ctrl, text="0 / 0", width=95)
        self.frame_info_label.grid(row=0, column=2, padx=(10, 0))

        # Estimator card
        self.est_card = ctk.CTkFrame(right, corner_radius=8, fg_color="#1F2937")
        self.est_card.grid(row=3, column=0, padx=14, pady=(4, 14), sticky="ew")
        self.est_title = ctk.CTkLabel(
            self.est_card, text="Estimador de Nivel de Geometry Dash", font=ctk.CTkFont(size=14, weight="bold")
        )
        self.est_title.pack(anchor="w", padx=12, pady=(8, 2))
        self.est_body = ctk.CTkLabel(
            self.est_card,
            text="Genera la vista previa o abre un .gdvid para ver el peso y estadísticas del nivel.",
            justify="left",
            text_color="#D1D5DB",
        )
        self.est_body.pack(anchor="w", padx=12, pady=(0, 8))

        self._on_settings_changed()

    def _on_close(self) -> None:
        self._stop_playback()
        self.audio_player.close()
        self.destroy()

    def _current_mode(self) -> int:
        return MODE_LABELS[self.mode_var.get()]

    def _current_fit_mode(self) -> str:
        return FIT_MODE_LABELS[self.fit_var.get()]

    def _auto_aspect_height(self) -> None:
        if not self.video_info or self.video_info.height <= 0:
            messagebox.showinfo("Sin video", "Carga un video primero para ajustar su proporción.")
            return
        try:
            w = max(2, min(256, int(self.width_var.get())))
        except ValueError:
            w = 128
        h = max(2, min(256, int(round(w * (self.video_info.height / self.video_info.width)))))
        self.height_var.set(str(h))

    def _apply_preset(self, name: str) -> None:
        mode, w, h, fps, delta, pal, bw = PRESETS[name]
        for label, m in MODE_LABELS.items():
            if m == mode:
                self.mode_var.set(label)
                break
        self.width_var.set(str(w))
        self.height_var.set(str(h))
        self.fps_var.set(str(int(fps) if fps.is_integer() else fps))
        self.delta_slider.set(delta)
        self.delta_label.configure(text=f"Umbral Delta RGB (Modo Vanilla RGB): {delta}")
        self.palette_slider.set(pal)
        self.palette_label.configure(text=f"Colores de paleta (Modo Rectángulos): {pal}")
        self.bw_var.set(bw)
        self._on_settings_changed()

    def _on_delta_slide(self, value: float) -> None:
        self.delta_label.configure(text=f"Umbral Delta RGB (Modo Vanilla RGB): {int(round(value))}")

    def _on_palette_slide(self, value: float) -> None:
        self.palette_label.configure(text=f"Colores de paleta (Modo Rectángulos): {int(round(value))}")

    def _on_obj_preset_changed(self, choice: str) -> None:
        if choice in PIXEL_OBJECT_PRESETS:
            self.obj_id_var.set(str(PIXEL_OBJECT_PRESETS[choice]))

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
            title="Seleccionar Video",
            filetypes=[
                ("Videos", "*.mp4 *.mkv *.webm *.mov *.avi *.gif"),
                ("Todos los archivos", "*.*"),
            ],
        )
        if not path:
            return
        try:
            info = probe_video(path)
        except Exception as exc:
            messagebox.showerror("Error al leer video", str(exc))
            return

        self.video_info = info
        self.loaded_gdvid_audio = b""
        self.extract_mp3_btn.configure(state="disabled")
        self.file_label.configure(
            text=f"{info.path.name} ({info.width}×{info.height}, {info.fps:.1f} fps, {info.duration:.2f}s, "
                 f"{'con audio' if info.has_audio else 'sin audio'})",
            text_color="#E5E7EB",
        )
        self.name_var.set(info.path.stem[:32])
        self.start_var.set("0.0")
        default_end = info.duration if info.duration > 0 else 10.0
        if self._current_mode() != MODE_RUNTIME_RGB:
            default_end = min(default_end, 20.0)
        self.end_var.set(f"{default_end:.2f}")
        self.status_label.configure(text="Video cargado. Genera la vista previa o exporta directamente.")

    def _on_pick_gdvid(self) -> None:
        path = filedialog.askopenfilename(
            title="Abrir Archivo .gdvid",
            filetypes=[("GD Video (.gdvid)", "*.gdvid"), ("Todos los archivos", "*.*")],
        )
        if not path:
            return
        self.open_gdvid_file(Path(path))

    def open_gdvid_file(self, gdvid_path: Path) -> None:
        if self._busy:
            return
        self._stop_playback()
        self._set_busy(True, f"Cargando {gdvid_path.name}...")
        self.progress.set(0.3)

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
                )
                self.after(0, lambda: self._on_gdvid_loaded(gdvid_path, data, disp, report))
            except Exception as exc:
                self.after(0, lambda: self._on_worker_error(f"No se pudo abrir .gdvid: {exc}"))

        threading.Thread(target=worker, daemon=True).start()

    def _on_gdvid_loaded(self, gdvid_path: Path, data, disp: np.ndarray, report: EstimateReport) -> None:
        self.video_info = None
        self.loaded_gdvid_audio = data.audio_mp3
        self.audio_player.load_mp3_bytes(data.audio_mp3)
        self.extract_mp3_btn.configure(state="normal" if data.audio_mp3 else "disabled")

        for label, m in MODE_LABELS.items():
            if m == data.mode:
                self.mode_var.set(label)
                break
        self.name_var.set(data.name)
        self.width_var.set(str(data.width))
        self.height_var.set(str(data.height))
        self.fps_var.set(f"{data.fps:.2f}".rstrip("0").rstrip("."))
        self.obj_id_var.set(str(data.pixel_object_id))
        self._on_settings_changed()

        dur = data.frame_count / max(1.0, data.fps)
        self.file_label.configure(
            text=f"[VISOR .gdvid] {gdvid_path.name} ({data.width}×{data.height}, {data.fps:.1f} fps, {dur:.2f}s, "
                 f"{'con audio' if data.audio_mp3 else 'sin audio'})",
            text_color="#34D399",
        )
        self._on_preview_ready(disp, data.palette, data.frames_rects, data.fps, report, data.audio_mp3)
        self.status_label.configure(text=f"Archivo .gdvid cargado: {gdvid_path.name}")

    def _on_extract_mp3(self) -> None:
        if not self.loaded_gdvid_audio:
            messagebox.showinfo("Sin audio", "Este .gdvid no contiene audio MP3 embebido.")
            return
        default_mp3 = (self.name_var.get().strip() or "audio") + ".mp3"
        out = filedialog.asksaveasfilename(
            title="Guardar audio MP3",
            defaultextension=".mp3",
            initialfile=default_mp3,
            filetypes=[("MP3 Audio", "*.mp3")],
        )
        if not out:
            return
        Path(out).write_bytes(self.loaded_gdvid_audio)
        messagebox.showinfo("Audio extraído", f"Se guardó el audio en:\n{out}")

    def _on_associate_gdvid(self) -> None:
        try:
            cmd = register_gdvid_association()
            messagebox.showinfo(
                "Asociación registrada",
                f"Los archivos .gdvid ahora se abrirán con esta app al hacer doble clic.\n\nComando:\n{cmd}",
            )
        except Exception as exc:
            messagebox.showerror("Error al asociar .gdvid", str(exc))

    def _set_busy(self, busy: bool, message: str = "") -> None:
        self._busy = busy
        state = "disabled" if busy else "normal"
        self.file_btn.configure(state=state)
        self.open_gdvid_btn.configure(state=state)
        self.preview_btn.configure(state=state)
        self.export_btn.configure(state=state)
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
    ):
        assert self.video_info is not None
        frames_rgb = extract_frames(
            self.video_info.path, w, h, fps, start_s, end_s, fit_mode=fit_mode
        )
        warning = validate_mode_limits(mode, w, h, int(frames_rgb.shape[0]))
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
        )
        return frames_rgb, display_frames, palette, frames_rects, audio_bytes, report

    def _on_generate_preview(self) -> None:
        if self._busy:
            return
        if not self.video_info:
            messagebox.showinfo("Falta video", "Selecciona un archivo de video o abre un .gdvid existente.")
            return
        try:
            params = self._parse_params()
        except ValueError:
            messagebox.showerror("Parámetros inválidos", "Verifica que resolución, FPS, inicio/fin y Object ID sean números válidos.")
            return

        mode, w, h, fps, start_s, end_s, delta, pal_size, _obj_id = params
        fit_mode = self._current_fit_mode()
        self._stop_playback()
        self._set_busy(True, "Extrayendo fotogramas y calculando objetos...")
        self.progress.set(0.25)

        def worker() -> None:
            try:
                _raw, disp, pal, rects, aud, report = self._process_video_data(
                    mode=mode, w=w, h=h, fps=fps, start_s=start_s, end_s=end_s,
                    delta=delta, pal_size=pal_size, fit_mode=fit_mode
                )
                self.after(0, lambda: self._on_preview_ready(disp, pal, rects, fps, report, aud))
            except Exception as exc:
                self.after(0, lambda: self._on_worker_error(str(exc)))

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
        self._set_busy(False, f"Vista previa lista ({disp.shape[0]} fotogramas).")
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
        self._set_busy(False, f"Error: {msg}")
        self.progress.set(0)
        messagebox.showerror("Error", msg)

    def _update_estimator_card(self, report: EstimateReport) -> None:
        color_map = {"green": "#22C55E", "yellow": "#F59E0B", "red": "#EF4444"}
        accent = color_map.get(report.severity, "#D1D5DB")
        self.est_title.configure(text=f"Estimador GD — {report.status_label}", text_color=accent)
        self.est_body.configure(
            text=(
                f"Objetos de pantalla: {report.screen_objects:,}   |   Triggers: {report.trigger_objects:,}\n"
                f"Total de objetos en nivel: {report.total_objects:,}   |   "
                f"Color Channels: {report.color_channels_used}   |   Group IDs: {report.group_ids_used}\n"
                f"Tamaño estimado .gdvid: {report.estimated_gdvid_kb:,.1f} KB"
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
        was_playing = self.is_playing
        if was_playing:
            self._stop_playback()
        self._render_preview_frame(int(round(val)))

    def _toggle_play(self) -> None:
        if self.preview_frames is None or self.preview_frames.shape[0] <= 1:
            return
        if self.is_playing:
            self._stop_playback()
        else:
            self.is_playing = True
            self.play_btn.configure(text="⏸ Pausar")
            self._play_start_frame = self.preview_idx
            self._play_start_wall = time.perf_counter()
            start_ms = int((self.preview_idx / max(1.0, self.preview_fps)) * 1000.0)
            self.audio_player.play(start_ms)
            self._play_tick()

    def _stop_playback(self) -> None:
        self.is_playing = False
        self.play_btn.configure(text="▶ Reproducir")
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
            messagebox.showinfo("Falta video", "Primero selecciona un archivo de video.")
            return
        try:
            params = self._parse_params()
        except ValueError:
            messagebox.showerror("Parámetros inválidos", "Verifica los campos numéricos.")
            return

        default_name = (self.name_var.get().strip() or "video") + ".gdvid"
        out_path = filedialog.asksaveasfilename(
            title="Guardar archivo .gdvid",
            defaultextension=".gdvid",
            initialfile=default_name,
            filetypes=[("GD Video (.gdvid)", "*.gdvid")],
        )
        if not out_path:
            return

        mode, w, h, fps, start_s, end_s, delta, pal_size, obj_id = params
        fit_mode = self._current_fit_mode()
        level_name = self.name_var.get().strip() or Path(out_path).stem
        save_mp3_sidecar = self.export_mp3_var.get()

        self._stop_playback()
        self._set_busy(True, "Procesando y exportando .gdvid...")
        self.progress.set(0.2)

        def worker() -> None:
            try:
                raw_frames, disp, pal, rects, audio_bytes, report = self._process_video_data(
                    mode=mode, w=w, h=h, fps=fps, start_s=start_s, end_s=end_s,
                    delta=delta, pal_size=pal_size, fit_mode=fit_mode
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
                mp3_path_str = ""
                if save_mp3_sidecar and audio_bytes:
                    mp3_path = Path(out_path).with_suffix(".mp3")
                    mp3_path.write_bytes(audio_bytes)
                    mp3_path_str = f"\nAudio NONG exportado: {mp3_path.name}"

                def done() -> None:
                    self._on_preview_ready(disp, pal, rects, fps, report, audio_bytes)
                    self.status_label.configure(
                        text=f"¡Exportado! {Path(out_path).name} ({bytes_written / 1024:.1f} KB)"
                    )
                    messagebox.showinfo(
                        "Exportación completa",
                        f"Archivo guardado en:\n{out_path}\n"
                        f"Tamaño: {bytes_written / 1024:.1f} KB\n"
                        f"Total de objetos GD: {report.total_objects:,}{mp3_path_str}",
                    )

                self.after(0, done)
            except Exception as exc:
                self.after(0, lambda: self._on_worker_error(str(exc)))

        threading.Thread(target=worker, daemon=True).start()
