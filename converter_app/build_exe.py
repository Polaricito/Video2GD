"""Build native Windows VideoToGD.exe via PyInstaller and bundle FFmpeg/FFprobe."""

from __future__ import annotations

from pathlib import Path
import shutil
import subprocess
import sys

import customtkinter

ROOT = Path(__file__).resolve().parents[1]
APP_DIR = ROOT / "converter_app"
if str(APP_DIR) not in sys.path:
    sys.path.insert(0, str(APP_DIR))

from core.video_loader import find_ffmpeg_binary  # noqa: E402


def main() -> None:
    ctk_dir = Path(customtkinter.__file__).resolve().parent
    ffmpeg_bin = Path(find_ffmpeg_binary("ffmpeg"))
    ffprobe_bin = Path(find_ffmpeg_binary("ffprobe"))
    icon_path = APP_DIR / "assets" / "app_icon.ico"

    cmd = [
        sys.executable,
        "-m",
        "PyInstaller",
        "--noconfirm",
        "--clean",
        "--onedir",
        "--windowed",
        "--name",
        "VideoToGD",
        "--icon",
        str(icon_path),
        "--paths",
        str(APP_DIR),
        "--add-data",
        f"{ctk_dir};customtkinter",
        "--add-data",
        f"{APP_DIR / 'assets'};assets",
        "--hidden-import",
        "PIL._tkinter_finder",
        "--distpath",
        str(ROOT / "dist"),
        "--workpath",
        str(ROOT / "build_pyinstaller"),
        "--specpath",
        str(ROOT / "build_pyinstaller"),
        str(APP_DIR / "main.py"),
    ]
    subprocess.run(cmd, check=True, cwd=str(ROOT))

    ffmpeg_out = ROOT / "dist" / "VideoToGD" / "ffmpeg"
    ffmpeg_out.mkdir(parents=True, exist_ok=True)
    shutil.copy2(ffmpeg_bin, ffmpeg_out / "ffmpeg.exe")
    shutil.copy2(ffprobe_bin, ffmpeg_out / "ffprobe.exe")
    print(f"[OK] VideoToGD.exe generado en: {ROOT / 'dist' / 'VideoToGD' / 'VideoToGD.exe'}")


if __name__ == "__main__":
    main()
