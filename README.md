**English** | [Español](README.es.md)

# Video2GD (PC & Android Apps + Geode Mod)

Convert videos (`.mp4`, `.mkv`, `.webm`, `.mov`, `.gif`) into playable **Geometry Dash 2.2** levels built from real in-game objects, with native **Windows** and **Android** `.gdvid` converter & previewer apps and a one-click Geode mod auto-installer.

## Available Modes

| Mode | How it works in GD | Vanilla Compatible | Best for |
| :--- | :--- | :--- | :--- |
| **Realtime (Mod)** | Places a fixed grid of real GD objects (`ID 211` or any custom tintable object ID) and updates RGB colors + FMOD-synced MP3 audio live at any refresh rate (60/120/240 FPS). | Requires mod | Long videos & high resolutions (`128×72`, `160×90` @ 24–30 FPS) |
| **Vanilla RGB (899)** | Binds each pixel to a Color Channel (`1..950`) and emits delta-compressed `Color Triggers (899)` only when a pixel changes beyond the threshold. | **100% Vanilla** | Short color clips (e.g. `32×18` @ 12 FPS) |
| **Vanilla Rectangles (1049)** | Quantizes a shared palette (2–32 colors or B/W), merges per-frame rectangles with GD 2.2 non-uniform scale (`128`/`129`), and swaps frames via `Toggle Triggers (1049)`. | **100% Vanilla** | Anime, cartoons, black & white (*Bad Apple* style) |

---

## Quick Installation Guides

### Option A: Windows PC (Automatic 1-Line Command)
Make sure [Geode](https://geode-sdk.org/) is installed in Geometry Dash, then run this in **PowerShell**:

```powershell
irm https://raw.githubusercontent.com/Polaricito/Video2GD/main/scripts/install_pc.ps1 | iex
```

What this script does automatically:
1. Detects your Steam / Geometry Dash installation directory (even across custom Steam library drives).
2. Downloads the latest `meowl.video2gd.geode` release into `<Geometry Dash>/geode/mods/`.
3. Optionally downloads and launches `Video2GD-Setup.exe` (or pass `-ModOnly` / `-WithApp`).

**Inside the Windows App:** You can also click **Install / Update Mod in GD** inside `Video2GD.exe` at any time to update the Geode mod directly.

<details>
<summary>Manual PC Installation</summary>

1. Download **`meowl.video2gd.geode`** and **`Video2GD-Setup.exe`** (or **`Video2GD-Portable.zip`**) from [Releases](https://github.com/Polaricito/Video2GD/releases).
2. Copy `meowl.video2gd.geode` into `<Geometry Dash>/geode/mods/`.
3. Run `Video2GD-Setup.exe` (bundles FFmpeg + registers double-click `.gdvid` file association).

</details>

---

### Option B: Android (64-bit / Geode Launcher)
1. Install **Geode Launcher** for Android and open it once so its game directory is created.
2. Download and install **`Video2GD-Android.apk`** from [Releases](https://github.com/Polaricito/Video2GD/releases).
3. Open **Video2GD** -> go to the **Settings** tab -> tap **Allow** on **All Files Access** (and Media/Notifications if desired).
4. Go to the **Geode** tab -> tap **Download & Install Latest Release**.
   - It automatically downloads the latest `meowl.video2gd.geode` into:
     `/storage/emulated/0/Android/media/com.geode.launcher/game/geode/mods/meowl.video2gd.geode`
   - You can also customize the mods folder path in **Settings -> Geode & Folders**.

---

## Mobile & Desktop Apps

### Android App (`Video2GD-Android.apk`)
- **All 3 `.gdvid` conversion modes** powered by Android `MediaMetadataRetriever` / `MediaCodec` + pure-JVM LAME MP3 encoder (`jump3r`).
- **Built-in `.gdvid` Viewer:** Crisp nearest-neighbor pixel rendering, synced MP3 playback, and `.mp3` extraction.
- **Geode Auto-Installer:** Checks installed `.geode` version vs. the latest GitHub Release and installs with 1 tap.
- **Mornye-inspired Settings & Local Profile:** Local account card with avatar, editable display name, conversion stats, interactive permission status badges, Dark / AMOLED / Light themes, 7 accent colors, ES/EN switcher, and **About** update checker.

### Desktop App (`Video2GD-Setup.exe` / `Video2GD-Portable.zip`)
- Live **English / Español** switcher, HD presets up to `160×90 @ 24fps` and `128×72 @ 30fps`, **Auto Ratio**, `.gdvid` viewer, `.mp3` extractor, and **Install / Update Mod in GD**.

---

## Using the Geode Mod (`meowl.video2gd`)
1. **My Levels:** Tap the blue **Video2GD** button on the left side to pick any `.gdvid` file and create a centered Showcase level (static camera + configurable Zoom, `0.85x` default).
2. **Level Editor:** Open the Pause Menu and tap the cyan button on the left to insert the video into your current level without Group ID or Color Channel collisions.

---

## Automated GitHub Releases
Pushing a version tag (e.g. `git tag v1.1.0 && git push origin v1.1.0`) builds and publishes:
- `meowl.video2gd.geode` (universal Windows + Android64 package)
- `Video2GD-Android.apk`
- `Video2GD-Setup.exe`
- `Video2GD-Portable.zip`
