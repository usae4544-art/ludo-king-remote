package com.ludoking.remote.pro.network

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.ludoking.remote.pro.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val hasUpdate: Boolean = false,
    val versionTag: String = "",
    val notes: String = "",
    val downloadUrl: String = "",
    val message: String = ""
)

object UpdateManager {

    private const val RELEASES_LATEST_API =
        "https://api.github.com/repos/usae4544-art/ludo-king-remote/releases/latest"

    fun checkLatestRelease(callback: (AppUpdateInfo) -> Unit) {
        Thread({
            try {
                val conn = (URL(RELEASES_LATEST_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "LudoKingPro-Android/${BuildConfig.VERSION_NAME}")
                }

                if (conn.responseCode != 200) {
                    callback(
                        AppUpdateInfo(
                            hasUpdate = false,
                            message = "No newer update found (HTTP ${conn.responseCode})."
                        )
                    )
                    return@Thread
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "")
                val notes = json.optString("body", "")
                val assets = json.optJSONArray("assets")

                var apkUrl = json.optString("html_url", "")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", apkUrl)
                            break
                        }
                    }
                }

                val newer = compareSemver(tag, BuildConfig.VERSION_NAME) > 0
                callback(
                    AppUpdateInfo(
                        hasUpdate = newer,
                        versionTag = tag,
                        notes = notes.take(240),
                        downloadUrl = apkUrl,
                        message = if (newer) {
                            "New version $tag available!"
                        } else {
                            "Aap latest version v${BuildConfig.VERSION_NAME} par hain."
                        }
                    )
                )
            } catch (e: Exception) {
                callback(
                    AppUpdateInfo(
                        hasUpdate = false,
                        message = "Update check nahi ho paya: ${e.message}"
                    )
                )
            }
        }, "ludo-update-check").start()
    }

    fun downloadAndInstallApk(
        activity: Activity,
        apkUrl: String,
        versionTag: String,
        onProgress: (Int, String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            onError("Pehle 'Install unknown apps' permission ON karein, phir Update Now dabayein.")
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}")
            )
            activity.startActivity(intent)
            return
        }

        if (!apkUrl.endsWith(".apk", ignoreCase = true) && !apkUrl.contains("/releases/download/")) {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
            return
        }

        Thread({
            try {
                onProgress(0, "Downloading $versionTag...")
                val outFile = File(activity.cacheDir, "ludo-king-update.apk")
                if (outFile.exists()) outFile.delete()

                var currentUrl = apkUrl
                var conn: HttpURLConnection
                var redirects = 0
                while (true) {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15000
                        readTimeout = 30000
                        setRequestProperty("User-Agent", "LudoKingPro-Android/${BuildConfig.VERSION_NAME}")
                    }
                    val code = conn.responseCode
                    if (code in 300..399 && redirects < 6) {
                        val loc = conn.getHeaderField("Location") ?: break
                        conn.disconnect()
                        currentUrl = loc
                        redirects++
                    } else {
                        break
                    }
                }

                val totalBytes = conn.contentLengthLong.coerceAtLeast(1L)
                var downloaded = 0L
                val buf = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            onProgress(pct, "Downloading $versionTag ($pct%)...")
                        }
                    }
                }

                val apkUri = FileProvider.getUriForFile(
                    activity,
                    "${activity.packageName}.fileprovider",
                    outFile
                )

                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activity.runOnUiThread {
                    onProgress(100, "Installing...")
                    activity.startActivity(installIntent)
                }
            } catch (e: Exception) {
                onError("Download failed: ${e.message}")
            }
        }, "ludo-apk-download").start()
    }

    fun compareSemver(remoteTag: String, currentVersion: String): Int {
        val pa = remoteTag.trim().removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = currentVersion.trim().removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until 3) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va > vb) return 1
            if (va < vb) return -1
        }
        return 0
    }
}
