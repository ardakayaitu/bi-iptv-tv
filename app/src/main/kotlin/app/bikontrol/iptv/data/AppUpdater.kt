package app.bikontrol.iptv.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class UpdateCheckResult(
    val currentVersion: String,
    val available: Boolean,
    val latestVersion: String? = null,
    val notes: String? = null,
    val downloadUrl: String? = null,
    val assetSizeBytes: Long = 0L,
)

object AppUpdater {

    const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/ardakayaitu/bi-iptv-tv/releases/latest"

    fun getCurrentVersion(context: Context): String {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "1.0.0"
        }.getOrDefault("1.0.0")
    }

    fun isNewerVersion(remote: String, current: String): Boolean {
        val rParts = remote.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val cParts = current.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    suspend fun checkForUpdate(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        val current = getCurrentVersion(context)
        val req = Request.Builder()
            .url(GITHUB_LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "BiIPTV-TV/$current")
            .build()

        XtreamClient.httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) {
                return@withContext UpdateCheckResult(currentVersion = current, available = false)
            }
            if (!resp.isSuccessful) {
                throw IllegalStateException("Güncelleme kontrolü başarısız (${resp.code})")
            }
            val body = resp.body?.string().orEmpty()
            val json = JSONObject(body)
            val tagName = json.optString("tag_name").trim()
            val latestVer = tagName.removePrefix("v").removePrefix("V")
            val notes = json.optString("body").trim().ifEmpty { null }

            var apkUrl: String? = null
            var apkSize = 0L
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase()
                    if (name.endsWith(".apk")) {
                        apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                        apkSize = asset.optLong("size", 0L)
                        break
                    }
                }
            }

            val available = latestVer.isNotEmpty() && apkUrl != null && isNewerVersion(latestVer, current)
            UpdateCheckResult(
                currentVersion = current,
                available = available,
                latestVersion = latestVer.ifEmpty { null },
                notes = notes,
                downloadUrl = apkUrl,
                assetSizeBytes = apkSize,
            )
        }
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        onProgress: (downloaded: Long, total: Long, percent: Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "bi-iptv-update.apk")
        if (target.exists()) target.delete()

        val req = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", "BiIPTV-TV")
            .build()

        XtreamClient.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("APK indirilemedi (${resp.code})")
            }
            val body = resp.body ?: throw IllegalStateException("Boş indirme yanıtı")
            val total = body.contentLength()
            var downloaded = 0L
            var lastEmit = 0L

            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || (total > 0 && downloaded >= total)) {
                            val pct = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                            onProgress(downloaded, total, pct)
                            lastEmit = now
                        }
                    }
                    output.flush()
                }
            }
        }
        target
    }

    /**
     * Launches Android's system package installer for [apkFile].
     * Returns `false` if the user still needs to grant "Install unknown apps" permission
     * (in which case the system settings screen has been opened).
     */
    fun launchInstaller(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permIntent)
                return false
            }
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }
}
