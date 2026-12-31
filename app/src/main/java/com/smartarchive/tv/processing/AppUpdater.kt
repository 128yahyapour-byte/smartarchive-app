package com.smartarchive.tv.processing

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.smartarchive.tv.data.ArchiveDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * به‌روزرسانی خودکار نرم‌افزار: از سرور مشخص‌شده فایل version.json خوانده می‌شود
 * (versionCode, versionName, apk یا parts، sha256). فایل نصبی می‌تواند یک آدرس واحد
 * باشد یا چند «جزء» (parts) که پشت‌سرهم دانلود و به هم چسبانده می‌شوند تا میزبان
 * بتواند فایل بزرگ را در چند بخش کوچک‌تر بفرستد. اگر نسخهٔ سرور تازه‌تر باشد، فایل
 * دانلود، هش کل آن بررسی و برای نصب به سیستم سپرده می‌شود.
 */
object AppUpdater {
    /** مسیر پیش‌فرض version.json (در تنظیمات قابل تغییر است). */
    const val DEFAULT_UPDATE_URL =
        "https://128y.ir/downloads/version.json"

    /** مسیر پشتیبان (رلهٔ releases) اگر دامنهٔ اصلی در دسترس نباشد. */
    const val FALLBACK_UPDATE_URL =
        "https://github.com/128yahyapour-byte/smartarchive-app/releases/latest/download/version.json"

    data class CheckResult(
        val upToDate: Boolean,
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sha256: String,
        val partUrls: List<String> = emptyList()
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
        @Suppress("DEPRECATION")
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
        val primary = runCatching { readManifest(context, updateUrl) }.getOrNull()
        if (updateUrl != DEFAULT_UPDATE_URL && primary != null) return primary
        // اگر دامنه خودش نسخهٔ جدیدتر را اعلام کرده، همان را بده؛ سراغ رلهٔ پشتیبان (که ممکن
        // است در ایران کند یا مسدود باشد) فقط وقتی می‌رویم که دامنه به‌روز اعلام کند.
        if (primary != null && !primary.upToDate) return primary
        val backup = runCatching { readManifest(context, FALLBACK_UPDATE_URL) }.getOrNull()
        return listOfNotNull(primary, backup).maxByOrNull { it.versionCode }
            ?: throw IOException("دریافت اطلاعات معتبر نسخه از سرور انجام نشد")
    }

    private fun readManifest(context: Context, updateUrl: String): CheckResult {
        val json = fetchText(updateUrl) ?: throw IOException("سرور در دسترس نیست")
        val root = JSONObject(json)
        val versionCode = root.optInt("versionCode", 0)
        val versionName = root.optString("versionName", "")
        val apkName = root.optString("apk", "app.apk")
        val sha256 = root.optString("sha256", "")
        val apkUrl = resolveUrl(updateUrl, apkName)
        val parts = root.optJSONArray("parts")?.let { array: JSONArray ->
            (0 until array.length())
                .mapNotNull { index ->
                    array.optString(index, "").takeIf { it.isNotBlank() }
                }
                .map { resolveUrl(updateUrl, it) }
        } ?: emptyList()
        if (versionCode <= 0 || versionName.isBlank() || !sha256.matches(Regex("[a-fA-F0-9]{64}"))) {
            throw IOException("فایل version.json نامعتبر است")
        }
        val current = currentVersionCode(context)
        return CheckResult(
            upToDate = versionCode <= current,
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = apkUrl,
            sha256 = sha256,
            partUrls = parts
        )
    }

    fun downloadApk(
        context: Context,
        urls: List<String>,
        sha256: String,
        versionCode: Int,
        onProgress: (Int) -> Unit
    ): File {
        require(urls.isNotEmpty()) { "آدرس فایل نصبی خالی است" }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "smartarchive-$versionCode.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        var copied = 0L
        var expected = 0L
        try {
            FileOutputStream(target).use { output ->
                urls.forEachIndexed { index, url ->
                    val connection = URL(url).openConnection() as HttpURLConnection
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 60_000
                    connection.instanceFollowRedirects = true
                    try {
                        if (connection.responseCode !in 200..299) {
                            throw IOException(
                                "دانلود نسخهٔ جدید انجام نشد (کد ${connection.responseCode})"
                            )
                        }
                        val total = connection.contentLengthLong
                        expected = total
                        copied = 0L
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                copied += read
                                if (expected > 0) {
                                    onProgress(((index * 100L + copied * 100 / expected) / urls.size).toInt().coerceIn(0, 99))
                                }
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                    if (expected <= 0) onProgress(((index + 1) * 100) / urls.size)
                }
                output.flush()
            }
            val actual = digest.digest().toHexString()
            if (sha256.isNotBlank() && !actual.equals(sha256, ignoreCase = true)) {
                throw IOException("بررسی هش نسخهٔ دانلودشده ناموفق بود")
            }
            onProgress(100)
            return target
        } catch (error: Exception) {
            target.delete()
            throw error
        }
    }

    fun launchInstall(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val legacy = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(legacy)
        } catch (_: Exception) {
            // برخی دستگاه‌ها ACTION_INSTALL_PACKAGE را نمی‌پذیرند؛ مسیر استاندارد ACTION_VIEW.
            val modern = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(modern)
        }
    }

    private fun fetchText(url: String): String? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 15_000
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

    /** آدرس نسبی فایل نسبت به محل version.json حل می‌شود. */
    private fun resolveUrl(baseUrl: String, fileName: String): String {
        if (fileName.startsWith("http://") || fileName.startsWith("https://")) return fileName
        val base = baseUrl.substringBeforeLast('/')
        return "$base/$fileName"
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
