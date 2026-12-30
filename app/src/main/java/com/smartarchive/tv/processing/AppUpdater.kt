package com.smartarchive.tv.processing

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.smartarchive.tv.data.ArchiveDatabase
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * به‌روزرسانی خودکار نرم‌افزار: از سرور مشخص‌شده فایل version.json خوانده می‌شود
 * (versionCode, versionName, apk, sha256). اگر نسخهٔ سرور تازه‌تر باشد، فایل نصبی
 * دانلود، هش آن بررسی و برای نصب به سیستم سپرده می‌شود.
 */
object AppUpdater {
    /** مسیر پیش‌فرض version.json (در تنظیمات قابل تغییر است). */
    const val DEFAULT_UPDATE_URL =
        "https://github.com/128yahyapour-byte/smartarchive-app/releases/latest/download/version.json"

    data class CheckResult(
        val upToDate: Boolean,
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sha256: String
    )

    fun storedUpdateUrl(context: Context): String {
        val database = ArchiveDatabase(context)
        return try {
            database.updateUrl().ifBlank { DEFAULT_UPDATE_URL }
        } finally {
            database.close()
        }
    }

    fun currentVersionCode(context: Context): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionCode
    } catch (_: Exception) {
        0
    }

    fun currentVersionName(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName ?: ""
    } catch (_: Exception) {
        ""
    }

    fun checkForUpdate(context: Context, updateUrl: String): CheckResult {
        val json = fetchText(updateUrl) ?: throw IOException("دسترسی به سرور به‌روزرسانی انجام نشد")
        val root = JSONObject(json)
        val versionCode = root.optInt("versionCode", 0)
        val versionName = root.optString("versionName", "")
        val apkName = root.optString("apk", "app.apk")
        val sha256 = root.optString("sha256", "")
        val apkUrl = resolveUrl(updateUrl, apkName)
        if (versionCode <= 0) throw IOException("فایل version.json نامعتبر است")
        val current = currentVersionCode(context)
        return CheckResult(
            upToDate = versionCode <= current,
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = apkUrl,
            sha256 = sha256
        )
    }

    fun downloadApk(
        context: Context,
        apkUrl: String,
        sha256: String,
        versionCode: Int,
        onProgress: (Int) -> Unit
    ): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "smartarchive-$versionCode.apk")
        val connection = URL(apkUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("دانلود نسخهٔ جدید انجام نشد (کد ${connection.responseCode})")
            }
            val total = connection.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                java.io.FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        copied += read
                        if (total > 0) {
                            onProgress(((copied * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                    output.flush()
                }
            }
            val actual = digest.digest().toHexString()
            if (sha256.isNotBlank() && !actual.equals(sha256, ignoreCase = true)) {
                target.delete()
                throw IOException("بررسی هش نسخهٔ دانلودشده ناموفق بود")
            }
            return target
        } finally {
            connection.disconnect()
        }
    }

    fun launchInstall(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun fetchText(url: String): String? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            if (connection.responseCode in 200..299) {
                connection.inputStream?.bufferedReader()?.use { it.readText() }
            } else {
                null
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: Exception) {
        null
    }

    /** آدرس نسبی فایل نصبی نسبت به محل version.json حل می‌شود. */
    private fun resolveUrl(baseUrl: String, fileName: String): String {
        if (fileName.startsWith("http://") || fileName.startsWith("https://")) return fileName
        val base = baseUrl.substringBeforeLast('/')
        return "$base/$fileName"
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
