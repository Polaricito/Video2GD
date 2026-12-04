package com.meowl.video2gd.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meowl.video2gd.BuildConfig
import com.meowl.video2gd.core.AndroidVideoDecoder
import com.meowl.video2gd.core.AndroidVideoInfo
import com.meowl.video2gd.core.AppCatalog
import com.meowl.video2gd.core.AppPrefsStore
import com.meowl.video2gd.core.AppSettingsState
import com.meowl.video2gd.core.AppThemeMode
import com.meowl.video2gd.core.EstimateReport
import com.meowl.video2gd.core.GdvidCodec
import com.meowl.video2gd.core.GdvidConstants
import com.meowl.video2gd.core.GdvidData
import com.meowl.video2gd.core.GdvidProcessor
import com.meowl.video2gd.core.GeodeModInstaller
import com.meowl.video2gd.core.InstalledModInfo
import com.meowl.video2gd.core.MornyeAccentColor
import com.meowl.video2gd.core.PresetSpec
import com.meowl.video2gd.core.ReleaseInfo
import com.meowl.video2gd.core.S
import com.meowl.video2gd.core.UserProfileState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

enum class AppTab { CONVERT, VIEWER, GEODE, SETTINGS }

enum class SettingsSubRoute { MAIN, PROFILE, ABOUT }

data class PermissionSnapshot(
    val allFilesGranted: Boolean = false,
    val mediaVideoGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
)

data class ConvertUiState(
    val videoInfo: AndroidVideoInfo? = null,
    val levelName: String = "Mi Video2GD",
    val startSecStr: String = "0.0",
    val endSecStr: String = "10.0",
    val selectedPresetKey: String = "rt_128",
    val mode: Int = GdvidConstants.MODE_RUNTIME_RGB,
    val widthStr: String = "128",
    val heightStr: String = "72",
    val fpsStr: String = "24",
    val fitMode: String = "contain",
    val deltaThreshold: Int = 12,
    val paletteSize: Int = 8,
    val bwMode: Boolean = false,
    val skipBg: Boolean = true,
    val dither: Boolean = false,
    val pixelObjectId: Int = 211,
    val includeAudio: Boolean = true,
    val busy: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val report: EstimateReport? = null,
    val lastExportedPath: String? = null,
    val message: String? = null,
)

