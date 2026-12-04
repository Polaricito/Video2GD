"""Helpers to detect Geometry Dash on Windows and install the latest Video2GD Geode mod."""

from __future__ import annotations

import json
import os
from pathlib import Path
import re
from typing import Any, Dict, List, Optional, Tuple
import urllib.request

RELEASE_API_URL = "https://api.github.com/repos/Polaricito/Video2GD/releases/latest"
MOD_ASSET_NAME = "meowl.video2gd.geode"
USER_AGENT = "Video2GD-Desktop/1.1"


def parse_steam_library_paths(vdf_text: str) -> List[Path]:
    """Extract all Steam library root paths from a Steam libraryfolders.vdf file."""
    paths: List[Path] = []
    seen = set()
    for m in re.finditer(r'"path"\s+"([^"]+)"', vdf_text):
        raw = m.group(1).replace("\\\\", "\\").strip()
        if raw and raw not in seen:
            seen.add(raw)
            paths.append(Path(raw))
    return paths


def _read_steam_paths_from_registry() -> List[Path]:
    roots: List[Path] = []
    if os.name != "nt":
        return roots
    try:
        import winreg  # type: ignore

        reg_locations = [
            (winreg.HKEY_CURRENT_USER, r"Software\Valve\Steam", "SteamPath"),
            (winreg.HKEY_LOCAL_MACHINE, r"SOFTWARE\WOW6432Node\Valve\Steam", "InstallPath"),
            (winreg.HKEY_LOCAL_MACHINE, r"SOFTWARE\Valve\Steam", "InstallPath"),
        ]
        for hive, subkey, val_name in reg_locations:
            try:
                with winreg.OpenKey(hive, subkey) as key:
                    val, _ = winreg.QueryValueEx(key, val_name)
                    if val:
                        p = Path(str(val).replace("/", "\\"))
                        if p not in roots:
                            roots.append(p)
            except OSError:
                continue
    except Exception:
        pass
    return roots


def find_gd_dir() -> Optional[Path]:
    """Locate the Geometry Dash installation directory on Windows."""
    candidates: List[Path] = []
    for steam_root in _read_steam_paths_from_registry():
        candidates.append(steam_root / "steamapps" / "common" / "Geometry Dash")
        vdf_path = steam_root / "steamapps" / "libraryfolders.vdf"
        if vdf_path.is_file():
            try:
                vdf_text = vdf_path.read_text(encoding="utf-8", errors="ignore")
                for lib in parse_steam_library_paths(vdf_text):
                    candidates.append(lib / "steamapps" / "common" / "Geometry Dash")
            except OSError:
                pass

    for fallback in (
        Path(r"C:\Program Files (x86)\Steam\steamapps\common\Geometry Dash"),
        Path(r"C:\Program Files\Steam\steamapps\common\Geometry Dash"),
        Path(r"D:\SteamLibrary\steamapps\common\Geometry Dash"),
        Path(r"E:\SteamLibrary\steamapps\common\Geometry Dash"),
        Path(r"F:\SteamLibrary\steamapps\common\Geometry Dash"),
    ):
        if fallback not in candidates:
            candidates.append(fallback)

    for folder in candidates:
        if (folder / "GeometryDash.exe").is_file() or (folder / "geode").is_dir():
            return folder
    return None


def fetch_latest_release(timeout: float = 15.0) -> Dict[str, Any]:
    """Fetch metadata for the latest Video2GD GitHub Release."""
    req = urllib.request.Request(
        RELEASE_API_URL,
        headers={
            "User-Agent": USER_AGENT,
            "Accept": "application/vnd.github+json",
        },
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def install_latest_geode_mod(gd_dir: Optional[Path] = None) -> Tuple[str, Path]:
    """Download the latest meowl.video2gd.geode release asset into <gd_dir>/geode/mods."""
    target_gd = gd_dir or find_gd_dir()
    if target_gd is None or not target_gd.is_dir():
        raise FileNotFoundError("Geometry Dash folder could not be detected.")

    release = fetch_latest_release()
    tag_name = str(release.get("tag_name") or "latest")
    assets = release.get("assets") or []
    mod_url: Optional[str] = None
    for asset in assets:
        if asset.get("name") == MOD_ASSET_NAME:
            mod_url = asset.get("browser_download_url")
            break
    if not mod_url:
        raise RuntimeError(f"{MOD_ASSET_NAME} not found in release {tag_name}.")

    mods_dir = target_gd / "geode" / "mods"
    mods_dir.mkdir(parents=True, exist_ok=True)
    dest_path = mods_dir / MOD_ASSET_NAME
    tmp_path = mods_dir / (MOD_ASSET_NAME + ".tmp")

    req = urllib.request.Request(mod_url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=60.0) as resp:
        data = resp.read()
    tmp_path.write_bytes(data)
    tmp_path.replace(dest_path)
    return tag_name, dest_path
