package com.smartarchive.tv.processing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * پشتیبان‌گیری دوره‌ای خودکار: در هر دور فقط رسانه‌هایی که از آخرین دور جدید
 * هستند یا تغییر کرده‌اند (بر پایهٔ تاریخ و اندازه) و حساس نیستند، در یک جلسهٔ
 * تازه روی مقصد پشتیبان رونویسی و با manifest قابل بازیابی می‌شوند؛ نتیجه در
 * تاریخچهٔ پشتیبان ثبت می‌شود.
 */
class AutoBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        try {
            if (!database.autoBackupEnabled()) {
                database.activeAutoBackupSession()?.let { sessionId ->
                    abandonSession(database, sessionId)
                }
                return Result.success()
            }
            val destination = database.backupDestination()
            if (destination.isBlank()) return Result.success()

            // با اجرای دستی هم‌زمان تداخل نکن
            if (database.backupState().isActive || database.isBackupRequested()) {
                return Result.success()
            }

            val sessionId = database.activeAutoBackupSession()
                ?: startSession(database, destination) ?: return Result.success()

            val deadline = System.nanoTime() + WORK_BUDGET_NS
            while (!isStopped && System.nanoTime() < deadline) {
                if (!database.autoBackupEnabled()) break
                if (database.backupState().isActive || database.isBackupRequested()) break
                val before = database.totalChangedForSession(sessionId)
                if (before <= 0) break
                processBatch(database, sessionId, destination)
                val after = database.totalChangedForSession(sessionId)
                if (after >= before) break
            }

