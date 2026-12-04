"""Frame quantization, delta trigger calculation, and greedy 2D rectangle meshing."""

from __future__ import annotations

from typing import Dict, List, Optional, Tuple

import numpy as np
from PIL import Image

from .gdvid_format import MODE_RUNTIME_RGB, MODE_VANILLA_RECTS, MODE_VANILLA_RGB

# Presets of tintable Geometry Dash objects suitable as video pixels
PIXEL_OBJECT_PRESETS: Dict[str, int] = {
    "Bloque Sólido Blanco (ID 211)": 211,
    "Bloque Clásico Tintable (ID 1)": 1,
    "Círculo / Punto Sólido (ID 1764)": 1764,
    "Glow Cuadrado Suave (ID 1888)": 1888,
    "Píxel Pequeño / Orbe Decorativo (ID 725)": 725,
}

MAX_VANILLA_RGB_PIXELS = 950
MAX_VANILLA_RECT_FRAMES = 9000


def count_delta_triggers(frames_rgb: np.ndarray, threshold: int) -> int:
    """Count exact Color Triggers (899) needed for Mode 1 (frame 0 + changed pixels)."""
    if frames_rgb.size == 0:
        return 0
    n, h, w, _ = frames_rgb.shape
    total_pixels = h * w
    # Frame 0 always initializes every pixel channel
    triggers = total_pixels
    if n <= 1:
        return triggers

    last_sent = frames_rgb[0].astype(np.int16)
    thr = max(0, int(threshold))
    for idx in range(1, n):
        cur = frames_rgb[idx].astype(np.int16)
        if thr <= 0:
            changed = np.any(cur != last_sent, axis=-1)
        else:
            diff = np.abs(cur - last_sent)
            changed = np.max(diff, axis=-1) >= thr
        triggers += int(np.count_nonzero(changed))
        last_sent[changed] = cur[changed]

    return triggers


