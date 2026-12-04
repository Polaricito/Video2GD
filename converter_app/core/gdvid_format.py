"""Binary .gdvid v1 reader and writer."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
import struct
from typing import Iterable, List, Optional, Sequence, Tuple

import numpy as np

MAGIC = b"GDVID001"
VERSION = 1

MODE_RUNTIME_RGB = 0
MODE_VANILLA_RGB = 1
MODE_VANILLA_RECTS = 2

FLAG_HAS_AUDIO = 1 << 0
FLAG_RLE_RGB = 1 << 1

HEADER_STRUCT = struct.Struct("<8sHBBHHfIHHB3B")
RECT_STRUCT = struct.Struct("<HHHHB")


@dataclass
class GdvidData:
    mode: int
    width: int
    height: int
    fps: float
    pixel_object_id: int
    delta_threshold: int
    name: str
    audio_mp3: bytes = b""
    palette: Optional[List[Tuple[int, int, int]]] = None
    frames_rgb: Optional[np.ndarray] = None  # shape (N, H, W, 3), uint8
    frames_rects: Optional[List[List[Tuple[int, int, int, int, int]]]] = None
    rle_compressed: bool = True

    @property
    def frame_count(self) -> int:
        if self.mode == MODE_VANILLA_RECTS:
            return len(self.frames_rects or [])
        return 0 if self.frames_rgb is None else int(self.frames_rgb.shape[0])


def encode_rgb_rle(frame_rgb: np.ndarray) -> bytes:
    """Encode an (H, W, 3) uint8 frame into PackBits-style RGB-pixel RLE."""
    pixels = np.ascontiguousarray(frame_rgb, dtype=np.uint8).reshape(-1, 3)
    n = pixels.shape[0]
    if n == 0:
        return b""

    raw = pixels.tobytes()
    out = bytearray()
    i = 0
    while i < n:
        # Check for a repeat run of at least 2 identical 3-byte pixels
        p0 = raw[i * 3 : (i + 1) * 3]
        run = 1
        max_repeat = min(129, n - i)
        while run < max_repeat and raw[(i + run) * 3 : (i + run + 1) * 3] == p0:
            run += 1

        if run >= 2:
            out.append(128 + (run - 2))
            out.extend(p0)
            i += run
        else:
            # Literal run up to 128 pixels; stop before a repeat of >= 2
            lit_start = i
            i += 1
            while i < n and (i - lit_start) < 128:
                if i + 1 < n and raw[i * 3 : (i + 1) * 3] == raw[(i + 1) * 3 : (i + 2) * 3]:
                    break
                i += 1
            lit_len = i - lit_start
            out.append(lit_len - 1)
            out.extend(raw[lit_start * 3 : i * 3])

    return bytes(out)


def decode_rgb_rle(payload: bytes, width: int, height: int) -> np.ndarray:
    """Decode a PackBits-style RGB-pixel RLE frame into shape (H, W, 3) uint8."""
    expected_pixels = width * height
    out = bytearray()
    pos = 0
    plen = len(payload)

    while pos < plen:
        ctrl = payload[pos]
        pos += 1
        if ctrl < 128:
            count = ctrl + 1
            byte_len = count * 3
            if pos + byte_len > plen:
                raise ValueError("Truncated literal run in .gdvid RLE frame")
            out.extend(payload[pos : pos + byte_len])
            pos += byte_len
        else:
            count = (ctrl - 128) + 2
            if pos + 3 > plen:
                raise ValueError("Truncated repeat run in .gdvid RLE frame")
            px = payload[pos : pos + 3]
            pos += 3
            out.extend(px * count)

    if len(out) != expected_pixels * 3:
        raise ValueError(
            f"Decoded RLE pixel byte count mismatch: got {len(out)}, expected {expected_pixels * 3}"
        )

    return np.frombuffer(out, dtype=np.uint8).reshape((height, width, 3)).copy()


def write_gdvid(
    output_path: str | Path,
    *,
    mode: int,
    width: int,
    height: int,
    fps: float,
    pixel_object_id: int = 211,
    delta_threshold: int = 12,
    name: str = "Video",
    audio_mp3: bytes = b"",
    palette: Optional[Sequence[Tuple[int, int, int]]] = None,
    frames_rgb: Optional[np.ndarray] = None,
    frames_rects: Optional[Sequence[Sequence[Tuple[int, int, int, int, int]]]] = None,
    use_rle: bool = True,
) -> int:
    """Write a .gdvid v1 file and return total bytes written."""
    path = Path(output_path)
    path.parent.mkdir(parents=True, exist_ok=True)

    if mode not in (MODE_RUNTIME_RGB, MODE_VANILLA_RGB, MODE_VANILLA_RECTS):
        raise ValueError(f"Invalid mode: {mode}")

    if mode == MODE_VANILLA_RECTS:
        if frames_rects is None:
            raise ValueError("frames_rects is required for MODE_VANILLA_RECTS")
        if not palette or not (2 <= len(palette) <= 64):
            raise ValueError("palette with 2..64 RGB colors is required for MODE_VANILLA_RECTS")
        frame_count = len(frames_rects)
        palette_size = len(palette)
        rle_flag = 0
    else:
        if frames_rgb is None:
            raise ValueError("frames_rgb is required for RGB modes")
        frames_rgb = np.ascontiguousarray(frames_rgb, dtype=np.uint8)
        if frames_rgb.ndim != 4 or frames_rgb.shape[1:] != (height, width, 3):
            raise ValueError(f"Expected frames shape (N, {height}, {width}, 3), got {frames_rgb.shape}")
        frame_count = int(frames_rgb.shape[0])
        palette_size = 0
        rle_flag = FLAG_RLE_RGB if use_rle else 0

    name_bytes = name.encode("utf-8")[:65535]
    audio_bytes = audio_mp3 or b""
    flags = (FLAG_HAS_AUDIO if audio_bytes else 0) | rle_flag

    header = HEADER_STRUCT.pack(
        MAGIC,
        VERSION,
        mode,
        flags,
        width,
        height,
        float(fps),
        frame_count,
        pixel_object_id,
        palette_size,
        max(0, min(255, int(delta_threshold))),
        0,
        0,
        0,
    )

    with path.open("wb") as fh:
        fh.write(header)
        fh.write(struct.pack("<H", len(name_bytes)))
        fh.write(name_bytes)
        fh.write(struct.pack("<I", len(audio_bytes)))
        if audio_bytes:
            fh.write(audio_bytes)

        if palette_size > 0 and palette is not None:
            pal_bytes = bytearray()
            for r, g, b in palette:
                pal_bytes.extend((int(r) & 0xFF, int(g) & 0xFF, int(b) & 0xFF))
            fh.write(pal_bytes)

        if mode == MODE_VANILLA_RECTS and frames_rects is not None:
            for rects in frames_rects:
                fh.write(struct.pack("<I", len(rects)))
                if rects:
                    buf = bytearray()
                    for rx, ry, rw, rh, cidx in rects:
                        buf.extend(RECT_STRUCT.pack(rx, ry, rw, rh, cidx))
                    fh.write(buf)
        elif frames_rgb is not None:
            for idx in range(frame_count):
                frame = frames_rgb[idx]
                if use_rle:
                    encoded = encode_rgb_rle(frame)
                    fh.write(struct.pack("<I", len(encoded)))
                    fh.write(encoded)
                else:
                    fh.write(np.ascontiguousarray(frame).tobytes())

    return path.stat().st_size


def read_gdvid(input_path: str | Path) -> GdvidData:
    """Read and validate a .gdvid v1 file."""
    path = Path(input_path)
    raw = path.read_bytes()
    if len(raw) < HEADER_STRUCT.size:
        raise ValueError("File too small to be a valid .gdvid")

    (
        magic,
        version,
        mode,
        flags,
        width,
        height,
        fps,
        frame_count,
        pixel_object_id,
        palette_size,
        delta_threshold,
        _r0,
        _r1,
        _r2,
    ) = HEADER_STRUCT.unpack_from(raw, 0)

    if magic != MAGIC:
        raise ValueError(f"Invalid magic header: {magic!r}")
    if version != VERSION:
        raise ValueError(f"Unsupported .gdvid version: {version}")

    offset = HEADER_STRUCT.size
    (name_len,) = struct.unpack_from("<H", raw, offset)
    offset += 2
    name = raw[offset : offset + name_len].decode("utf-8", errors="replace")
    offset += name_len

    (audio_len,) = struct.unpack_from("<I", raw, offset)
    offset += 4
    audio_mp3 = raw[offset : offset + audio_len] if audio_len > 0 else b""
    offset += audio_len

    palette: Optional[List[Tuple[int, int, int]]] = None
    if palette_size > 0:
        palette = []
        for _ in range(palette_size):
            r, g, b = raw[offset], raw[offset + 1], raw[offset + 2]
            palette.append((r, g, b))
            offset += 3

    use_rle = bool(flags & FLAG_RLE_RGB)

    if mode == MODE_VANILLA_RECTS:
        frames_rects: List[List[Tuple[int, int, int, int, int]]] = []
        for _ in range(frame_count):
            (rect_count,) = struct.unpack_from("<I", raw, offset)
            offset += 4
            rects: List[Tuple[int, int, int, int, int]] = []
            for _j in range(rect_count):
                rects.append(RECT_STRUCT.unpack_from(raw, offset))
                offset += RECT_STRUCT.size
            frames_rects.append(rects)
        return GdvidData(
            mode=mode,
            width=width,
            height=height,
            fps=fps,
            pixel_object_id=pixel_object_id,
            delta_threshold=delta_threshold,
            name=name,
            audio_mp3=audio_mp3,
            palette=palette,
            frames_rects=frames_rects,
            rle_compressed=False,
        )

    frames = np.empty((frame_count, height, width, 3), dtype=np.uint8)
    raw_frame_size = width * height * 3
    for i in range(frame_count):
        if use_rle:
            (byte_len,) = struct.unpack_from("<I", raw, offset)
            offset += 4
            frames[i] = decode_rgb_rle(raw[offset : offset + byte_len], width, height)
            offset += byte_len
        else:
            frames[i] = np.frombuffer(
                raw[offset : offset + raw_frame_size], dtype=np.uint8
            ).reshape((height, width, 3))
            offset += raw_frame_size

    return GdvidData(
        mode=mode,
        width=width,
        height=height,
        fps=fps,
        pixel_object_id=pixel_object_id,
        delta_threshold=delta_threshold,
        name=name,
        audio_mp3=audio_mp3,
        palette=palette,
        frames_rgb=frames,
        rle_compressed=use_rle,
    )
