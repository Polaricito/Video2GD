package com.meowl.video2gd.core

import android.content.Context
import android.net.Uri
import java.io.File
import java.time.LocalDate
import java.util.Locale

enum class AppThemeMode { DARK, AMOLED, LIGHT }

enum class MornyeAccentColor(val argbDark: Long, val argbLight: Long, val labelEn: String, val labelEs: String) {
    BLUE(0xFF0A84FF, 0xFF0071E3, "Blue", "Azul"),
    PURPLE(0xFFBF5AF2, 0xFFAF52DE, "Purple", "Morado"),
    TEAL(0xFF64D2FF, 0xFF30B0C7, "Teal", "Turquesa"),
    GREEN(0xFF30D158, 0xFF24863D, "Green", "Verde"),
    ORANGE(0xFFFF9F0A, 0xFFFF9500, "Orange", "Naranja"),
    RED(0xFFFF453A, 0xFFCC2E33, "Red", "Rojo"),
    PINK(0xFFFF375F, 0xFFFF2D55, "Pink", "Rosa"),
}

data class UserProfileState(
    val displayName: String = "Meowl Player",
    val bio: String = "Geometry Dash Video Creator",
    val avatarPath: String? = null,
    val videosConverted: Int = 0,
    val totalFrames: Long = 0L,
    val totalDurationSec: Float = 0f,
    val mode0Count: Int = 0,
    val mode1Count: Int = 0,
    val mode2Count: Int = 0,
    val activeDays: Int = 1,
    val lastActiveDate: String = "",
    val lastVideoName: String = "",
    val modInstallsCount: Int = 0,
) {
    val favoriteMode: Int
        get() = listOf(0 to mode0Count, 1 to mode1Count, 2 to mode2Count)
            .maxByOrNull { it.second }?.first ?: 0
}

data class AppSettingsState(
    val lang: String = "es",
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val accent: MornyeAccentColor = MornyeAccentColor.BLUE,
    val geodeModsDir: String = GeodeModInstaller.DEFAULT_GEODE_MODS_DIR,
    val gdvidOutputDir: String = GeodeModInstaller.DEFAULT_GDVID_OUT_DIR,
)

class AppPrefsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("video2gd_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): AppSettingsState {
        val defaultLang = if (Locale.getDefault().language.lowercase().startsWith("es")) "es" else "en"
        val themeStr = prefs.getString("theme_mode", AppThemeMode.DARK.name) ?: AppThemeMode.DARK.name
        val accentStr = prefs.getString("accent", MornyeAccentColor.BLUE.name) ?: MornyeAccentColor.BLUE.name
        return AppSettingsState(
            lang = prefs.getString("lang", defaultLang) ?: defaultLang,
            themeMode = runCatching { AppThemeMode.valueOf(themeStr) }.getOrDefault(AppThemeMode.DARK),
            accent = runCatching { MornyeAccentColor.valueOf(accentStr) }.getOrDefault(MornyeAccentColor.BLUE),
            geodeModsDir = prefs.getString("geode_mods_dir", GeodeModInstaller.DEFAULT_GEODE_MODS_DIR)
                ?: GeodeModInstaller.DEFAULT_GEODE_MODS_DIR,
            gdvidOutputDir = prefs.getString("gdvid_out_dir", GeodeModInstaller.DEFAULT_GDVID_OUT_DIR)
                ?: GeodeModInstaller.DEFAULT_GDVID_OUT_DIR,
        )
    }

    fun saveSettings(s: AppSettingsState) {
        prefs.edit()
            .putString("lang", s.lang)
            .putString("theme_mode", s.themeMode.name)
            .putString("accent", s.accent.name)
            .putString("geode_mods_dir", s.geodeModsDir)
            .putString("gdvid_out_dir", s.gdvidOutputDir)
            .apply()
    }

    fun loadProfile(): UserProfileState {
        return UserProfileState(
            displayName = prefs.getString("prof_name", "Meowl Player") ?: "Meowl Player",
            bio = prefs.getString("prof_bio", "Geometry Dash Video Creator") ?: "Geometry Dash Video Creator",
            avatarPath = prefs.getString("prof_avatar", null),
            videosConverted = prefs.getInt("prof_videos", 0),
            totalFrames = prefs.getLong("prof_frames", 0L),
            totalDurationSec = prefs.getFloat("prof_dur", 0f),
            mode0Count = prefs.getInt("prof_m0", 0),
            mode1Count = prefs.getInt("prof_m1", 0),
            mode2Count = prefs.getInt("prof_m2", 0),
            activeDays = prefs.getInt("prof_days", 1),
            lastActiveDate = prefs.getString("prof_last_day", "") ?: "",
            lastVideoName = prefs.getString("prof_last_video", "") ?: "",
            modInstallsCount = prefs.getInt("prof_mod_installs", 0),
        )
    }

    fun saveProfile(p: UserProfileState) {
        prefs.edit()
            .putString("prof_name", p.displayName)
            .putString("prof_bio", p.bio)
            .putString("prof_avatar", p.avatarPath)
            .putInt("prof_videos", p.videosConverted)
            .putLong("prof_frames", p.totalFrames)
            .putFloat("prof_dur", p.totalDurationSec)
            .putInt("prof_m0", p.mode0Count)
            .putInt("prof_m1", p.mode1Count)
            .putInt("prof_m2", p.mode2Count)
            .putInt("prof_days", p.activeDays)
            .putString("prof_last_day", p.lastActiveDate)
            .putString("prof_last_video", p.lastVideoName)
            .putInt("prof_mod_installs", p.modInstallsCount)
            .apply()
    }

    fun recordConversion(mode: Int, frameCount: Int, durationSec: Float, videoName: String): UserProfileState {
        val cur = loadProfile()
        val today = runCatching { LocalDate.now().toString() }.getOrDefault("")
        val newDays = if (cur.lastActiveDate.isNotBlank() && cur.lastActiveDate != today) {
            cur.activeDays + 1
        } else {
            maxOf(1, cur.activeDays)
        }
        val updated = cur.copy(
            videosConverted = cur.videosConverted + 1,
            totalFrames = cur.totalFrames + frameCount.toLong(),
            totalDurationSec = cur.totalDurationSec + durationSec,
            mode0Count = cur.mode0Count + if (mode == GdvidConstants.MODE_RUNTIME_RGB) 1 else 0,
            mode1Count = cur.mode1Count + if (mode == GdvidConstants.MODE_VANILLA_RGB) 1 else 0,
            mode2Count = cur.mode2Count + if (mode == GdvidConstants.MODE_VANILLA_RECTS) 1 else 0,
            activeDays = newDays,
            lastActiveDate = today.ifBlank { cur.lastActiveDate },
            lastVideoName = videoName,
        )
        saveProfile(updated)
        return updated
    }

    fun recordModInstall(): UserProfileState {
        val cur = loadProfile()
        val updated = cur.copy(modInstallsCount = cur.modInstallsCount + 1)
        saveProfile(updated)
        return updated
    }

    fun saveAvatarFromUri(uri: Uri): String? {
        return try {
            val dir = File(context.filesDir, "profile").apply { mkdirs() }
            val dest = File(dir, "avatar.jpg")
            context.contentResolver.openInputStream(uri)?.use { inp ->
                dest.outputStream().use { out -> inp.copyTo(out) }
            }
            dest.absolutePath
        } catch (_: Exception) {
            null
        }
    }
}
