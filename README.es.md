[English](README.md) | **Español**

# Video2GD (App Nativa + Mod de Geode)

Sistema completo para convertir videos (`.mp4`, `.mkv`, `.webm`, `.mov`, `.gif`) en niveles de **Geometry Dash 2.2** usando objetos reales del juego, con visor nativo de archivos `.gdvid` y audio sincronizado.

## Modos disponibles

| Modo | Cómo funciona en GD | Compartible sin mod | Recomendado para |
| :--- | :--- | :--- | :--- |
| **Tiempo Real (Mod)** | Mantiene una cuadrícula fija de objetos reales (`ID 211` o el item que elijas) y actualiza colores RGB + audio MP3 vía FMOD en vivo a cualquier FPS (60/120/240 Hz). | Requiere el mod | Videos largos y alta resolución (`128×72`, `160×90` @ 24–30 FPS) |
| **Vanilla RGB (899)** | Cada píxel usa un Color Channel (`1..950`) y emite `Color Trigger (899)` solo cuando el color cambia según el Umbral Delta. | **100% Vanilla** | Clips cortos a color (ej. `32×18` @ 12 FPS) |
| **Vanilla Rectángulos (1049)** | Cuantiza una paleta (2–32 colores o B/N), fusiona rectángulos por fotograma con escala `128`/`129` de GD 2.2 y los alterna con `Toggle Trigger (1049)`. | **100% Vanilla** | Anime, caricaturas, blanco/negro estilo *Bad Apple* |

---

## 1. App Nativa de Escritorio (Conversor y Visor `.gdvid`)

Descarga **`Video2GD-Setup.exe`** o **`Video2GD-Portable.zip`** desde [Releases](https://github.com/Polaricito/Video2GD/releases) (o compila localmente con `build_app.bat` para obtener `dist\Video2GD\Video2GD.exe`).

- **Interfaz bilingüe:** cambia en vivo entre **Español** y **English** desde la barra superior.
- **Presets HD y ajuste de aspecto:** hasta `160×90 @ 24fps` y `128×72 @ 30fps`, además de `Contener`, `Llenar`, `Estirar` y **Auto Ratio**.
- **Visor `.gdvid` integrado:** abre archivos `.gdvid` con doble clic (configurado por el instalador o con **Asociar .gdvid a App**) para reproducir video + audio y extraer el `.mp3`.

---

## 2. Mod de Geode (`meowl.video2gd`)

Plataformas soportadas en Geometry Dash `2.2091`: **Windows (Win64)** y **Android (64-bit / Android64)**.

1. Instala **`meowl.video2gd.geode`** dentro de `geode/mods/` en Geometry Dash (o compílalo localmente en Windows con `build_mod.bat`).
2. **Mis Niveles:** pulsa el botón azul del lado izquierdo para elegir un `.gdvid` y crear un nivel Showcase centrado (cámara estática + Zoom configurable, `0.85x` por defecto).
3. **Editor de Niveles:** abre el menú de pausa y pulsa el botón cian del lado izquierdo para insertar el video en el nivel actual sin colisiones de grupos/canales.

---

## 3. Releases instalables en GitHub

Al hacer push de un tag de versión (`git tag v1.0.1 && git push origin v1.0.1`) o ejecutar manualmente el workflow **Release Mod & App**, GitHub Actions compila y publica:
- `meowl.video2gd.geode` (paquete universal Windows + Android64)
- `Video2GD-Setup.exe`
- `Video2GD-Portable.zip`