data class ViewerUiState(
    val fileName: String? = null,
    val gdvid: GdvidData? = null,
    val rawBytes: ByteArray? = null,
    val decodedFrames: List<ByteArray> = emptyList(),
    val availableGdvidFiles: List<File> = emptyList(),
    val report: EstimateReport? = null,
    val currentFrameIdx: Int = 0,
    val isPlaying: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

data class GeodeInstallerUiState(
    val installedMod: InstalledModInfo = InstalledModInfo(false, "${GeodeModInstaller.DEFAULT_GEODE_MODS_DIR}/${GeodeModInstaller.MOD_FILE_NAME}"),
    val latestRelease: ReleaseInfo? = null,
    val checking: Boolean = false,
    val installing: Boolean = false,
    val downloadProgress: Float = 0f,
    val statusMessage: String? = null,
    val error: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = AppPrefsStore(application)

    private val _activeTab = MutableStateFlow(AppTab.CONVERT)
    val activeTab: StateFlow<AppTab> = _activeTab.asStateFlow()

    private val _settingsRoute = MutableStateFlow(SettingsSubRoute.MAIN)
    val settingsRoute: StateFlow<SettingsSubRoute> = _settingsRoute.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<AppSettingsState> = _settings.asStateFlow()

    private val _profile = MutableStateFlow(store.loadProfile())
    val profile: StateFlow<UserProfileState> = _profile.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _convert = MutableStateFlow(ConvertUiState())
    val convert: StateFlow<ConvertUiState> = _convert.asStateFlow()

    private val _viewer = MutableStateFlow(ViewerUiState())
    val viewer: StateFlow<ViewerUiState> = _viewer.asStateFlow()

    private val _geode = MutableStateFlow(GeodeInstallerUiState())
    val geode: StateFlow<GeodeInstallerUiState> = _geode.asStateFlow()

    private var playbackJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var tempAudioFile: File? = null

    init {
        refreshPermissions()
        refreshInstalledModStatus()
        refreshAvailableGdvidFiles()
    }

    fun selectTab(tab: AppTab) {
        _activeTab.value = tab
        if (tab != AppTab.SETTINGS) {
            _settingsRoute.value = SettingsSubRoute.MAIN
        }
        if (tab == AppTab.GEODE) {
            refreshPermissions()
            refreshInstalledModStatus()
        } else if (tab == AppTab.SETTINGS) {
            refreshPermissions()
        } else if (tab == AppTab.VIEWER) {
            refreshAvailableGdvidFiles()
        }
    }

    fun refreshAvailableGdvidFiles() {
        val outDir = _settings.value.gdvidOutputDir
        val modsDir = _settings.value.geodeModsDir
        viewModelScope.launch(Dispatchers.IO) {
            val files = GeodeModInstaller.scanAvailableGdvidFiles(outDir, modsDir)
            _viewer.update { it.copy(availableGdvidFiles = files) }
        }
    }

    fun openSettingsSubRoute(route: SettingsSubRoute) {
        _settingsRoute.value = route
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val allFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        val mediaVideo = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            else ->
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        _permissions.value = PermissionSnapshot(allFiles, mediaVideo, notif)
    }

    // --- Settings & Profile actions ---
    fun setLanguage(lang: String) {
        val updated = _settings.value.copy(lang = lang)
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun setThemeMode(mode: AppThemeMode) {
        val updated = _settings.value.copy(themeMode = mode)
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun setAccent(accent: MornyeAccentColor) {
        val updated = _settings.value.copy(accent = accent)
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun setGeodeModsDir(path: String) {
        val clean = path.trim().ifBlank { GeodeModInstaller.DEFAULT_GEODE_MODS_DIR }
        val updated = _settings.value.copy(geodeModsDir = clean)
        _settings.value = updated
        store.saveSettings(updated)
        refreshInstalledModStatus()
    }

    fun setGdvidOutputDir(path: String) {
        val clean = path.trim().ifBlank { GeodeModInstaller.DEFAULT_GDVID_OUT_DIR }
        val updated = _settings.value.copy(gdvidOutputDir = clean)
        _settings.value = updated
        store.saveSettings(updated)
    }

    fun updateProfileIdentity(name: String, bio: String) {
        val updated = _profile.value.copy(
            displayName = name.trim().ifBlank { "Meowl Player" },
            bio = bio.trim().ifBlank { "Geometry Dash Video Creator" },
        )
        _profile.value = updated
        store.saveProfile(updated)
    }

    fun updateAvatarUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedPath = store.saveAvatarFromUri(uri)
            if (savedPath != null) {
                val updated = _profile.value.copy(avatarPath = savedPath)
                store.saveProfile(updated)
                _profile.value = updated
            }
        }
    }

    fun resetProfileStats() {
        val reset = _profile.value.copy(
            videosConverted = 0,
            totalFrames = 0L,
            totalDurationSec = 0f,
            mode0Count = 0,
            mode1Count = 0,
            mode2Count = 0,
            activeDays = 1,
            lastVideoName = "",
            modInstallsCount = 0,
        )
        store.saveProfile(reset)
        _profile.value = reset
    }

    // --- Convert screen actions ---
    fun onVideoPicked(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _convert.update { it.copy(busy = true, statusText = if (S.isEn(_settings.value.lang)) "Reading video metadata..." else "Leyendo metadatos del video...") }
            val result = withContext(Dispatchers.IO) { runCatching { AndroidVideoDecoder.probeVideo(ctx, uri) } }
            result.onSuccess { info ->
                val stem = info.displayName.substringBeforeLast('.').take(32).ifBlank { "Mi Video2GD" }
                val defaultEnd = if (_convert.value.mode == GdvidConstants.MODE_RUNTIME_RGB) {
                    info.durationSec
                } else {
                    minOf(info.durationSec, 20f)
                }
                _convert.update {
                    it.copy(
                        videoInfo = info,
                        levelName = stem,
                        startSecStr = "0.0",
                        endSecStr = String.format(java.util.Locale.US, "%.2f", defaultEnd),
                        busy = false,
                        statusText = if (S.isEn(_settings.value.lang)) "Video loaded. Adjust settings or export." else "Video cargado. Ajusta las opciones o exporta.",
                    )
                }
                recomputeQuickEstimate()
            }.onFailure { err ->
                _convert.update {
                    it.copy(
                        busy = false,
                        statusText = "Error: ${err.message}",
                        message = err.message,
                    )
                }
            }
        }
    }

    fun applyPreset(preset: PresetSpec) {
        _convert.update {
            it.copy(
                selectedPresetKey = preset.key,
                mode = preset.mode,
                widthStr = preset.width.toString(),
                heightStr = preset.height.toString(),
                fpsStr = if (preset.fps % 1f == 0f) preset.fps.toInt().toString() else preset.fps.toString(),
                deltaThreshold = preset.delta,
                paletteSize = preset.palette,
                bwMode = preset.bw,
            )
        }
        recomputeQuickEstimate()
    }

    fun updateConvertField(transform: (ConvertUiState) -> ConvertUiState) {
        _convert.update(transform)
        recomputeQuickEstimate()
    }

    fun autoAspectHeight() {
        val info = _convert.value.videoInfo
        if (info == null || info.width <= 0 || info.height <= 0) return
        val w = (_convert.value.widthStr.toIntOrNull() ?: 128).coerceIn(2, 256)
        val h = (w.toFloat() * info.height.toFloat() / info.width.toFloat()).roundToInt().coerceIn(2, 256)
        updateConvertField { it.copy(heightStr = h.toString()) }
    }

    private fun recomputeQuickEstimate() {
        val st = _convert.value
        val w = (st.widthStr.toIntOrNull() ?: 128).coerceIn(2, 256)
        val h = (st.heightStr.toIntOrNull() ?: 72).coerceIn(2, 256)
        val fps = (st.fpsStr.toFloatOrNull() ?: 24f).coerceIn(1f, 60f)
        val startS = max(0f, st.startSecStr.toFloatOrNull() ?: 0f)
        val endS = max(startS + 0.1f, st.endSecStr.toFloatOrNull() ?: 10f)
        val estFrames = max(1, ((endS - startS) * fps).toInt())
        val rep = GdvidProcessor.estimateLevelStats(
            mode = st.mode,
            width = w,
            height = h,
            frameCount = estFrames,
            deltaThreshold = st.deltaThreshold,
            paletteSize = if (st.bwMode) 2 else st.paletteSize,
            isEn = S.isEn(_settings.value.lang),
        )
        _convert.update { it.copy(report = rep) }
    }

    fun exportGdvid(targetFileName: String? = null) {
        val st = _convert.value
        val info = st.videoInfo ?: return
        if (st.busy) return

        val ctx = getApplication<Application>()
        val isEn = S.isEn(_settings.value.lang)
        val w = (st.widthStr.toIntOrNull() ?: 128).coerceIn(2, 256)
        val h = (st.heightStr.toIntOrNull() ?: 72).coerceIn(2, 256)
        val fps = (st.fpsStr.toFloatOrNull() ?: 24f).coerceIn(1f, 60f)
        val startS = max(0f, st.startSecStr.toFloatOrNull() ?: 0f)
        val endS = max(startS + 0.1f, st.endSecStr.toFloatOrNull() ?: info.durationSec)

        viewModelScope.launch {
            _convert.update {
                it.copy(
                    busy = true,
                    progress = 0.05f,
                    statusText = if (isEn) "Extracting video frames..." else "Extrayendo fotogramas del video...",
                    message = null,
                )
            }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val rawFrames = AndroidVideoDecoder.extractFrames(
                        context = ctx,
                        uri = info.uri,
                        targetW = w,
                        targetH = h,
                        fps = fps,
                        startSec = startS,
                        endSec = endS,
                        fitMode = st.fitMode,
                        onProgress = { p ->
                            _convert.update { cur -> cur.copy(progress = 0.05f + p * 0.55f) }
                        },
                    )
                    val limitWarn = GdvidProcessor.validateModeLimits(st.mode, w, h, rawFrames.size, isEn)
                    if (limitWarn != null) error(limitWarn)

                    var palette = emptyList<com.meowl.video2gd.core.RgbColor>()
                    var framesRects = emptyList<List<com.meowl.video2gd.core.GdvidRect>>()
                    if (st.mode == GdvidConstants.MODE_VANILLA_RECTS) {
                        _convert.update { cur ->
                            cur.copy(
                                progress = 0.65f,
                                statusText = if (isEn) "Quantizing & meshing rectangles..." else "Cuantizando y fusionando rectángulos...",
                            )
                        }
                        val greedy = GdvidProcessor.buildGreedyFrames(
                            framesRgb = rawFrames,
                            width = w,
                            height = h,
                            paletteSize = st.paletteSize,
                            bwMode = st.bwMode,
                            dither = st.dither,
                            skipBg = st.skipBg,
                        )
                        palette = greedy.palette
                        framesRects = greedy.framesRects
                    }

                    val audioMp3 = if (st.includeAudio && info.hasAudio) {
                        _convert.update { cur ->
                            cur.copy(
                                progress = 0.72f,
                                statusText = if (isEn) "Encoding audio to MP3..." else "Codificando audio a MP3...",
                            )
                        }
                        AndroidVideoDecoder.extractAudioMp3(ctx, info.uri, startS, endS) { p ->
                            _convert.update { cur -> cur.copy(progress = 0.72f + p * 0.18f) }
                        }
                    } else {
                        ByteArray(0)
                    }

                    val outDir = resolveWritableOutputDir(_settings.value.gdvidOutputDir)
                    val baseStem = (targetFileName ?: st.levelName).replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "video" }
                    val finalFile = File(outDir, if (baseStem.endsWith(".gdvid", true)) baseStem else "$baseStem.gdvid")

                    _convert.update { cur ->
                        cur.copy(
                            progress = 0.93f,
                            statusText = if (isEn) "Writing ${finalFile.name}..." else "Escribiendo ${finalFile.name}...",
                        )
                    }
                    val bytesWritten = GdvidCodec.writeGdvidFile(
                        outputFile = finalFile,
                        mode = st.mode,
                        width = w,
                        height = h,
                        fps = fps,
                        pixelObjectId = st.pixelObjectId,
                        deltaThreshold = st.deltaThreshold,
                        name = st.levelName.trim().ifBlank { "Video2GD" },
                        audioMp3 = audioMp3,
                        palette = palette,
                        framesRgb = if (st.mode != GdvidConstants.MODE_VANILLA_RECTS) rawFrames else emptyList(),
                        framesRects = framesRects,
                        useRle = true,
                    )

                    // Best-effort sync to Geode's shared folder so the mod sees it immediately
                    runCatching {
                        GeodeModInstaller.copyGdvidToGeodeInbox(
                            sourceBytes = finalFile.readBytes(),
                            fileName = finalFile.name,
                            modsDirPath = _settings.value.geodeModsDir,
                        )
                    }

                    val report = GdvidProcessor.estimateLevelStats(
                        mode = st.mode,
                        width = w,
                        height = h,
                        frameCount = rawFrames.size,
                        framesRgb = rawFrames,
                        deltaThreshold = st.deltaThreshold,
                        paletteSize = if (palette.isNotEmpty()) palette.size else st.paletteSize,
                        framesRects = framesRects,
                        audioBytesLen = audioMp3.size,
                        isEn = isEn,
                    )

                    val updatedProf = store.recordConversion(
                        mode = st.mode,
                        frameCount = rawFrames.size,
                        durationSec = rawFrames.size.toFloat() / fps,
                        videoName = finalFile.name,
                    )
                    _profile.value = updatedProf
                    Triple(finalFile, bytesWritten, report)
                }
            }

            res.onSuccess { (file, bytesWritten, rep) ->
                refreshAvailableGdvidFiles()
                val kb = bytesWritten / 1024f
                val doneMsg = if (isEn) {
                    "Exported ${file.name} (${String.format(java.util.Locale.US, "%.1f", kb)} KB) to ${file.parent}"
                } else {
                    "Exportado ${file.name} (${String.format(java.util.Locale.US, "%.1f", kb)} KB) en ${file.parent}"
                }
                _convert.update {
                    it.copy(
                        busy = false,
                        progress = 1f,
                        report = rep,
                        lastExportedPath = file.absolutePath,
                        statusText = doneMsg,
                        message = doneMsg,
                    )
                }
            }.onFailure { err ->
                _convert.update {
                    it.copy(
                        busy = false,
                        progress = 0f,
                        statusText = "Error: ${err.message}",
                        message = err.message,
                    )
                }
            }
        }
    }

    private fun resolveWritableOutputDir(preferredPath: String): File {
        val preferred = File(preferredPath)
        if ((preferred.exists() || preferred.mkdirs()) && preferred.canWrite()) {
            return preferred
        }
        val appExternal = getApplication<Application>().getExternalFilesDir("gdvid")
            ?: File(getApplication<Application>().filesDir, "gdvid")
        appExternal.mkdirs()
        return appExternal
    }

    fun clearConvertMessage() {
        _convert.update { it.copy(message = null) }
    }

    // --- Viewer actions ---
    fun openGdvidFromPath(path: String) {
        val file = File(path)
        if (!file.isFile) return
        viewModelScope.launch {
            loadGdvidInternal(file.name) { file.readBytes() }
        }
    }

    fun openGdvidFromUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val name = AndroidVideoDecoder.queryDisplayName(ctx, uri)
            loadGdvidInternal(name) {
                ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to open file stream")
            }
        }
    }

    private suspend fun loadGdvidInternal(displayName: String, loader: () -> ByteArray) {
        stopViewerPlayback()
        val isEn = S.isEn(_settings.value.lang)
        _viewer.update { it.copy(loading = true, error = null, message = null) }
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val raw = loader()
                val gd = GdvidCodec.readGdvid(raw)
                val disp = if (gd.mode == GdvidConstants.MODE_VANILLA_RECTS) {
                    gd.framesRects.map { GdvidProcessor.reconstructRectsFrame(it, gd.palette, gd.width, gd.height) }
                } else {
                    gd.framesRgb
                }
                val rep = GdvidProcessor.estimateLevelStats(
                    mode = gd.mode,
                    width = gd.width,
                    height = gd.height,
                    frameCount = gd.frameCount,
                    framesRgb = gd.framesRgb,
                    deltaThreshold = gd.deltaThreshold,
                    paletteSize = if (gd.palette.isNotEmpty()) gd.palette.size else 8,
                    framesRects = gd.framesRects,
                    audioBytesLen = gd.audioMp3.size,
                    isEn = isEn,
                )
                Pair(raw, Triple(gd, disp, rep))
            }
        }
        res.onSuccess { (raw, triple) ->
            val (gd, disp, rep) = triple
            prepareViewerAudio(gd.audioMp3)
            _viewer.update { cur ->
                cur.copy(
                    fileName = displayName,
                    gdvid = gd,
                    rawBytes = raw,
                    decodedFrames = disp,
                    report = rep,
                    currentFrameIdx = 0,
                    isPlaying = false,
                    loading = false,
                )
            }
        }.onFailure { err ->
            _viewer.update { it.copy(loading = false, error = err.message ?: "Invalid .gdvid") }
        }
    }

    private fun prepareViewerAudio(mp3Bytes: ByteArray) {
        runCatching {
            mediaPlayer?.release()
            mediaPlayer = null
            tempAudioFile?.delete()
            tempAudioFile = null
            if (mp3Bytes.isNotEmpty()) {
                val f = File(getApplication<Application>().cacheDir, "viewer_audio.mp3")
                f.writeBytes(mp3Bytes)
                tempAudioFile = f
                mediaPlayer = MediaPlayer().apply {
                    setDataSource(f.absolutePath)
                    prepare()
                }
            }
        }
    }

    fun toggleViewerPlay() {
        val st = _viewer.value
        val gd = st.gdvid ?: return
        if (st.decodedFrames.size <= 1) return
        if (st.isPlaying) {
            stopViewerPlayback()
        } else {
            val fps = max(1f, gd.fps)
            val startIdx = st.currentFrameIdx
            val startMs = ((startIdx / fps) * 1000f).toInt()
            runCatching {
                mediaPlayer?.let { mp ->
                    mp.seekTo(startMs)
                    mp.start()
                }
            }
            _viewer.update { it.copy(isPlaying = true) }
            val startWall = System.nanoTime()
            playbackJob = viewModelScope.launch {
                while (isActive) {
                    val elapsedSec = (System.nanoTime() - startWall) / 1_000_000_000.0
                    var nextIdx = startIdx + (elapsedSec * fps).toInt()
                    if (nextIdx >= st.decodedFrames.size) {
                        nextIdx = 0
                        stopViewerPlayback()
                        _viewer.update { cur -> cur.copy(currentFrameIdx = 0) }
                        break
                    }
                    _viewer.update { cur -> cur.copy(currentFrameIdx = nextIdx) }
                    delay(16L)
                }
            }
        }
    }

    fun seekViewerFrame(index: Int) {
        val st = _viewer.value
        if (st.decodedFrames.isEmpty()) return
        val clamped = index.coerceIn(0, st.decodedFrames.size - 1)
        if (st.isPlaying) stopViewerPlayback()
        _viewer.update { it.copy(currentFrameIdx = clamped) }
    }

    fun stopViewerPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        runCatching {
            if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
        }
        _viewer.update { it.copy(isPlaying = false) }
    }

    fun exportViewerMp3ToOutput() {
        val gd = _viewer.value.gdvid ?: return
        val isEn = S.isEn(_settings.value.lang)
        if (gd.audioMp3.isEmpty()) {
            _viewer.update { it.copy(message = if (isEn) "This .gdvid has no audio." else "Este .gdvid no contiene audio.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val dir = resolveWritableOutputDir(_settings.value.gdvidOutputDir)
            val stem = gd.name.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "audio" }
            val out = File(dir, "$stem.mp3")
            out.writeBytes(gd.audioMp3)
            _viewer.update {
                it.copy(message = if (isEn) "MP3 saved to ${out.absolutePath}" else "MP3 guardado en ${out.absolutePath}")
            }
        }
    }

    fun sendCurrentViewerGdvidToGeode() {
        val raw = _viewer.value.rawBytes ?: return
        val name = _viewer.value.fileName ?: _viewer.value.gdvid?.name ?: "video.gdvid"
        val isEn = S.isEn(_settings.value.lang)
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                GeodeModInstaller.copyGdvidToGeodeInbox(raw, name, _settings.value.geodeModsDir)
            }
            res.onSuccess { dest ->
                refreshAvailableGdvidFiles()
                _viewer.update {
                    it.copy(
                        message = if (isEn) {
                            "Copied to Geometry Dash: ${dest.absolutePath}"
                        } else {
                            "Copiado a Geometry Dash: ${dest.absolutePath}"
                        },
                    )
                }
            }.onFailure { err ->
                _viewer.update { it.copy(error = err.message ?: "Copy failed") }
            }
        }
    }

    fun clearViewerMessage() {
        _viewer.update { it.copy(message = null, error = null) }
    }

    // --- Geode Auto-Installer actions ---
    fun refreshInstalledModStatus() {
        val info = GeodeModInstaller.inspectInstalledMod(_settings.value.geodeModsDir)
        _geode.update { it.copy(installedMod = info) }
    }

    fun checkLatestRelease() {
        val isEn = S.isEn(_settings.value.lang)
        viewModelScope.launch {
            _geode.update { it.copy(checking = true, error = null) }
            val res = withContext(Dispatchers.IO) { runCatching { GeodeModInstaller.fetchLatestRelease() } }
            res.onSuccess { rel ->
                refreshInstalledModStatus()
                val updateNote = if (GeodeModInstaller.isNewerVersion(rel.tagName, BuildConfig.VERSION_NAME)) {
                    if (isEn) "New app release available: ${rel.tagName}" else "Nueva versión de app disponible: ${rel.tagName}"
                } else {
                    if (isEn) "Latest release: ${rel.tagName}" else "Última release: ${rel.tagName}"
                }
                _geode.update {
                    it.copy(
                        latestRelease = rel,
                        checking = false,
                        statusMessage = updateNote,
                    )
                }
            }.onFailure { err ->
                _geode.update { it.copy(checking = false, error = err.message ?: "Network error") }
            }
        }
    }

    fun downloadAndInstallLatestMod() {
        val isEn = S.isEn(_settings.value.lang)
        val modsDir = _settings.value.geodeModsDir
        viewModelScope.launch {
            _geode.update {
                it.copy(
                    installing = true,
                    downloadProgress = 0.05f,
                    error = null,
                    statusMessage = if (isEn) "Fetching latest release from GitHub..." else "Buscando última release en GitHub...",
                )
            }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val rel = _geode.value.latestRelease ?: GeodeModInstaller.fetchLatestRelease()
                    _geode.update { cur -> cur.copy(latestRelease = rel) }
                    val modUrl = rel.modDownloadUrl ?: error("${GeodeModInstaller.MOD_FILE_NAME} missing in ${rel.tagName}")
                    val file = GeodeModInstaller.downloadAndInstallMod(
                        modsDirPath = modsDir,
                        downloadUrl = modUrl,
                        expectedSizeBytes = rel.modSizeBytes,
                        onProgress = { p -> _geode.update { cur -> cur.copy(downloadProgress = p) } },
                    )
                    rel to file
                }
            }
            res.onSuccess { (rel, file) ->
                _profile.value = store.recordModInstall()
                refreshInstalledModStatus()
                _geode.update {
                    it.copy(
                        installing = false,
                        downloadProgress = 1f,
                        statusMessage = if (isEn) {
                            "Installed ${rel.tagName} to ${file.absolutePath}"
                        } else {
                            "Instalado ${rel.tagName} en ${file.absolutePath}"
                        },
                    )
                }
            }.onFailure { err ->
                _geode.update {
                    it.copy(
                        installing = false,
                        downloadProgress = 0f,
                        error = err.message ?: "Install failed",
                    )
                }
            }
        }
    }

    fun handleIncomingIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        openGdvidFromUri(uri)
        _activeTab.value = AppTab.VIEWER
    }

    override fun onCleared() {
        stopViewerPlayback()
        runCatching { mediaPlayer?.release() }
        tempAudioFile?.delete()
        super.onCleared()
    }
}
