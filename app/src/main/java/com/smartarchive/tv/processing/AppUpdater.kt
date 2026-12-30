package com.smartarchive.tv.processing

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.smartarchive.tv.data.ArchiveDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * به‌روزرسانی خودکار نرم‌افزار: فایل version.json و تمام اجزای APK فقط از HTTPS
 * دریافت می‌شوند. هش SHA-256 برای تشخیص خرابی دانلود بررسی می‌شود و امضای نصب
 * نیز توسط Android Package Manager اعتبارسنجی خواهد شد.
 */
object AppUpdater {
    const val DEFAULT_UPDATE_URL =
        "https://128y.ir/downloads/version.json"

    const val FALLBACK_UPDATE_URL =
        "https://github.com/128yahyapour-byte/smartarchive-app/releases/latest/download/version.json"

    private const val MAX_MANIFEST_BYTES = 1024L * 1024L
    private const val MAX_APK_BYTES = 512L * 1024L * 1024L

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
        if (apkName.isBlank()) throw IOException("آدرس فایل نصب خالی است")

        val apkUrl = resolveUrl(updateUrl, apkName)
        val parts = root.optJSONArray("parts")?.let { array: JSONArray ->
            (0 until array.length())
                .mapNotNull { index ->
                    array.optString(index, "").takeIf { it.isNotBlank() }
                }
                .map { resolveUrl(updateUrl, it) }
        } ?: emptyList()

        if (versionCode <= 0 || versionName.isBlank() ||
            !sha256.matches(Regex("[a-fA-F0-9]{64}"))
        ) {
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
        var totalCopied = 0L

        try {
            FileOutputStream(target).use { output ->
                urls.forEachIndexed { index, url ->
                    val connection = openHttpsConnection(url)
                    var copied = 0L
                    var expectedLength = -1L
                    try {
                        val responseCode = connection.responseCode
                        if (!connection.url.protocol.equals("https", ignoreCase = true)) {
                            throw IOException("تغییر مسیر ناامن برای دانلود نسخه رد شد")
                        }
                        if (responseCode !in 200..299) {
                            throw IOException(
                                "دانلود نسخهٔ جدید انجام نشد (کد $responseCode)"
                            )
                        }
                        expectedLength = connection.contentLengthLong
                        if (expectedLength > MAX_APK_BYTES || totalCopied + expectedLength > MAX_APK_BYTES) {
                            throw IOException("حجم فایل نصب از حد مجاز بیشتر است")
                        }

                        connection.inputStream.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read == 0) continue
                                totalCopied += read
                                if (totalCopied > MAX_APK_BYTES) {
                                    throw IOException("حجم فایل نصب از حد مجاز بیشتر است")
                                }
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                copied += read
                                if (expectedLength > 0) {
                                    onProgress(
                                        ((index * 100L + copied * 100 / expectedLength) / urls.size)
                                            .toInt().coerceIn(0, 99)
                                    )
                                }
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                    if (copied == 0L) throw IOException("بخش دانلودشده خالی است")
                    if (expectedLength > 0 && copied != expectedLength) {
                        throw IOException("دانلود فایل کامل نشده است")
                    }
                    if (expectedLength <= 0) {
                        onProgress(((index + 1) * 100) / urls.size)
                    }
                }
                output.flush()
            }

            val actual = digest.digest().toHexString()
            if (!actual.equals(sha256, ignoreCase = true)) {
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
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun fetchText(url: String): String? = try {
        val connection = openHttpsConnection(url)
        try {
            val responseCode = connection.responseCode
            if (!connection.url.protocol.equals("https", ignoreCase = true)) {
                throw IOException("تغییر مسیر ناامن برای دریافت اطلاعات نسخه رد شد")
            }
            if (responseCode !in 200..299) {
                null
            } else {
                connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        total += read
                        if (total > MAX_MANIFEST_BYTES) {
                            throw IOException("فایل اطلاعات نسخه بیش از حد بزرگ است")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.toString(Charsets.UTF_8.name())
                }
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: Exception) {
        null
    }

    private fun openHttpsConnection(rawUrl: String): HttpsURLConnection {
        val uri = try {
            URI(rawUrl)
        } catch (error: Exception) {
            throw IOException("آدرس به‌روزرسانی معتبر نیست", error)
        }
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            uri.host.isNullOrBlank() || uri.userInfo != null
        ) {
            throw IOException("برای دریافت به‌روزرسانی فقط آدرس HTTPS معتبر پذیرفته می‌شود")
        }
        val connection = uri.toURL().openConnection() as? HttpsURLConnection
            ?: throw IOException("اتصال امن HTTPS برقرار نشد")
        connection.connectTimeout = 15_000
        connection.readTimeout = 60_000
        connection.instanceFollowRedirects = true
        return connection
    }

    /** آدرس نسبی فایل نسبت به محل version.json حل می‌شود و باید HTTPS بماند. */
    private fun resolveUrl(baseUrl: String, fileName: String): String {
        val resolved = try {
            URI(baseUrl).resolve(fileName).normalize()
        } catch (error: Exception) {
            throw IOException("آدرس فایل به‌روزرسانی معتبر نیست", error)
        }
        if (!resolved.scheme.equals("https", ignoreCase = true) ||
            resolved.host.isNullOrBlank() || resolved.userInfo != null
        ) {
            throw IOException("آدرس فایل به‌روزرسانی باید HTTPS باشد")
        }
        return resolved.toASCIIString()
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
