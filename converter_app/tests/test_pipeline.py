"""End-to-end tests for video probing, extraction, quantization, greedy meshing, estimation, and .gdvid I/O."""

from __future__ import annotations

from pathlib import Path
import subprocess
import sys

import numpy as np
import pytest

APP_DIR = Path(__file__).resolve().parents[1]
if str(APP_DIR) not in sys.path:
    sys.path.insert(0, str(APP_DIR))

from core.estimator import estimate_level_stats  # noqa: E402
from core.gdvid_format import (  # noqa: E402
    MODE_RUNTIME_RGB,
    MODE_VANILLA_RECTS,
    MODE_VANILLA_RGB,
    decode_rgb_rle,
    encode_rgb_rle,
    read_gdvid,
    write_gdvid,
)
from core.processor import (  # noqa: E402
    build_greedy_frames,
    count_delta_triggers,
    reconstruct_rects_frame,
    validate_mode_limits,
)
from core.video_loader import (  # noqa: E402
    extract_audio_mp3,
    extract_frames,
    find_ffmpeg_binary,
    probe_video,
)


@pytest.fixture(scope="module")
def sample_mp4(tmp_path_factory: pytest.TempPathFactory) -> Path:
    out = tmp_path_factory.mktemp("vid") / "sample.mp4"
    ffmpeg = find_ffmpeg_binary("ffmpeg")
    # 2-second portrait-aspect test video + 440Hz sine wave audio
    cmd = [
        ffmpeg,
        "-y",
        "-v",
        "error",
        "-f",
        "lavfi",
        "-i",
        "testsrc=duration=2:size=72x128:rate=15",
        "-f",
        "lavfi",
        "-i",
        "sine=frequency=440:duration=2",
        "-c:v",
        "libx264",
        "-pix_fmt",
        "yuv420p",
        "-c:a",
        "aac",
        str(out),
    ]
    subprocess.run(cmd, check=True)
    return out


def test_rle_roundtrip() -> None:
    rng = np.random.default_rng(42)
    frame = np.zeros((18, 32, 3), dtype=np.uint8)
    frame[2:8, 4:20] = (255, 100, 50)
    frame[10:14, 2:10] = rng.integers(0, 255, size=(4, 8, 3), dtype=np.uint8)

    encoded = encode_rgb_rle(frame)
    decoded = decode_rgb_rle(encoded, 32, 18)
    assert np.array_equal(frame, decoded)


def test_fit_modes_and_high_res_runtime(sample_mp4: Path, tmp_path: Path) -> None:
    for fit in ("contain", "cover", "stretch"):
        frames = extract_frames(
            sample_mp4, width=128, height=72, fps=10.0, start_sec=0.0, end_sec=0.6, fit_mode=fit
        )
        assert frames.shape[1:] == (72, 128, 3)
        assert frames.shape[0] >= 5

    # In contain mode, outer columns of a portrait video in 16:9 frame are black letterbox
    frames_contain = extract_frames(
        sample_mp4, width=128, height=72, fps=10.0, start_sec=0.0, end_sec=0.4, fit_mode="contain"
    )
    assert np.all(frames_contain[0, :, 0] == 0)

    audio = extract_audio_mp3(sample_mp4, start_sec=0.0, end_sec=0.6)
    hd_path = tmp_path / "hd128.gdvid"
    write_gdvid(
        hd_path,
        mode=MODE_RUNTIME_RGB,
        width=128,
        height=72,
        fps=10.0,
        name="HD Test",
        audio_mp3=audio,
        frames_rgb=frames,
    )
    loaded = read_gdvid(hd_path)
    assert loaded.width == 128
    assert loaded.height == 72
    assert loaded.frames_rgb is not None
    assert np.array_equal(loaded.frames_rgb, frames)


