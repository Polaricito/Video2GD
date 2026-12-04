"""Per-user Windows registry file association helper for .gdvid files (no UAC required)."""

from __future__ import annotations

import ctypes
import os
from pathlib import Path
import sys
from typing import Optional

PROG_ID = "VideoToGD.File"
EXTENSION = ".gdvid"


def get_default_open_command() -> tuple[str, Optional[str]]:
    """Return (command_line, icon_path) for current frozen .exe or Python venv."""
    if getattr(sys, "frozen", False):
        exe = str(Path(sys.executable).resolve())
        return f'"{exe}" "%1"', f'"{exe}",0'

    app_dir = Path(__file__).resolve().parents[1]
    main_py = app_dir / "main.py"
    pyw = Path(sys.executable).with_name("pythonw.exe")
    py_bin = pyw if pyw.is_file() else Path(sys.executable)
    icon_file = app_dir / "assets" / "app_icon.ico"
    icon_str = f'"{icon_file}",0' if icon_file.is_file() else None
    return f'"{py_bin}" "{main_py}" "%1"', icon_str


def register_gdvid_association(
    open_command: Optional[str] = None,
    icon_path: Optional[str] = None,
) -> str:
    """Register .gdvid under HKCU\\Software\\Classes so double-click opens VideoToGD."""
    if os.name != "nt":
        raise RuntimeError("La asociación de archivos solo está disponible en Windows.")

    import winreg

    if open_command is None:
        open_command, default_icon = get_default_open_command()
        if icon_path is None:
            icon_path = default_icon

    with winreg.CreateKey(winreg.HKEY_CURRENT_USER, rf"Software\Classes\{EXTENSION}") as k:
        winreg.SetValueEx(k, "", 0, winreg.REG_SZ, PROG_ID)

    with winreg.CreateKey(winreg.HKEY_CURRENT_USER, rf"Software\Classes\{PROG_ID}") as k:
        winreg.SetValueEx(k, "", 0, winreg.REG_SZ, "Video2GD (.gdvid)")

    if icon_path:
        with winreg.CreateKey(
            winreg.HKEY_CURRENT_USER, rf"Software\Classes\{PROG_ID}\DefaultIcon"
        ) as k:
            winreg.SetValueEx(k, "", 0, winreg.REG_SZ, icon_path)

    with winreg.CreateKey(
        winreg.HKEY_CURRENT_USER, rf"Software\Classes\{PROG_ID}\shell\open\command"
    ) as k:
        winreg.SetValueEx(k, "", 0, winreg.REG_SZ, open_command)

    # SHCNE_ASSOCCHANGED = 0x08000000, SHCNF_IDLIST = 0
    try:
        ctypes.windll.shell32.SHChangeNotify(0x08000000, 0, None, None)
    except Exception:
        pass

    return open_command
