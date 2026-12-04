"""Lightweight Windows MCI MP3 audio player for .gdvid preview playback."""

from __future__ import annotations

import ctypes
import os
from pathlib import Path
import tempfile
import uuid


class AudioPreviewPlayer:
    """Plays embedded MP3 bytes using Windows winmm MCI without extra dependencies."""

    def __init__(self) -> None:
        self._alias = f"vgd_{uuid.uuid4().hex[:10]}"
        self._temp_file: Path | None = None
        self._loaded = False

    def _mci(self, command: str) -> int:
        if os.name != "nt":
            return 0
        winmm = ctypes.windll.winmm
        buf = ctypes.create_unicode_buffer(256)
        return int(winmm.mciSendStringW(command, buf, 255, 0))

    def load_mp3_bytes(self, mp3_bytes: bytes) -> bool:
        self.close()
        if os.name != "nt" or not mp3_bytes:
            return False

        fd, tmp_path = tempfile.mkstemp(prefix="vgd_prev_", suffix=".mp3")
        os.close(fd)
        path = Path(tmp_path)
        path.write_bytes(mp3_bytes)
        self._temp_file = path

        err = self._mci(f'open "{path}" type mpegvideo alias {self._alias}')
        if err != 0:
            self.close()
            return False
        self._loaded = True
        return True

    def play(self, start_ms: int = 0) -> None:
        if not self._loaded:
            return
        ms = max(0, int(start_ms))
        self._mci(f"play {self._alias} from {ms}")

    def pause(self) -> None:
        if not self._loaded:
            return
        self._mci(f"pause {self._alias}")

    def stop(self) -> None:
        if not self._loaded:
            return
        self._mci(f"stop {self._alias}")

    def close(self) -> None:
        if self._loaded:
            self._mci(f"close {self._alias}")
            self._loaded = False
        if self._temp_file is not None:
            try:
                self._temp_file.unlink(missing_ok=True)
            except OSError:
                pass
            self._temp_file = None
