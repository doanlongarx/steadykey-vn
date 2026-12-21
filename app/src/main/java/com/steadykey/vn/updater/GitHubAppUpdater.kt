package com.steadykey.vn.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Kết quả kiểm tra phiên bản mới từ GitHub Releases.
 */
data class ReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * Kiểm tra, tải về và mở trình cài đặt bản cập nhật APK trực tiếp từ GitHub Releases.
 * Chỉ chạy khi người dùng bấm kiểm tra/cập nhật trong [com.steadykey.vn.ui.SetupActivity];
 * tuyệt đối không truy cập mạng khi đang gõ phím.
 */
object GitHubAppUpdater {

    const val GITHUB_OWNER = "doanlongarx"
    const val GITHUB_REPO = "steadykey-vn"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun checkForUpdate(
        currentVersionName: String,
        onResult: (UpdateCheckResult) -> Unit
    ) {
        executor.execute {
            val result = try {
                val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "SteadyKeyVN-Android")
                }
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    UpdateCheckResult.UpToDate(currentVersionName)
                } else if (code !in 200..299) {
                    UpdateCheckResult.Error("Không thể kiểm tra cập nhật (HTTP $code).")
                } else {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    val json = JSONObject(body)
                    val tag = json.optString("tag_name", "").trim()
                    val title = json.optString("name", tag).ifBlank { tag }
                    val notes = json.optString("body", "").trim()
                    val assets = json.optJSONArray("assets")

                    var apkUrl = ""
                    var apkSize = 0L
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val name = asset.optString("name", "")
                            if (name.endsWith(".apk", ignoreCase = true)) {
                                apkUrl = asset.optString("browser_download_url", "")
                                apkSize = asset.optLong("size", 0L)
                                break
                            }
                        }
                    }

                    if (tag.isNotEmpty() && compareVersions(tag, currentVersionName) > 0 && apkUrl.isNotEmpty()) {
                        UpdateCheckResult.UpdateAvailable(
                            ReleaseInfo(
                                tagName = tag,
                                title = title,
                                notes = notes,
                                apkDownloadUrl = apkUrl,
                                apkSizeBytes = apkSize
                            )
                        )
                    } else {
                        UpdateCheckResult.UpToDate(currentVersionName)
                    }
                }
            } catch (e: Exception) {
                UpdateCheckResult.Error("Cần kết nối mạng để kiểm tra cập nhật (${e.javaClass.simpleName}).")
            }

            mainHandler.post { onResult(result) }
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun downloadAndInstallApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Int) -> Unit,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        val appContext = context.applicationContext
        executor.execute {
            try {
                val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
                // Dọn bản APK cũ nếu có.
                updatesDir.listFiles()?.forEach { it.delete() }
                val safeTag = release.tagName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val apkFile = File(updatesDir, "SteadyKeyVN-$safeTag.apk")

                val conn = (URL(release.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "SteadyKeyVN-Android")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    mainHandler.post { onError("Tải bản cập nhật thất bại (HTTP $code).") }
                    return@execute
                }

                val totalBytes = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastPercent = -1

                conn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val percent = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    mainHandler.post { onProgress(percent) }
                                }
                            }
                        }
                        output.flush()
                    }
                }
                conn.disconnect()

                mainHandler.post {
                    onProgress(100)
                    onReady()
                    launchInstaller(context, apkFile)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    onError("Không tải được bản cập nhật (${e.javaClass.simpleName}).")
                }
            }
        }
    }

    private fun launchInstaller(context: Context, apkFile: File) {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    /**
     * So sánh 2 chuỗi phiên bản semver (hỗ trợ tiền tố 'v' và hậu tố như '-stage1').
     * Trả về > 0 nếu [remote] mới hơn [current], 0 nếu bằng, < 0 nếu cũ hơn.
     */
    fun compareVersions(remote: String, current: String): Int {
        val rParts = parseVersionParts(remote)
        val cParts = parseVersionParts(current)
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        if (cleaned.isEmpty()) return listOf(0)
        return cleaned.split(".").map { segment ->
            segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
    }
}
