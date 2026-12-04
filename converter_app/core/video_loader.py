"""FFmpeg/FFprobe discovery, video probing, frame extraction, and MP3 extraction."""

from __future__ import annotations

from dataclasses import dataclass
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
from typing import Callable, Optional

import numpy as np


@dataclass
class VideoInfo:
    path: Path
    duration: float
    width: int
    height: int
    fps: float
    has_audio: bool


def _hidden_creation_flags() -> int:
    return getattr(subprocess, "CREATE_NO_WINDOW", 0)


def find_ffmpeg_binary(name: str) -> str:
    """Locate ffmpeg or ffprobe in bundled app directory, PATH, or WinGet packages."""
    exe = f"{name}.exe" if os.name == "nt" and not name.endswith(".exe") else name

    # 1. Bundled inside PyInstaller frozen dist or _MEIPASS
    bundled_candidates = []
    if getattr(sys, "frozen", False):
        exe_dir = Path(sys.executable).resolve().parent
        bundled_candidates.extend(
            [
                exe_dir / "ffmpeg" / exe,
                exe_dir / exe,
                exe_dir / "_internal" / "ffmpeg" / exe,
            ]
        )
    meipass = getattr(sys, "_MEIPASS", None)
    if meipass:
        bundled_candidates.extend([Path(meipass) / "ffmpeg" / exe, Path(meipass) / exe])

    for candidate in bundled_candidates:
        if candidate.is_file():
            return str(candidate)

    # 2. System PATH
    found = shutil.which(name)
    if found:
        return found

    # 3. WinGet installation paths
    candidates = []
    local_app_data = os.environ.get("LOCALAPPDATA", "")
    if local_app_data:
        candidates.append(Path(local_app_data) / "Microsoft" / "WinGet" / "Links" / exe)
        winget_pkgs = Path(local_app_data) / "Microsoft" / "WinGet" / "Packages"
        if winget_pkgs.exists():
            for match in winget_pkgs.glob(f"Gyan.FFmpeg*/**/{exe}"):
                candidates.append(match)

    for candidate in candidates:
        if candidate.is_file():
            return str(candidate)

    raise FileNotFoundError(
        f"No se encontró '{name}'. Asegúrate de tener FFmpeg instalado o incluido junto a VideoToGD."
    )


def _parse_rate(rate_str: str) -> float:
    if not rate_str or rate_str == "0/0":
        return 30.0
    if "/" in rate_str:
        num_s, den_s = rate_str.split("/", 1)
        num = float(num_s)
        den = float(den_s)
        return num / den if den > 0 else 30.0
    return float(rate_str)


def probe_video(video_path: str | Path) -> VideoInfo:
    """Read video metadata using ffprobe."""
    path = Path(video_path)
    if not path.is_file():
        raise FileNotFoundError(f"No existe el archivo de video: {path}")

    ffprobe = find_ffmpeg_binary("ffprobe")
    cmd = [
        ffprobe,
        "-v",
        "error",
        "-show_format",
        "-show_streams",
        "-of",
        "json",
        str(path),
    ]
    res = subprocess.run(
        cmd,
        capture_output=True,
        text=True,
        check=True,
        creationflags=_hidden_creation_flags(),
    )
    data = json.loads(res.stdout)
    streams = data.get("streams", [])
    fmt = data.get("format", {})

    video_stream = next((s for s in streams if s.get("codec_type") == "video"), None)
    if not video_stream:
        raise ValueError("El archivo seleccionado no contiene una pista de video.")

    has_audio = any(s.get("codec_type") == "audio" for s in streams)
    width = int(video_stream.get("width", 0))
    height = int(video_stream.get("height", 0))
    fps = _parse_rate(video_stream.get("avg_frame_rate") or video_stream.get("r_frame_rate", "30/1"))

    duration_raw = fmt.get("duration") or video_stream.get("duration") or "0"
    duration = float(duration_raw)
    if duration <= 0 and path.suffix.lower() == ".gif":
        nb_frames = int(video_stream.get("nb_frames") or 1)
        duration = max(0.1, nb_frames / max(fps, 1.0))

    return VideoInfo(
        path=path,
        duration=max(0.0, duration),
        width=width,
        height=height,
        fps=fps,
        has_audio=has_audio,
    )


