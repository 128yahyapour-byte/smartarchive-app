package com.smartarchive.tv.processing

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.BackupManifestItem
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

class BackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        try {
            if (database.isBackupCancelRequested()) {
                finishRun(database, cancelled = true)
            } else {
                val state = database.backupState()
                if (state.isActive) {
                    step(database)
                } else if (database.isBackupRequested()) {
                    database.clearBackupRequest()
                    startRun(database)
                }
            }
            val next = database.backupState()
            val keepGoing = next.isActive && !database.isBackupCancelRequested()
            if (keepGoing) BackupScheduler.enqueueNextBatch(applicationContext)
        } catch (error: SecurityException) {
            database.setBackupError(error.message ?: "دسترسی به درایو پشتیبان داده نشد")
        } catch (error: IOException) {
            database.setBackupError(error.message ?: "درایو پشتیبان در دسترس نیست")
        } catch (error: Exception) {
            database.setBackupError(error.message ?: "نسخهٔ پشتیبان ادامه پیدا نکرد")
        } finally {
            database.close()
        }
        return Result.success()
    }

    private fun startRun(database: ArchiveDatabase) {
        val destTreeUri = database.backupDestination()
        if (destTreeUri.isBlank()) throw IOException("اول مقصد پشتیبان را روی درایو انتخاب کن")
        val media = allMedia(database)
        val mediaTotal = database.backupSelectionCount()
        val thumbTotal = media.size
        database.beginBackupRun(destTreeUri, mediaTotal, thumbTotal)
        prepareFolders(database)
        writeCatalog(database, media)
        val pendingThumbs = database.pendingBackupQueueCount("thumb")
        database.setBackupPhase(
            if (pendingThumbs > 0) "thumbnails" else "media",
            if (pendingThumbs > 0) "خروجی تصویرهای بندانگشتی" else "رونویسی رسانه‌های انتخاب‌شده"
        )
    }

    private fun step(database: ArchiveDatabase) {
        when (database.backupState().phase) {
            "preparing" -> {
                prepareFolders(database)
                writeCatalog(database, allMedia(database))
                val pendingThumbs = database.pendingBackupQueueCount("thumb")
                database.setBackupPhase(
                    if (pendingThumbs > 0) "thumbnails" else "media",
                    if (pendingThumbs > 0) "خروجی تصویرهای بندانگشتی" else "رونویسی رسانه‌های انتخاب‌شده"
                )
            }
            "catalog" -> {
                writeCatalog(database, allMedia(database))
                val pendingThumbs = database.pendingBackupQueueCount("thumb")
                database.setBackupPhase(
                    if (pendingThumbs > 0) "thumbnails" else "media",
                    if (pendingThumbs > 0) "خروجی تصویرهای بندانگشتی" else "رونویسی رسانه‌های انتخاب‌شده"
                )
            }
            "thumbnails" -> {
                processThumbBatch(database)
                afterFileBatch(database)
            }
            "media" -> {
                processMediaBatch(database)
                afterFileBatch(database)
            }
            "verify" -> {
                processVerifyBatch(database)
                if (database.pendingVerifyCount() == 0) {
                    writeManifest(database)
                    finishRun(database, cancelled = false)
                } else {
                    database.setBackupPhase("verify", "بررسی صحت فایل‌های پشتیبان")
                }
            }
        }
    }

    private fun afterFileBatch(database: ArchiveDatabase) {
        val pendingThumbs = database.pendingBackupQueueCount("thumb")
        val pendingMedia = database.pendingBackupQueueCount("media")
        when {
            pendingMedia > 0 -> database.setBackupPhase("media", "رونویسی رسانه‌های انتخاب‌شده")
            pendingThumbs > 0 -> database.setBackupPhase("thumbnails", "خروجی تصویرهای بندانگشتی")
            else -> {
                database.setBackupVerifyTotal(database.allBackupManifestItems().size)
                database.setBackupPhase("verify", "بررسی صحت فایل‌های پشتیبان")
            }
        }
    }

    private fun backupFolder(database: ArchiveDatabase): TreeFolder {
        val state = database.backupState()
        if (state.destTreeUri.isBlank() || state.backupDirUri.isBlank()) {
            throw IOException("مسیر نسخهٔ پشتیبان روی درایو ثبت نشده است")
        }
        return TreeFolder(
            applicationContext.contentResolver,
            Uri.parse(state.destTreeUri),
            Uri.parse(state.backupDirUri)
        )
    }

    private fun prepareFolders(database: ArchiveDatabase) {
        database.setBackupPhase("preparing", "ساخت پوشهٔ پشتیبان")
        val resolver = applicationContext.contentResolver
        val state = database.backupState()
        val root = rootTreeFolder(resolver, Uri.parse(state.destTreeUri))
        val backupRoot = root.findOrCreateFolder(BACKUP_ROOT_DIR)
        val stamp = BackupScheduler.STAMP_FORMAT.format(System.currentTimeMillis())
        val dir = backupRoot.createFolder("backup-$stamp")
        dir.findOrCreateFolder("catalog")
        dir.findOrCreateFolder("media")
        dir.findOrCreateFolder("thumbnails")
        database.setBackupDir(dir.documentUri.toString())
    }

    private fun writeCatalog(database: ArchiveDatabase, media: List<CatalogMedia>) {
        database.setBackupPhase("catalog", "خروجی فهرست آرشیو و برچسب‌ها")
        val dir = backupFolder(database)
        val catalogDir = dir.findOrCreateFolder("catalog")

        val mediaJson = buildString {
            append("[")
            media.forEachIndexed { index, item ->
                if (index > 0) append(",")
                append(
                    """{"uri":${jsonString(item.entry.uri)},"name":${jsonString(item.entry.name)},${'"'}mime":${jsonString(item.entry.mimeType)},"date_taken":${item.entry.dateTaken},"duration_ms":${item.entry.durationMs},"size_bytes":${item.entry.sizeBytes},"width":${item.entry.width},"height":${item.entry.height},"source":${jsonString(item.entry.source)},"face_count":${item.entry.faceCount},"analyzed":${item.entry.analyzed}}"""
                )
            }
            append("]")
        }
        val tagsJson = buildString {
            append("[")
            var first = true
            media.forEach { item ->
                item.tags.forEach { (label, confidence) ->
                    if (!first) append(",")
                    first = false
                    append(
                        """{"media_uri":${jsonString(item.entry.uri)},"label":${jsonString(label)},"confidence":$confidence}"""
                    )
                }
            }
            append("]")
        }

        val written = mutableMapOf<String, Pair<Long, Long>>()
        written["media.json"] = Pair(writeJson(catalogDir, "media.json", mediaJson), mediaJson.toByteArray(Charsets.UTF_8).size.toLong())
        written["tags.json"] = Pair(writeJson(catalogDir, "tags.json", tagsJson), tagsJson.toByteArray(Charsets.UTF_8).size.toLong())

        database.deleteBackupManifestKind("catalog")
        written.forEach { (name, sizes) ->
            val child = catalogDir.child(name) ?: throw IOException("فایل $name روی درایو نیست")
            database.insertBackupManifestItem(
                BackupManifestItem(
                    path = "catalog/$name",
                    kind = "catalog",
                    mediaUri = "",
                    fileName = name,
                    mimeType = "application/json",
                    sizeBytes = sizes.first,
                    sha256 = sha256Of(applicationContext.contentResolver.openInputStream(child.uri)) ?: "",
                    verified = false
                )
            )
        }
    }

    private fun writeJson(dir: TreeFolder, name: String, json: String): Long {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val child = dir.writeFile("application/json", name) { resolver, target ->
            resolver.openOutputStream(target, "w")?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: throw IOException("نوشتن $name روی درایو انجام نشد")
            bytes.size.toLong()
        }
        if (child.sizeBytes != bytes.size.toLong()) {
            throw IOException("نوشتن $name ناقص ماند")
        }
        return bytes.size.toLong()
    }

    private fun processThumbBatch(database: ArchiveDatabase) {
        val dir = backupFolder(database)
        val thumbsDir = dir.findOrCreateFolder("thumbnails")
        val resolver = applicationContext.contentResolver
        database.nextBackupQueueBatch("thumb", THUMB_BATCH).forEach { mediaUri ->
            try {
                val bitmap = runCatching {
                    resolver.loadThumbnail(Uri.parse(mediaUri), Size(512, 512), null)
                }.recoverCatching { error ->
                    if (error is IOException || error is IllegalStateException) {
                        loadFallbackThumbnail(mediaUri)
                    } else {
                        throw error
                    }
                }.getOrNull() ?: throw IOException("تصویر بندانگشتی ساخته نشد")
                val jpeg = ByteArrayOutputStream().use { buffer ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, buffer)
                    buffer.toByteArray()
                }
                bitmap.recycle()
                val name = "${sha1Hex(mediaUri)}.jpg"
                val child = thumbsDir.writeFile("image/jpeg", name) { r, target ->
                    r.openOutputStream(target, "w")?.use { output ->
                        output.write(jpeg)
                        output.flush()
                    } ?: throw IOException("نوشتن تصویر بندانگشتی انجام نشد")
                    jpeg.size.toLong()
                }
                database.insertBackupManifestItem(
                    BackupManifestItem(
                        path = "thumbnails/$name",
                        kind = "thumb",
                        mediaUri = mediaUri,
                        fileName = name,
                        mimeType = "image/jpeg",
                        sizeBytes = child.sizeBytes,
                        sha256 = sha256Of(resolver.openInputStream(child.uri)) ?: "",
                        verified = false
                    )
                )
                database.markBackupQueueDone(mediaUri, "thumb", "")
            } catch (error: Exception) {
                database.markBackupQueueDone(mediaUri, "thumb", error.message ?: "خروجی تصویر بندانگشتی انجام نشد")
            }
        }
    }

    private fun loadFallbackThumbnail(mediaUri: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(applicationContext, Uri.parse(mediaUri))
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun processMediaBatch(database: ArchiveDatabase) {
        val dir = backupFolder(database)
        val mediaDir = dir.findOrCreateFolder("media")
        val resolver = applicationContext.contentResolver
        database.nextBackupQueueBatch("media", MEDIA_BATCH).forEach { mediaUri ->
            try {
                val entry = database.mediaByUri(mediaUri)
                    ?: throw IOException("این رسانه در آرشیو ثبت نیست")
                val name = "${sha1Hex(mediaUri)}${extensionFor(entry.mimeType)}"
                val digest = MessageDigest.getInstance("SHA-256")
                var writtenSha = ""
                var writtenSize = 0L
                val child = mediaDir.writeFile(
                    entry.mimeType.ifBlank { "application/octet-stream" },
                    name
                ) { r, target ->
                    val input = r.openInputStream(Uri.parse(mediaUri))
                        ?: throw IOException("بازکردن فایل اصلی انجام نشد")
                    input.use { source ->
                        r.openOutputStream(target, "w")?.use { output ->
                            writtenSize = copyWithDigest(source, output, digest)
                        } ?: throw IOException("نوشتن روی درایو انجام نشد")
                    }
                    writtenSha = digest.digest().toHex()
                    writtenSize
                }
                val readBack = sha256Of(resolver.openInputStream(child.uri))
                if (readBack != writtenSha) {
                    throw IOException("رونویسی این فایل ناقص ماند")
                }
                database.insertBackupManifestItem(
                    BackupManifestItem(
                        path = "media/$name",
                        kind = "media",
                        mediaUri = mediaUri,
                        fileName = entry.name,
                        mimeType = entry.mimeType,
                        sizeBytes = writtenSize,
                        sha256 = writtenSha,
                        verified = false
                    )
                )
                database.markBackupQueueDone(mediaUri, "media", "")
            } catch (error: Exception) {
                database.markBackupQueueDone(mediaUri, "media", error.message ?: "رونویسی این فایل انجام نشد")
            }
        }
    }

    private fun processVerifyBatch(database: ArchiveDatabase) {
        val dir = backupFolder(database)
        val resolver = applicationContext.contentResolver
        database.nextBackupVerifyBatch(VERIFY_BATCH).forEach { item ->
            val child = dir.child(item.path.substringAfterLast('/'))
            val ok = child != null && child.sizeBytes == item.sizeBytes &&
                sha256Of(resolver.openInputStream(child.uri)) == item.sha256
            database.markBackupVerified(item.path, ok)
        }
    }

    private fun writeManifest(database: ArchiveDatabase) {
        val dir = backupFolder(database)
        val items = database.allBackupManifestItems()
        val mediaItems = items.filter { it.kind == "media" }
        val thumbItems = items.filter { it.kind == "thumb" }
        val catalogItems = items.filter { it.kind == "catalog" }
        val state = database.backupState()
        val json = buildString {
            append("{")
            append("\"app\":\"smart-archive-tv\",\"version\":1,")
            append("\"created_ms\":${System.currentTimeMillis()},")
            append("\"counts\":{\"media\":${mediaItems.size},\"thumbnails\":${thumbItems.size}},")
            append("\"verify\":{\"checked\":${state.verifiedFiles + state.failedFiles},\"ok\":${state.verifiedFiles},\"failed\":${state.failedFiles}},")
            append("\"media\":[")
            mediaItems.forEachIndexed { index, item ->
                if (index > 0) append(",")
                append(
                    """{"name":${jsonString(item.fileName)},"uri":${jsonString(item.mediaUri)},"mime":${jsonString(item.mimeType)},"path":${jsonString(item.path)},"size_bytes":${item.sizeBytes},"sha256":${jsonString(item.sha256)}}"""
                )
            }
            append("],")
            append("\"thumbnails\":[")
            thumbItems.forEachIndexed { index, item ->
                if (index > 0) append(",")
                append(
                    """{"uri":${jsonString(item.mediaUri)},"path":${jsonString(item.path)},"sha256":${jsonString(item.sha256)}}"""
                )
            }
            append("],")
            append("\"catalog\":[")
            catalogItems.forEachIndexed { index, item ->
                if (index > 0) append(",")
                append(
                    """{"path":${jsonString(item.path)},"size_bytes":${item.sizeBytes},"sha256":${jsonString(item.sha256)}}"""
                )
            }
            append("]}")
        }
        writeJson(dir, "manifest.json", json)
    }

    private fun finishRun(database: ArchiveDatabase, cancelled: Boolean) {
        database.finishBackupRun(cancelled, "")
        database.clearBackupRequest()
    }

    private fun copyWithDigest(source: InputStream, output: OutputStream, digest: MessageDigest): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = source.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            total += read
        }
        output.flush()
        return total
    }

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
        private const val MEDIA_BATCH = 3
        private const val THUMB_BATCH = 24
        private const val VERIFY_BATCH = 60
    }
}

internal class CatalogMedia(
    val entry: com.smartarchive.tv.data.MediaEntry,
    val tags: List<Pair<String, Float>>
)

private fun allMedia(database: ArchiveDatabase): List<CatalogMedia> {
    val result = mutableListOf<CatalogMedia>()
    var offset = 0
    while (true) {
        val page = database.mediaPage(offset = offset, limit = 200)
        result += page.entries.map { entry -> CatalogMedia(entry, database.tagsForMedia(entry.uri)) }
        if (!page.hasMore) break
        offset += page.entries.size
    }
    return result
}

internal fun jsonString(value: String): String = buildString {
    append('"')
    value.forEach { character ->
        when (character) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else ->
                if (character < ' ') append("\\u%04x".format(character.code)) else append(character)
        }
    }
    append('"')
}

internal fun sha1Hex(value: String): String =
    MessageDigest.getInstance("SHA-1")
        .digest(value.toByteArray(Charsets.UTF_8))
        .toHex()

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
