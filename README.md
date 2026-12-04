# Video2GD (App Nativa + Mod de Geode)

Sistema completo para convertir videos (`.mp4`, `.mkv`, `.webm`, `.mov`, `.gif`) en niveles de **Geometry Dash 2.2** usando objetos reales del juego, con visor nativo de archivos `.gdvid` y audio sincronizado.

## Modos disponibles

| Modo | Cómo funciona en GD | Compartible sin mod | Recomendado para |
| :--- | :--- | :--- | :--- |
| **Tiempo Real (Mod)** | Mantiene una cuadrícula fija de objetos reales (`ID 211` o el item que elijas) y actualiza colores RGB + audio MP3 vía FMOD en vivo a cualquier FPS (60/120/240 Hz). | Requiere el mod | Videos largos y alta resolución (`128×72`, `160×90` @ 24–30 FPS) |
| **Vanilla RGB (899)** | Cada píxel usa un Color Channel (`1..950`) y emite `Color Trigger (899)` solo cuando el color cambia según el Umbral Delta. | **100% Vanilla** | Clips cortos a color (ej. 32×18 @ 12 FPS) |
| **Vanilla Rectángulos (1049)** | Cuantiza una paleta (2–32 colores o B/N), fusiona rectángulos por fotograma con escala `128`/`129` de GD 2.2 y los alterna con `Toggle Trigger (1049)`. | **100% Vanilla** | Anime, caricaturas, blanco/negro estilo *Bad Apple* |

---

## 1. App Nativa de Escritorio (Conversor y Visor `.gdvid`)

- Ejecuta `dist\VideoToGD\VideoToGD.exe` (incluye FFmpeg embebido, sin depender de Python instalado) o `run_converter.bat` en desarrollo.
- **Presets HD:** hasta `160×90 @ 24fps` y `128×72 @ 30fps` en Tiempo Real, además de presets Vanilla.
- **Ajuste de imagen y proporción:** `Contener (Bordes negros)`, `Llenar (Sin bordes / Recortar)`, `Estirar` y **Auto Ratio**.
- **Visor `.gdvid` integrado:** abre archivos `.gdvid` con doble clic (o desde **Abrir .gdvid (Visor)**) para reproducir video + audio y extraer el `.mp3`.

---

## 2. Mod de Geode (`meowl.video2gd`)

1. Ejecuta `build_mod.bat` (compila `geode_mod\build\meowl.video2gd.geode` y lo instala automáticamente en `Geometry Dash\geode\mods\`).
2. En **Mis Niveles**, pulsa el botón azul del lado izquierdo para crear un nivel Showcase centrado con cámara estática y Zoom configurable (`0.85x` por defecto).
3. En el **Editor de Niveles**, abre **Pausa** y pulsa el botón cian del lado izquierdo para insertar el video en el nivel actual sin colisiones de grupos/canales.

---

## 3. Releases instalables en GitHub

Para publicar una nueva release con `.geode`, `Video2GD-Setup.exe` y `Video2GD-Portable.zip` automáticamente:

```powershell
git tag v1.0.0
git push origin v1.0.0
```
