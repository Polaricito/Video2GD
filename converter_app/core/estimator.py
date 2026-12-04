"""Estimate GD object count, trigger count, channel/group usage, and file size."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Optional, Sequence, Tuple

import numpy as np

from .gdvid_format import MODE_RUNTIME_RGB, MODE_VANILLA_RECTS, MODE_VANILLA_RGB
from .processor import count_delta_triggers


@dataclass
class EstimateReport:
    screen_objects: int
    trigger_objects: int
    total_objects: int
    color_channels_used: int
    group_ids_used: int
    estimated_gdvid_kb: float
    severity: str  # "green" | "yellow" | "red"
    status_label: str


def estimate_level_stats(
    *,
    mode: int,
    width: int,
    height: int,
    frame_count: int,
    frames_rgb: Optional[np.ndarray] = None,
    delta_threshold: int = 12,
    palette_size: int = 8,
    frames_rects: Optional[Sequence[Sequence[Tuple[int, int, int, int, int]]]] = None,
    audio_bytes_len: int = 0,
    lang: str = "es",
) -> EstimateReport:
    """Compute exact or tightly estimated GD level statistics."""
    is_en = (lang == "en")

    if mode == MODE_RUNTIME_RGB:
        screen_objs = width * height
        trigger_objs = 2
        total_objs = screen_objs + trigger_objs
        channels = 0
        groups = 1
        raw_kb = (frame_count * width * height * 3 * 0.35 + audio_bytes_len) / 1024.0
        severity = "green" if total_objs <= 14500 else "yellow"
        if is_en:
            label = (
                "Optimal for Realtime (smooth up to 160×90)"
                if severity == "green"
                else "Ultra-high resolution (>14.5k objects): check in-game FPS"
            )
        else:
            label = (
                "Óptimo para Tiempo Real (hasta 160×90 fluido)"
                if severity == "green"
                else "Resolución ultra alta (>14.5k objetos): verifica FPS en juego"
            )
        return EstimateReport(
            screen_objects=screen_objs,
            trigger_objects=trigger_objs,
            total_objects=total_objs,
            color_channels_used=channels,
            group_ids_used=groups,
            estimated_gdvid_kb=raw_kb,
            severity=severity,
            status_label=label,
        )

    if mode == MODE_VANILLA_RGB:
        screen_objs = width * height
        if frames_rgb is not None:
            color_triggers = count_delta_triggers(frames_rgb, delta_threshold)
        else:
            color_triggers = screen_objs + max(0, frame_count - 1) * int(screen_objs * 0.35)
        trigger_objs = color_triggers + 1
        total_objs = screen_objs + trigger_objs
        channels = screen_objs
        groups = 1
        raw_kb = (frame_count * width * height * 3 * 0.4 + audio_bytes_len) / 1024.0

        if channels > 950:
            severity = "red"
            label = (
                f"Exceeds Color Channel limit ({channels}/950)"
                if is_en
                else f"Excede límite de Color Channels ({channels}/950)"
            )
        elif total_objs < 40000:
            severity = "green"
            label = (
                "100% Vanilla — Lightweight (<40k objects)"
                if is_en
                else "100% Vanilla — Peso ligero (<40k objetos)"
            )
        elif total_objs <= 80000:
            severity = "yellow"
            label = (
                "100% Vanilla — Heavy level (40k–80k objects)"
                if is_en
                else "100% Vanilla — Nivel pesado (40k–80k objetos)"
            )
        else:
            severity = "red"
            label = (
                "Very heavy (>80k objects): lower FPS/resolution or raise Delta Threshold"
                if is_en
                else "Muy pesado (>80k objetos): baja FPS/resolución o sube Umbral Delta"
            )

        return EstimateReport(
            screen_objects=screen_objs,
            trigger_objects=trigger_objs,
            total_objects=total_objs,
            color_channels_used=channels,
            group_ids_used=groups,
            estimated_gdvid_kb=raw_kb,
            severity=severity,
            status_label=label,
        )

    # MODE_VANILLA_RECTS
    if frames_rects is not None:
        rect_objs = sum(len(r) for r in frames_rects)
    else:
        rect_objs = frame_count * max(12, (width * height) // 18)
    toggle_triggers = max(0, frame_count - 1) * 3
    trigger_objs = palette_size + 1 + toggle_triggers
    total_objs = rect_objs + trigger_objs
    channels = palette_size
    groups = 1 + frame_count
    raw_kb = (rect_objs * 9 + frame_count * 4 + audio_bytes_len) / 1024.0

    if frame_count > 9000:
        severity = "red"
        label = (
            f"Exceeds Group ID limit ({frame_count}/9000 frames)"
            if is_en
            else f"Excede límite de Group IDs ({frame_count}/9000 frames)"
        )
    elif total_objs < 40000:
        severity = "green"
        label = (
            "100% Vanilla Rectangles — Lightweight (<40k objects)"
            if is_en
            else "100% Vanilla Rectángulos — Peso ligero (<40k objetos)"
        )
    elif total_objs <= 80000:
        severity = "yellow"
        label = (
            "100% Vanilla Rectangles — Heavy level (40k–80k objects)"
            if is_en
            else "100% Vanilla Rectángulos — Nivel pesado (40k–80k objetos)"
        )
    else:
        severity = "red"
        label = (
            "Very heavy (>80k objects): reduce FPS/colors or trim duration"
            if is_en
            else "Muy pesado (>80k objetos): reduce FPS/colores o recorta duración"
        )

    return EstimateReport(
        screen_objects=rect_objs,
        trigger_objects=trigger_objs,
        total_objects=total_objs,
        color_channels_used=channels,
        group_ids_used=groups,
        estimated_gdvid_kb=raw_kb,
        severity=severity,
        status_label=label,
    )