def build_scale_filter(width: int, height: int, fit_mode: str = "contain") -> str:
    """Build FFmpeg video scaling filter for stretch, contain (letterbox), or cover (crop)."""
    if fit_mode == "stretch":
        return f"scale={width}:{height}:flags=area"
    if fit_mode == "cover":
        return (
            f"scale={width}:{height}:force_original_aspect_ratio=increase:flags=area,"
            f"crop={width}:{height}"
        )
    # Default: contain with black letterbox/pillarbox
    return (
        f"scale={width}:{height}:force_original_aspect_ratio=decrease:flags=area,"
        f"pad={width}:{height}:(ow-iw)/2:(oh-ih)/2:black"
    )


def extract_frames(
    video_path: str | Path,
    width: int,
    height: int,
    fps: float,
    start_sec: float = 0.0,
    end_sec: Optional[float] = None,
    fit_mode: str = "contain",
    progress_cb: Optional[Callable[[int], None]] = None,
) -> np.ndarray:
    """Decode scaled RGB24 frames of shape (N, height, width, 3) using ffmpeg."""
    ffmpeg = find_ffmpeg_binary("ffmpeg")
    cmd = [ffmpeg, "-v", "error"]
    if start_sec > 0:
        cmd.extend(["-ss", f"{start_sec:.3f}"])
    cmd.extend(["-i", str(video_path)])
    if end_sec is not None and end_sec > start_sec:
        cmd.extend(["-t", f"{end_sec - start_sec:.3f}"])

    scale_vf = build_scale_filter(width, height, fit_mode=fit_mode)
    vf = f"fps={fps:.4f},{scale_vf}"
    cmd.extend(
        [
            "-vf",
            vf,
            "-pix_fmt",
            "rgb24",
            "-f",
            "rawvideo",
            "pipe:1",
        ]
    )

    frame_bytes = width * height * 3
    proc = subprocess.Popen(
        cmd,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        creationflags=_hidden_creation_flags(),
    )
    assert proc.stdout is not None
    assert proc.stderr is not None

    chunks = []
    count = 0
    while True:
        buf = proc.stdout.read(frame_bytes)
        if not buf or len(buf) < frame_bytes:
            break
        chunks.append(np.frombuffer(buf, dtype=np.uint8).reshape((height, width, 3)).copy())
        count += 1
        if progress_cb and count % 15 == 0:
            progress_cb(count)

    stderr_text = proc.stderr.read().decode("utf-8", errors="replace")
    ret = proc.wait()
    if ret != 0 and not chunks:
        raise RuntimeError(f"FFmpeg falló al decodificar video: {stderr_text.strip()}")
    if not chunks:
        raise ValueError("No se extrajeron fotogramas del rango seleccionado.")

    return np.stack(chunks, axis=0)


def extract_audio_mp3(
    video_path: str | Path,
    start_sec: float = 0.0,
    end_sec: Optional[float] = None,
    bitrate: str = "128k",
) -> bytes:
    """Extract trimmed audio as MP3 bytes; returns b'' if no audio stream exists."""
    info = probe_video(video_path)
    if not info.has_audio:
        return b""

    ffmpeg = find_ffmpeg_binary("ffmpeg")
    cmd = [ffmpeg, "-v", "error"]
    if start_sec > 0:
        cmd.extend(["-ss", f"{start_sec:.3f}"])
    cmd.extend(["-i", str(video_path)])
    if end_sec is not None and end_sec > start_sec:
        cmd.extend(["-t", f"{end_sec - start_sec:.3f}"])

    cmd.extend(
        [
            "-vn",
            "-acodec",
            "libmp3lame",
            "-b:a",
            bitrate,
            "-f",
            "mp3",
            "pipe:1",
        ]
    )
    res = subprocess.run(
        cmd,
        capture_output=True,
        creationflags=_hidden_creation_flags(),
    )
    if res.returncode != 0:
        raise RuntimeError(
            f"FFmpeg falló al extraer audio MP3: {res.stderr.decode('utf-8', errors='replace').strip()}"
        )
    return res.stdout