            if (!database.autoBackupEnabled()) {
                abandonSession(database, sessionId)
                return Result.success()
            }
            val pending = database.totalChangedForSession(sessionId)
            if (pending > 0) {
                AutoBackupScheduler.enqueueNextBatch(applicationContext)
            } else {
                finishSession(database, sessionId)
            }
        } catch (error: Exception) {
            // خطای کلی: جلسه رها می‌شود تا دور بعدی از همان‌جا ادامه دهد
        } finally {
            database.close()
        }
        return Result.success()
    }

    private fun startSession(database: ArchiveDatabase, destination: String): Long? {
        val resolver = applicationContext.contentResolver
        val root = rootTreeFolder(resolver, Uri.parse(destination))
        val backupRoot = root.findOrCreateFolder(BACKUP_ROOT_DIR)
        val folderName = "auto-${AUTO_STAMP_FORMAT.format(System.currentTimeMillis())}"
        val sessionFolder = backupRoot.createFolder(folderName)
        sessionFolder.findOrCreateFolder("media")
        val historyId = database.startBackupHistoryRun(folderName, sessionFolder.documentUri.toString())
        return database.createAutoBackupSession(folderName, sessionFolder.documentUri.toString(), historyId)
    }

    private fun processBatch(database: ArchiveDatabase, sessionId: Long, destination: String) {
        val resolver = applicationContext.contentResolver
        val sessionUri = sessionUri(database, sessionId) ?: return
        val sessionFolder = TreeFolder(resolver, Uri.parse(destination), Uri.parse(sessionUri))
        val mediaFolder = sessionFolder.findOrCreateFolder("media")
        database.nextAutoChangedBatch(sessionId, MEDIA_BATCH).forEach { entry ->
            try {
                val name = "${sha1Hex(entry.uri)}${extensionFor(entry.mimeType)}"
                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                val child = mediaFolder.writeFile(
                    entry.mimeType.ifBlank { "application/octet-stream" },
                    name
                ) { r, target ->
                    val input = r.openInputStream(Uri.parse(entry.uri))
                        ?: throw IOException("بازکردن فایل اصلی انجام نشد")
                    input.use { source ->
                        r.openOutputStream(target, "w")?.use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = source.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                copied += read
                            }
                            output.flush()
                        } ?: throw IOException("نوشتن روی درایو انجام نشد")
                    }
                    copied
                }
                val readBack = sha256Of(resolver.openInputStream(child.uri))
                val expected = digest.digest().toHex()
                if (readBack != expected) {
                    throw IOException("رونویسی این فایل ناقص ماند")
                }
                database.insertAutoBackupSessionFile(sessionId, entry, "media/$name", copied, expected)
            } catch (error: Exception) {
                database.incrementAutoBackupSessionFailed(sessionId)
                database.recordAutoBackupAttempt(sessionId, entry.uri)
            }
        }
    }

    private fun writeManifest(database: ArchiveDatabase, sessionFolder: TreeFolder, sessionId: Long) {
        val files = database.allAutoBackupSessionFiles(sessionId)
        val json = buildString {
            append("{")
            append("\"app\":\"smart-archive-tv\",\"version\":1,")
            append("\"created_ms\":${System.currentTimeMillis()},")
            append("\"counts\":{\"media\":${files.size},\"thumbnails\":0},")
            append("\"verify\":{\"checked\":${files.size},\"ok\":${files.size},\"failed\":0},")
            append("\"media\":[")
            files.forEachIndexed { index, file ->
                if (index > 0) append(",")
                append(
                    """{"name":${jsonString(file.fileName)},"uri":"","mime":${jsonString(file.mimeType)},"path":${jsonString(file.path)},"size_bytes":${file.sizeBytes},"sha256":${jsonString(file.sha256)}}"""
                )
            }
            append("],")
            append("\"thumbnails\":[],")
            append("\"catalog\":[]")
            append("}")
        }
        val bytes = json.toByteArray(Charsets.UTF_8)
        sessionFolder.writeFile("application/json", "manifest.json") { resolver, target ->
            resolver.openOutputStream(target, "w")?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: throw IOException("نوشتن فهرست جلسه انجام نشد")
            bytes.size.toLong()
        }
    }

    private fun finishSession(database: ArchiveDatabase, sessionId: Long) {
        persistManifest(database, sessionId)
        val historyId = sessionHistoryId(database, sessionId)
        val mediaCount = database.autoBackupSessionFileCount(sessionId)
        val failedCount = database.autoBackupSessionFailedCount(sessionId)
        database.finishAutoBackupSession(sessionId, historyId, mediaCount, mediaCount, failedCount)
        if (mediaCount > 0) database.setLastVerifyAtMs(System.currentTimeMillis())
    }

    private fun abandonSession(database: ArchiveDatabase, sessionId: Long) {
        persistManifest(database, sessionId)
        val historyId = sessionHistoryId(database, sessionId)
        val mediaCount = database.autoBackupSessionFileCount(sessionId)
        val failedCount = database.autoBackupSessionFailedCount(sessionId)
        database.finishAutoBackupSession(sessionId, historyId, mediaCount, mediaCount, failedCount)
    }

    private fun persistManifest(database: ArchiveDatabase, sessionId: Long) {
        val destination = database.backupDestination()
        val sessionUri = sessionUri(database, sessionId)
        if (destination.isBlank() || sessionUri.isNullOrBlank()) return
        runCatching {
            val resolver = applicationContext.contentResolver
            val sessionFolder = TreeFolder(resolver, Uri.parse(destination), Uri.parse(sessionUri))
            writeManifest(database, sessionFolder, sessionId)
        }
    }

    private fun sessionUri(database: ArchiveDatabase, sessionId: Long): String? = database.activeAutoBackupSessionUri(sessionId)

    private fun sessionHistoryId(database: ArchiveDatabase, sessionId: Long): Long =
        database.autoBackupSessionHistoryId(sessionId)

    private fun sha256Of(stream: InputStream?): String? {
        if (stream == null) return null
        stream.use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
            return digest.digest().toHex()
        }
    }

    private fun extensionFor(mime: String): String = when {
        mime.startsWith("image/jpeg") -> ".jpg"
        mime.startsWith("image/png") -> ".png"
        mime.startsWith("image/webp") -> ".webp"
        mime.startsWith("image/gif") -> ".gif"
        mime.startsWith("image/heic") -> ".heic"
        mime.startsWith("image/") -> ".img"
        mime.startsWith("video/mp4") -> ".mp4"
        mime.startsWith("video/webm") -> ".webm"
        mime.startsWith("video/x-msvideo") -> ".avi"
        mime.startsWith("video/quicktime") -> ".mov"
        mime.startsWith("video/") -> ".vid"
        else -> ".bin"
    }

    companion object {
        const val BACKUP_ROOT_DIR = "SmartArchiveBackup"
        private const val MEDIA_BATCH = 16
        private const val WORK_BUDGET_NS = 240L * 1_000_000_000L
        private val AUTO_STAMP_FORMAT = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT)
    }
}