def test_pipeline_runtime_and_vanilla_rgb(sample_mp4: Path, tmp_path: Path) -> None:
    info = probe_video(sample_mp4)
    assert info.width == 72
    assert info.height == 128
    assert info.has_audio is True
    assert info.duration >= 1.8

    frames = extract_frames(sample_mp4, width=32, height=18, fps=10.0, start_sec=0.0, end_sec=1.5)
    assert frames.shape[1:] == (18, 32, 3)
    assert frames.shape[0] >= 12

    audio = extract_audio_mp3(sample_mp4, start_sec=0.0, end_sec=1.5)
    assert len(audio) > 500

    # Mode 0: Runtime RGB roundtrip
    rt_path = tmp_path / "runtime.gdvid"
    size0 = write_gdvid(
        rt_path,
        mode=MODE_RUNTIME_RGB,
        width=32,
        height=18,
        fps=10.0,
        pixel_object_id=211,
        name="Runtime Test",
        audio_mp3=audio,
        frames_rgb=frames,
    )
    assert size0 > len(audio)
    loaded0 = read_gdvid(rt_path)
    assert loaded0.mode == MODE_RUNTIME_RGB
    assert loaded0.name == "Runtime Test"
    assert loaded0.audio_mp3 == audio
    assert loaded0.frames_rgb is not None
    assert np.array_equal(loaded0.frames_rgb, frames)

    # Mode 1: Vanilla RGB
    triggers = count_delta_triggers(frames, threshold=12)
    assert triggers >= 32 * 18
    rep1 = estimate_level_stats(
        mode=MODE_VANILLA_RGB,
        width=32,
        height=18,
        frame_count=frames.shape[0],
        frames_rgb=frames,
        delta_threshold=12,
        audio_bytes_len=len(audio),
    )
    assert rep1.color_channels_used == 32 * 18
    assert rep1.total_objects == 32 * 18 + triggers + 1

    vrgb_path = tmp_path / "vanilla_rgb.gdvid"
    write_gdvid(
        vrgb_path,
        mode=MODE_VANILLA_RGB,
        width=32,
        height=18,
        fps=10.0,
        pixel_object_id=1764,
        delta_threshold=12,
        name="Vanilla RGB",
        audio_mp3=audio,
        frames_rgb=frames,
    )
    loaded1 = read_gdvid(vrgb_path)
    assert loaded1.pixel_object_id == 1764
    assert loaded1.delta_threshold == 12
    assert loaded1.frames_rgb is not None
    assert np.array_equal(loaded1.frames_rgb, frames)


def test_pipeline_greedy_rects(sample_mp4: Path, tmp_path: Path) -> None:
    frames = extract_frames(sample_mp4, width=48, height=27, fps=10.0, start_sec=0.0, end_sec=1.0)
    palette, frames_rects, _bg = build_greedy_frames(
        frames, palette_size=8, bw_mode=False, dither=False, skip_bg=True
    )
    assert 2 <= len(palette) <= 8
    assert len(frames_rects) == frames.shape[0]

    for rects in frames_rects:
        assert len(rects) >= 1
        recon = reconstruct_rects_frame(rects, palette, 48, 27)
        assert recon.shape == (27, 48, 3)

    solid_frame = np.full((1, 20, 30, 3), (255, 255, 255), dtype=np.uint8)
    solid_frame[0, 5:10, 5:15] = (0, 0, 0)
    pal_bw, rects_bw, _ = build_greedy_frames(solid_frame, bw_mode=True, skip_bg=True)
    assert pal_bw == [(0, 0, 0), (255, 255, 255)]
    assert len(rects_bw[0]) == 2
    rebuilt = reconstruct_rects_frame(rects_bw[0], pal_bw, 30, 20)
    assert np.array_equal(rebuilt, solid_frame[0])

    gdvid_path = tmp_path / "greedy.gdvid"
    write_gdvid(
        gdvid_path,
        mode=MODE_VANILLA_RECTS,
        width=48,
        height=27,
        fps=10.0,
        name="Greedy",
        palette=palette,
        frames_rects=frames_rects,
    )
    loaded = read_gdvid(gdvid_path)
    assert loaded.mode == MODE_VANILLA_RECTS
    assert loaded.palette == palette
    assert loaded.frames_rects == frames_rects


def test_limits_validation() -> None:
    assert validate_mode_limits(MODE_VANILLA_RGB, 40, 30, 100) is not None
    assert validate_mode_limits(MODE_VANILLA_RGB, 32, 18, 100) is None
    assert validate_mode_limits(MODE_VANILLA_RECTS, 64, 36, 9500) is not None
    assert validate_mode_limits(MODE_RUNTIME_RGB, 160, 90, 9500) is None
    assert validate_mode_limits(MODE_RUNTIME_RGB, 300, 200, 100) is not None


def test_i18n_es_and_en() -> None:
    from core.i18n import TRANSLATIONS, tr

    assert set(TRANSLATIONS["es"].keys()) == set(TRANSLATIONS["en"].keys())
    assert tr("en", "btn_export") == "Export .gdvid File"
    assert tr("es", "btn_export") == "Exportar Archivo .gdvid"

    rep_en = estimate_level_stats(mode=MODE_RUNTIME_RGB, width=128, height=72, frame_count=100, lang="en")
    assert "Realtime" in rep_en.status_label
    warn_en = validate_mode_limits(MODE_VANILLA_RGB, 40, 30, 100, lang="en")
    assert warn_en is not None and "exceeds" in warn_en


def test_parse_steam_library_vdf() -> None:
    from core.mod_installer import parse_steam_library_paths

    sample_vdf = """
    "libraryfolders"
    {
        "0"
        {
            "path"		"C:\\\\Program Files (x86)\\\\Steam"
        }
        "1"
        {
            "path"		"D:\\\\SteamLibrary"
        }
    }
    """
    libs = parse_steam_library_paths(sample_vdf)
    assert libs == [Path(r"C:\Program Files (x86)\Steam"), Path(r"D:\SteamLibrary")]

