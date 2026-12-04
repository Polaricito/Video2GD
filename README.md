**English** | [Español](README.es.md)

# Video2GD (Native Converter App + Geode Mod)

Convert videos (`.mp4`, `.mkv`, `.webm`, `.mov`, `.gif`) into playable **Geometry Dash 2.2** levels built from real in-game objects, with a native `.gdvid` converter & previewer app featuring synchronized audio.

## Available Modes

| Mode | How it works in GD | Vanilla Compatible | Best for |
| :--- | :--- | :--- | :--- |
| **Realtime (Mod)** | Places a fixed grid of real GD objects (`ID 211` or any custom tintable object ID) and updates RGB colors + FMOD-synced MP3 audio live at any refresh rate (60/120/240 FPS). | Requires mod | Long videos & high resolutions (`128×72`, `160×90` @ 24–30 FPS) |
| **Vanilla RGB (899)** | Binds each pixel to a Color Channel (`1..950`) and emits delta-compressed `Color Triggers (899)` only when a pixel changes beyond the threshold. | **100% Vanilla** | Short color clips (e.g. `32×18` @ 12 FPS) |
| **Vanilla Rectangles (1049)** | Quantizes a shared palette (2–32 colors or B/W), merges per-frame rectangles with GD 2.2 non-uniform scale (`128`/`129`), and swaps frames via `Toggle Triggers (1049)`. | **100% Vanilla** | Anime, cartoons, black & white (*Bad Apple* style) |

---

## 1. Native Desktop App (`.gdvid` Converter & Viewer)

Download **`Video2GD-Setup.exe`** or **`Video2GD-Portable.zip`** from [Releases](https://github.com/Polaricito/Video2GD/releases) (or run `build_app.bat` locally to build `dist\Video2GD\Video2GD.exe`).

- **Bilingual UI:** Switch live between **English** and **Español** from the top bar.
- **HD Presets & Aspect Ratio Fitting:** Up to `160×90 @ 24fps` and `128×72 @ 30fps`, plus `Contain`, `Cover`, `Stretch`, and **Auto Ratio**.
- **Built-in `.gdvid` Viewer:** Double-click any `.gdvid` file (enabled automatically by the installer or via **Associate .gdvid to App**) to preview it with synced audio and extract its `.mp3`.

---

## 2. Geode Mod (`meowl.video2gd`)

Supported platforms on Geometry Dash `2.2091`: **Windows (Win64)** and **Android (64-bit / Android64)**.

1. Install **`meowl.video2gd.geode`** into your Geometry Dash `geode/mods/` folder (or run `build_mod.bat` locally on Windows).
2. **My Levels:** Click the blue **Video2GD** button on the left side to pick a `.gdvid` file and generate a centered Showcase level (static camera + configurable Zoom, `0.85x` default).
3. **Level Editor:** Open the Pause Menu and click the cyan button on the left to insert a video into your current level without Group ID or Color Channel collisions.

---

## 3. Automated GitHub Releases

Pushing a version tag (e.g. `git tag v1.0.1 && git push origin v1.0.1`) or triggering **Release Mod & App** in GitHub Actions builds and publishes:
- `meowl.video2gd.geode` (universal Windows + Android64 package)
- `Video2GD-Setup.exe`
- `Video2GD-Portable.zip`
