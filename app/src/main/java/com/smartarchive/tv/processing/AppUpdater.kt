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

    /**
     * همهٔ منابع معتبر نسخه را برمی‌گرداند (تازه‌ترین اول) تا اگر دانلود از یک منبع
     * انجام نشد، منبع بعدی امتحان شود. آدرس سفارشیِ تنظیمات اگر معتبر باشد به‌تنهایی
     * قابل‌اعتماد است و با منبع پشتیبان ترکیب نمی‌شود.
     */
    fun updateCandidates(context: Context, updateUrl: String): List<CheckResult> {
        val primary = runCatching { readManifest(context, updateUrl) }.getOrNull()
        val fallback = if (updateUrl != DEFAULT_UPDATE_URL && primary != null) {
            null
        } else {
            runCatching { readManifest(context, FALLBACK_UPDATE_URL) }.getOrNull()
        }
        return listOfNotNull(primary, fallback)
            .distinctBy { it.versionCode }
            .sortedByDescending { it.versionCode }
    }

    fun checkForUpdate(context: Context, updateUrl: String): CheckResult =
        updateCandidates(context, updateUrl).maxByOrNull { it.versionCode }
            ?: throw IOException("دریافت اطلاعات معتبر نسخه از سرور انجام نشد")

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
        val dir = File(context.cacheDir, "updates")
        val partsDir = File(dir, "parts-$versionCode")
        partsDir.deleteRecursively()
        partsDir.mkdirs()
        val target = File(dir, "smartarchive-$versionCode.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            // هر بخش در فایل خودش ذخیره می‌شود تا اگر وسط دانلود قطع شد، همان بخش
            // (نه کل فایل) از نو گرفته شود. هر بخش تا ۳ بار تلاش می‌شود.
            val partFiles = urls.mapIndexed { index, url ->
                val partFile = File(partsDir, "part-$index")
                var lastError: IOException? = null
                for (attempt in 1..3) {
                    try {
                        downloadToFile(url, partFile, urls.size, index, onProgress, attempt > 1)
                        lastError = null
                        break
                    } catch (error: IOException) {
                        lastError = error
                        partFile.delete()
                    }
                }
                lastError?.let { throw it }
                partFile
            }
            FileOutputStream(target).use { output ->
                partFiles.forEach { part ->
                    part.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                        }
                    }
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
        } finally {
            partsDir.deleteRecursively()
        }
    }

    private fun downloadToFile(
        url: String,
        target: File,
        totalUrls: Int,
        partIndex: Int,
        onProgress: (Int) -> Unit,
        isRetry: Boolean
    ) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 60_000
        connection.instanceFollowRedirects = true
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException(
                    "دانلود بخش ${partIndex + 1} از ${totalUrls} انجام نشد (کد ${connection.responseCode})"
                )
            }
            val total = connection.contentLengthLong
            var copied = 0L
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0) {
                            onProgress(((partIndex * 100L + copied * 100 / total) / totalUrls).toInt().coerceIn(0, 99))
                        }
                    }
                }
            }
            if (total > 0 && copied != total) {
                throw IOException("دریافت بخش ${partIndex + 1} ناقص ماند؛ دوباره تلاش می‌شود")
            }
            if (total <= 0) onProgress(((partIndex + 1) * 100) / totalUrls)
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