def quantize_frames_palette(
    frames_rgb: np.ndarray,
    palette_size: int = 8,
    bw_mode: bool = False,
    dither: bool = False,
) -> Tuple[np.ndarray, List[Tuple[int, int, int]]]:
    """Quantize all frames onto one shared global RGB palette (2..64 colors).

    Returns (indexed_frames (N, H, W) uint8, palette [(R, G, B), ...]).
    """
    n, h, w, _ = frames_rgb.shape
    if bw_mode:
        palette: List[Tuple[int, int, int]] = [(0, 0, 0), (255, 255, 255)]
        # Perceived luminance
        luma = (
            0.299 * frames_rgb[..., 0]
            + 0.587 * frames_rgb[..., 1]
            + 0.114 * frames_rgb[..., 2]
        )
        if dither:
            # Fast ordered 2x2 Bayer dithering on luminance
            bayer = np.array([[0.25, 0.75], [0.95, 0.45]], dtype=np.float32) * 255.0
            tile = np.tile(bayer, ((h + 1) // 2, (w + 1) // 2))[:h, :w]
            indexed = (luma >= tile[None, :, :]).astype(np.uint8)
        else:
            indexed = (luma >= 128.0).astype(np.uint8)
        return indexed, palette

    pal_count = max(2, min(64, int(palette_size)))
    # Sample up to 24 evenly spaced frames to build a representative global palette
    sample_indices = np.linspace(0, n - 1, min(n, 24), dtype=int)
    mosaic_rows = [frames_rgb[idx] for idx in sample_indices]
    mosaic = np.concatenate(mosaic_rows, axis=0)
    mosaic_img = Image.fromarray(mosaic, mode="RGB")
    quant_ref = mosaic_img.quantize(
        colors=pal_count,
        method=Image.Quantize.MEDIANCUT,
        dither=Image.Dither.NONE,
    )

    raw_pal = quant_ref.getpalette() or []
    palette = [
        (raw_pal[i * 3], raw_pal[i * 3 + 1], raw_pal[i * 3 + 2])
        for i in range(pal_count)
    ]

    dither_flag = Image.Dither.FLOYDSTEINBERG if dither else Image.Dither.NONE
    indexed_frames = np.empty((n, h, w), dtype=np.uint8)
    for i in range(n):
        im = Image.fromarray(frames_rgb[i], mode="RGB")
        q = im.quantize(palette=quant_ref, dither=dither_flag)
        indexed_frames[i] = np.asarray(q, dtype=np.uint8)

    return indexed_frames, palette


def find_dominant_bg_color(indexed_frames: np.ndarray) -> int:
    """Return the most frequent palette index across the entire animation."""
    counts = np.bincount(indexed_frames.ravel())
    return int(np.argmax(counts))


def greedy_mesh_frame(
    indexed_frame: np.ndarray,
    skip_color_idx: Optional[int] = None,
) -> List[Tuple[int, int, int, int, int]]:
    """Decompose a 2D palette-indexed frame into maximal non-overlapping rectangles.

    Returns list of (x, y, w, h, color_idx).
    """
    h, w = indexed_frame.shape
    visited = np.zeros((h, w), dtype=bool)
    if skip_color_idx is not None:
        visited[indexed_frame == skip_color_idx] = True

    rects: List[Tuple[int, int, int, int, int]] = []
    arr = indexed_frame

    for y in range(h):
        x = 0
        while x < w:
            if visited[y, x]:
                x += 1
                continue
            color = int(arr[y, x])
            # Expand horizontally as far as possible
            rw = 1
            while x + rw < w and not visited[y, x + rw] and int(arr[y, x + rw]) == color:
                rw += 1

            # Expand vertically while the entire [x : x + rw] span matches and is unvisited
            rh = 1
            while y + rh < h:
                row_slice = arr[y + rh, x : x + rw]
                vis_slice = visited[y + rh, x : x + rw]
                if np.any(vis_slice) or np.any(row_slice != color):
                    break
                rh += 1

            visited[y : y + rh, x : x + rw] = True
            rects.append((x, y, rw, rh, color))
            x += rw

    return rects


def build_greedy_frames(
    frames_rgb: np.ndarray,
    palette_size: int = 8,
    bw_mode: bool = False,
    dither: bool = False,
    skip_bg: bool = True,
) -> Tuple[List[Tuple[int, int, int]], List[List[Tuple[int, int, int, int, int]]], Optional[int]]:
    """Quantize frames and greedy-mesh every frame for Mode 2.

    If skip_bg is True, returns (palette, frames_rects, bg_color_idx), and embeds a
    single full-screen background rectangle in frame 0 (or backdrop) — specifically we
    keep bg_color_idx=None on frame 0 backdrop or emit a single backdrop rect? Actually,
    returning bg_color_idx lets the exporter or preview show the solid backdrop color
    and we prepend one backdrop rect of color bg_color_idx on a persistent screen layer
    or keep skip_color_idx for frames while Mode 2 draws the persistent backdrop!
    """
    indexed, palette = quantize_frames_palette(
        frames_rgb,
        palette_size=palette_size,
        bw_mode=bw_mode,
        dither=dither,
    )
    bg_idx = find_dominant_bg_color(indexed) if skip_bg else None

    frames_rects: List[List[Tuple[int, int, int, int, int]]] = []
    h, w = indexed.shape[1], indexed.shape[2]
    for i in range(indexed.shape[0]):
        rects = greedy_mesh_frame(indexed[i], skip_color_idx=bg_idx)
        # Ensure frame 0 carries a single full-screen base if desired, or keep persistent
        # Note: in Mode 2, every frame group only holds dynamic rects; if bg_idx is skipped,
        # the C++ builder paints a persistent full-screen rect on screenGroup using bg_idx!
        # To make the .gdvid self-contained without extra header fields, we put palette[0]
        # as the skipped background color by swapping bg_idx into slot 0? No: even cleaner,
        # let's only skip bg_idx when we don't need extra header fields by emitting 1
        # full-screen rect of bg_idx in frame 0? No, frame 0 gets toggled off at frame 1!
        # Instead, if skip_bg is True, swap bg_idx to palette[0] and ensure the C++ builder
        # draws a persistent backdrop rect in palette[0] if needed — OR include 1 full-screen
        # bg rect in every frame (only +1 object per frame!) which still saves ~40-70% objects!
        if bg_idx is not None:
            rects.insert(0, (0, 0, w, h, bg_idx))
        frames_rects.append(rects)

    return palette, frames_rects, bg_idx


def reconstruct_rects_frame(
    rects: List[Tuple[int, int, int, int, int]],
    palette: List[Tuple[int, int, int]],
    width: int,
    height: int,
) -> np.ndarray:
    """Rasterize greedy rectangles back to an (H, W, 3) uint8 RGB image for preview/testing."""
    canvas = np.zeros((height, width, 3), dtype=np.uint8)
    for rx, ry, rw, rh, cidx in rects:
        canvas[ry : ry + rh, rx : rx + rw] = palette[cidx]
    return canvas


def validate_mode_limits(
    mode: int, width: int, height: int, frame_count: int, lang: str = "es"
) -> Optional[str]:
    """Return a localized warning/error message if GD engine limits are exceeded."""
    is_en = (lang == "en")
    if mode == MODE_VANILLA_RGB and width * height > MAX_VANILLA_RGB_PIXELS:
        if is_en:
            return (
                f"Vanilla RGB uses 1 Color Channel per pixel (max {MAX_VANILLA_RGB_PIXELS}). "
                f"{width}×{height} = {width * height} pixels exceeds GD's 999 channel limit."
            )
        return (
            f"Vanilla RGB usa 1 Color Channel por píxel (máx. {MAX_VANILLA_RGB_PIXELS}). "
            f"{width}×{height} = {width * height} píxeles excede el límite de 999 canales de GD."
        )
    if mode == MODE_VANILLA_RECTS and frame_count > MAX_VANILLA_RECT_FRAMES:
        if is_en:
            return (
                f"Vanilla Rectangles uses 1 Group ID per frame (max {MAX_VANILLA_RECT_FRAMES}). "
                f"{frame_count} frames exceed GD's group limit."
            )
        return (
            f"Vanilla Rectángulos usa 1 Group ID por fotograma (máx. {MAX_VANILLA_RECT_FRAMES}). "
            f"{frame_count} fotogramas exceden el límite de grupos de GD."
        )
    if mode == MODE_RUNTIME_RGB and width * height > 36864:
        if is_en:
            return "Resolution too high (>256×144) exceeds the recommended maximum (36,864 pixels)."
        return "Resolución extremadamente alta (>256×144) excede el máximo recomendado (36,864 píxeles)."
    return None
