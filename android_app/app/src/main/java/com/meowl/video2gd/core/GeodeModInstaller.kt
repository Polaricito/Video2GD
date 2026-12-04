package com.meowl.video2gd.core

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile

data class InstalledModInfo(
    val exists: Boolean,
    val path: String,
    val version: String? = null,
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
)

data class ReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val htmlUrl: String,
    val body: String,
    val modDownloadUrl: String?,
    val modSizeBytes: Long,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
)

object GeodeModInstaller {

    const val DEFAULT_GEODE_MODS_DIR = "/storage/emulated/0/Android/media/com.geode.launcher/game/geode/mods"
    const val DEFAULT_GDVID_OUT_DIR = "/storage/emulated/0/Download/Video2GD"
    const val MOD_FILE_NAME = "meowl.video2gd.geode"
    const val APK_FILE_NAME = "Video2GD-Android.apk"
    const val REPO_URL = "https://github.com/Polaricito/Video2GD"
    const val RELEASE_API_URL = "https://api.github.com/repos/Polaricito/Video2GD/releases/latest"

    fun geodeVideoInboxDir(modsDirPath: String): File {
        val modsDir = File(modsDirPath)
        val geodeDir = modsDir.parentFile ?: modsDir
        return File(geodeDir, "video2gd")
    }

    fun copyGdvidToGeodeInbox(
        sourceBytes: ByteArray,
        fileName: String,
        modsDirPath: String,
    ): File {
        val inbox = geodeVideoInboxDir(modsDirPath)
        if (!inbox.exists() && !inbox.mkdirs()) {
            throw IllegalStateException("Cannot create Geode video2gd folder: ${inbox.absolutePath}")
        }
        val cleanName = if (fileName.endsWith(".gdvid", ignoreCase = true)) fileName else "$fileName.gdvid"
        val dest = File(inbox, cleanName)
        dest.writeBytes(sourceBytes)
        return dest
    }

    fun scanAvailableGdvidFiles(outputDir: String, modsDir: String): List<File> {
        val dirs = listOfNotNull(
            File(outputDir),
            geodeVideoInboxDir(modsDir),
            File("/storage/emulated/0/Download/Video2GD"),
            File("/storage/emulated/0/Download"),
        )
        val seenPaths = HashSet<String>()
        val found = ArrayList<File>()
        for (dir in dirs) {
            if (!dir.isDirectory) continue
            val children = dir.listFiles() ?: continue
            for (f in children) {
                if (f.isFile && f.name.endsWith(".gdvid", ignoreCase = true)) {
                    val key = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                    if (seenPaths.add(key)) {
                        found.add(f)
                    }
                }
            }
        }
        return found.sortedByDescending { it.lastModified() }
    }

    fun inspectInstalledMod(modsDirPath: String): InstalledModInfo {
        val modFile = File(modsDirPath, MOD_FILE_NAME)
        if (!modFile.isFile) {
            return InstalledModInfo(exists = false, path = modFile.absolutePath)
        }
        var version: String? = null
        try {
            ZipFile(modFile).use { zip ->
                val entry = zip.getEntry("mod.json")
                if (entry != null) {
                    val raw = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                    version = JSONObject(raw).optString("version").takeIf { it.isNotBlank() }
                }
            }
        } catch (_: Exception) {
        }
        return InstalledModInfo(
            exists = true,
            path = modFile.absolutePath,
            version = version,
            sizeBytes = modFile.length(),
            lastModifiedMs = modFile.lastModified(),
        )
    }

    fun fetchLatestRelease(): ReleaseInfo {
        val conn = (URL(RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("User-Agent", "Video2GD-Android/1.1")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub API HTTP $code")
            }
            val json = conn.inputStream.bufferedReader().use { it.readText() }
            val obj = JSONObject(json)
            val assets = obj.optJSONArray("assets")

            var modUrl: String? = null
            var modSize = 0L
            var apkUrl: String? = null
            var apkSize = 0L

            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    when (a.optString("name")) {
                        MOD_FILE_NAME -> {
                            modUrl = a.optString("browser_download_url")
                            modSize = a.optLong("size", 0L)
                        }
                        APK_FILE_NAME -> {
                            apkUrl = a.optString("browser_download_url")
                            apkSize = a.optLong("size", 0L)
                        }
                    }
                }
            }

            return ReleaseInfo(
                tagName = obj.optString("tag_name", ""),
                releaseName = obj.optString("name", obj.optString("tag_name", "")),
                htmlUrl = obj.optString("html_url", REPO_URL),
                body = obj.optString("body", ""),
                modDownloadUrl = modUrl,
                modSizeBytes = modSize,
                apkDownloadUrl = apkUrl,
                apkSizeBytes = apkSize,
            )
        } finally {
            conn.disconnect()
        }
    }

    fun downloadAndInstallMod(
        modsDirPath: String,
        downloadUrl: String,
        expectedSizeBytes: Long = 0L,
        onProgress: (Float) -> Unit = {},
    ): File {
        val targetDir = File(modsDirPath)
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IllegalStateException("Cannot create Geode mods directory: $modsDirPath")
        }
        val destFile = File(targetDir, MOD_FILE_NAME)
        val tmpFile = File(targetDir, "$MOD_FILE_NAME.tmp")

        val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15000
            readTimeout = 45000
            setRequestProperty("User-Agent", "Video2GD-Android/1.1")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Download failed with HTTP $code")
            }
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else expectedSizeBytes
            var downloaded = 0L
            val buf = ByteArray(16384)
            conn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (destFile.exists() && !destFile.delete()) {
                // Overwrite via copy if delete is blocked on scoped storage bridge
                tmpFile.inputStream().use { inp ->
                    FileOutputStream(destFile, false).use { out -> inp.copyTo(out) }
                }
                tmpFile.delete()
            } else if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            onProgress(1f)
            return destFile
        } catch (t: Throwable) {
            tmpFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }

    fun normalizeVersion(raw: String?): String = raw.orEmpty().trim().removePrefix("v")

    fun isNewerVersion(candidate: String?, current: String?): Boolean {
        val cParts = normalizeVersion(candidate).split('.').mapNotNull { it.toIntOrNull() }
        val curParts = normalizeVersion(current).split('.').mapNotNull { it.toIntOrNull() }
        if (cParts.isEmpty()) return false
        if (curParts.isEmpty()) return true
        val n = maxOf(cParts.size, curParts.size)
        for (i in 0 until n) {
            val a = cParts.getOrElse(i) { 0 }
            val b = curParts.getOrElse(i) { 0 }
            if (a > b) return true
            if (a < b) return false
        }
        return false
    }
}
