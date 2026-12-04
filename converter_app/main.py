"""Entrypoint for the Video-to-GD (.gdvid) desktop converter & viewer app."""

from __future__ import annotations

from pathlib import Path
import sys
from typing import Optional

APP_DIR = Path(__file__).resolve().parent
if str(APP_DIR) not in sys.path:
    sys.path.insert(0, str(APP_DIR))

from ui.app_window import VideoConverterApp  # noqa: E402


def main() -> None:
    initial_gdvid: Optional[Path] = None
    if len(sys.argv) > 1:
        candidate = Path(sys.argv[1])
        if candidate.is_file() and candidate.suffix.lower() == ".gdvid":
            initial_gdvid = candidate
    app = VideoConverterApp(initial_gdvid=initial_gdvid)
    app.mainloop()


if __name__ == "__main__":
    main()
