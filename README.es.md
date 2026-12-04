[English](README.md) | **Español**

# Video2GD (Apps para PC y Android + Mod de Geode)

Convierte videos (`.mp4`, `.mkv`, `.webm`, `.mov`, `.gif`) en niveles jugables de **Geometry Dash 2.2** usando objetos reales del juego, con apps nativas para **Windows** y **Android** (conversor, visor `.gdvid` con audio y autoinstalador de Geode en 1 toque).

## Modos disponibles

| Modo | Cómo funciona en GD | Compartible sin mod | Recomendado para |
| :--- | :--- | :--- | :--- |
| **Tiempo Real (Mod)** | Coloca una cuadrícula fija de objetos reales (`ID 211` o cualquier objeto tintable) y actualiza colores RGB + audio MP3 vía FMOD a cualquier FPS (60/120/240 Hz). | Requiere el mod | Videos largos y alta resolución (`128×72`, `160×90` @ 24–30 FPS) |
| **Vanilla RGB (899)** | Cada píxel usa un Color Channel (`1..950`) y emite `Color Trigger (899)` solo cuando el píxel cambia según el Umbral Delta. | **100% Vanilla** | Clips cortos a color (ej. `32×18` @ 12 FPS) |
| **Vanilla Rectángulos (1049)** | Cuantiza una paleta (2–32 colores o B/N), fusiona rectángulos por fotograma con escala `128`/`129` de GD 2.2 y los alterna con `Toggle Trigger (1049)`. | **100% Vanilla** | Anime, caricaturas, blanco/negro estilo *Bad Apple* |

---

## Guías rápidas de instalación

### Opción A: PC Windows (Comando automático en 1 línea)
Asegúrate de tener [Geode](https://geode-sdk.org/) instalado en Geometry Dash y ejecuta esto en **PowerShell**:

```powershell
irm https://raw.githubusercontent.com/Polaricito/Video2GD/main/scripts/install_pc.ps1 | iex
```

¿Qué hace automáticamente este script?
1. Detecta tu carpeta de Steam / Geometry Dash (incluso en discos o bibliotecas secundarias de Steam).
2. Descarga la última release de `meowl.video2gd.geode` directamente en `<Geometry Dash>/geode/mods/`.
3. Opcionalmente descarga y abre el instalador `Video2GD-Setup.exe` (puedes pasar `-ModOnly` o `-WithApp`).

**Desde la app de Windows:** también puedes pulsar el botón **Instalar / Actualizar Mod en GD** dentro de `Video2GD.exe` para actualizar el mod en cualquier momento.

<details>
<summary>Instalación manual en PC</summary>

1. Descarga **`meowl.video2gd.geode`** y **`Video2GD-Setup.exe`** (o **`Video2GD-Portable.zip`**) desde [Releases](https://github.com/Polaricito/Video2GD/releases).
2. Copia `meowl.video2gd.geode` dentro de `<Geometry Dash>/geode/mods/`.
3. Ejecuta `Video2GD-Setup.exe` (incluye FFmpeg y asocia automáticamente los archivos `.gdvid` al hacer doble clic).

</details>

---

### Opción B: Android (64-bit / Geode Launcher)
1. Instala **Geode Launcher** en Android y ábrelo al menos una vez para crear sus carpetas.
2. Descarga e instala **`Video2GD-Android.apk`** desde [Releases](https://github.com/Polaricito/Video2GD/releases).
3. Abre **Video2GD** -> ve a **Ajustes** -> pulsa **Permitir** en **Acceso a todos los archivos** (y Multimedia/Notificaciones si lo deseas).
4. Ve a la pestaña **Geode** -> pulsa **Descargar e Instalar Última Release**.
   - Descarga automáticamente el último `meowl.video2gd.geode` y lo deja en:
     `/storage/emulated/0/Android/media/com.geode.launcher/game/geode/mods/meowl.video2gd.geode`
   - También puedes personalizar esa ruta en **Ajustes -> Geode y Carpetas**.

---

## Apps de Android y Escritorio

### App Nativa de Android (`Video2GD-Android.apk`)
- **Conversor completo (3 modos):** decodificación por hardware con `MediaMetadataRetriever` / `MediaCodec` y codificación MP3 integrada (`jump3r`).
- **Visor `.gdvid` integrado:** render pixel-perfect, audio MP3 sincronizado y extracción de `.mp3`.
- **Autoinstalador Geode:** detecta la versión instalada de `meowl.video2gd.geode`, compara contra GitHub Releases e instala en 1 toque.
- **Ajustes y Perfil Local estilo Mornye:** tarjeta de cuenta local con foto, nombre editable y estadísticas de conversión, panel de estado de permisos, temas **Oscuro / AMOLED / Claro**, 7 colores de acento, selector **Español / English** y sección **Acerca de** con versión y buscador de actualizaciones.

### App de Windows (`Video2GD-Setup.exe` / `Video2GD-Portable.zip`)
- Cambio en vivo entre **Español** y **English**, presets HD hasta `160×90 @ 24fps` y `128×72 @ 30fps`, **Auto Ratio**, visor `.gdvid`, extractor `.mp3` y botón **Instalar / Actualizar Mod en GD**.

---

## Cómo usar el Mod de Geode (`meowl.video2gd`)
1. **Mis Niveles:** pulsa el botón azul de **Video2GD** a la izquierda para elegir un `.gdvid` y generar un nivel Showcase centrado (cámara estática + Zoom configurable, `0.85x` por defecto).
2. **Editor de Niveles:** abre el menú de pausa y pulsa el botón cian a la izquierda para insertar el video en el nivel actual sin colisiones de Group IDs ni Color Channels.

---

## Releases automáticas en GitHub
Al subir un tag de versión (ej. `git tag v1.1.0 && git push origin v1.1.0`), GitHub Actions compila y publica:
- `meowl.video2gd.geode` (paquete universal Windows + Android64)
- `Video2GD-Android.apk`
- `Video2GD-Setup.exe`
- `Video2GD-Portable.zip`
