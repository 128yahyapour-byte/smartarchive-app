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
            val deadline = System.nanoTime() + WORK_BUDGET_NS
            while (!isStopped && System.nanoTime() < deadline) {
                if (database.isBackupCancelRequested()) {
                    finishRun(database, cancelled = true)
                    break
                }
                val state = database.backupState()
                if (state.isActive) {
                    step(database)
                } else if (database.isBackupRequested()) {
                    database.clearBackupRequest()
                    startRun(database)
                } else {
                    break
                }
                if (database.backupState().phase !in ACTIVE_PHASES) break
            }
            val next = database.backupState()
            val keepGoing = next.isActive && !database.isBackupCancelRequested() && !isStopped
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
        val mediaTotal = database.backupSelectionCount()
        val thumbTotal = database.mediaCount()
        database.beginBackupRun(destTreeUri, mediaTotal, thumbTotal)
        prepareFolders(database)
        writeCatalog(database)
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
                writeCatalog(database)
                val pendingThumbs = database.pendingBackupQueueCount("thumb")
                database.setBackupPhase(
                    if (pendingThumbs > 0) "thumbnails" else "media",
                    if (pendingThumbs > 0) "خروجی تصویرهای بندانگشتی" else "رونویسی رسانه‌های انتخاب‌شده"
                )
            }
            "catalog" -> {
                writeCatalog(database)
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

    private fun writeCatalog(database: ArchiveDatabase) {
        database.setBackupPhase("catalog", "خروجی فهرست آرشیو و برچسب‌ها")
        val dir = backupFolder(database)
        val catalogDir = dir.findOrCreateFolder("catalog")

        val mediaSize = streamJsonFile(catalogDir, "media.json") { emit ->
            var offset = 0
            var first = true
            while (true) {
                val page = database.catalogPage(offset, CATALOG_PAGE)
                if (page.isEmpty()) break
                page.forEach { item ->
                    if (!first) emit(",")
                    first = false
                    emit(
                        """{"uri":${jsonString(item.entry.uri)},"name":${jsonString(item.entry.name)},${'"'}mime":${jsonString(item.entry.mimeType)},"date_taken":${item.entry.dateTaken},"duration_ms":${item.entry.durationMs},"size_bytes":${item.entry.sizeBytes},"width":${item.entry.width},"height":${item.entry.height},"source":${jsonString(item.entry.source)},"face_count":${item.entry.faceCount},"analyzed":${item.entry.analyzed}}"""
                    )
                }
                offset += page.size
            }
        }
        val tagsSize = streamJsonFile(catalogDir, "tags.json") { emit ->
            var offset = 0
            var first = true
            while (true) {
                val page = database.catalogPage(offset, CATALOG_PAGE)
                if (page.isEmpty()) break
                page.forEach { item ->
                    item.tags.forEach { (label, confidence) ->
                        if (!first) emit(",")
                        first = false
                        emit(
                            """{"media_uri":${jsonString(item.entry.uri)},"label":${jsonString(label)},"confidence":$confidence}"""
                        )
                    }
                }
                offset += page.size
            }
        }

        database.deleteBackupManifestKind("catalog")
        val catalogSizes = mapOf("media.json" to mediaSize, "tags.json" to tagsSize)
        catalogSizes.forEach { (name, size) ->
            val child = catalogDir.child(name) ?: throw IOException("فایل $name روی درایو نیست")
            database.insertBackupManifestItem(
                BackupManifestItem(
                    path = "catalog/$name",
                    kind = "catalog",
                    mediaUri = "",
                    fileName = name,
                    mimeType = "application/json",
                    sizeBytes = size,
                    sha256 = sha256Of(applicationContext.contentResolver.openInputStream(child.uri)) ?: "",
                    verified = false
                )
            )
        }
    }

    /**
     * فایل JSON را بدون نگه‌داشتن کل متن در حافظه، صفحه‌به‌صفحه روی درایو می‌نویسد؛
     * برای آرشیوهای چند ده هزار فایلی لازم است.
     */
    private fun streamJsonFile(dir: TreeFolder, name: String, block: ((String) -> Unit) -> Unit): Long {
        var size = 0L
        dir.writeFile("application/json", name) { resolver, target ->
            resolver.openOutputStream(target, "w")?.use { output ->
                val buffered = java.io.BufferedOutputStream(output, 64 * 1024)
                val emit: (String) -> Unit = { piece ->
                    val bytes = piece.toByteArray(Charsets.UTF_8)
                    buffered.write(bytes)
                    size += bytes.size
                }
                emit("[")
                block(emit)
                emit("]")
                buffered.flush()
            } ?: throw IOException("نوشتن $name روی درایو انجام نشد")
            0L
        }
        if (size <= 0L) {
            throw IOException("نوشتن $name ناقص ماند")
        }
        return size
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

    private var verifyFolderKey: String? = null
    private var verifyFolderFiles: Map<String, String>? = null

    private fun processVerifyBatch(database: ArchiveDatabase) {
        val dir = backupFolder(database)
        val resolver = applicationContext.contentResolver
        database.nextBackupVerifyBatch(VERIFY_BATCH).forEach { item ->
            val ok = try {
                val uri = resolveBackupFileUri(dir, item.path)
                if (uri == null) {
                    false
                } else {
                    val digest = sha256AndSizeOf(resolver.openInputStream(uri))
                    digest != null && digest.first == item.sizeBytes && digest.second == item.sha256
                }
            } catch (_: Exception) {
                false
            }
            database.markBackupVerified(item.path, ok)
        }
    }

    /** مسیر نسبی manifest (مثل media/name.jpg) را از ریشهٔ جلسهٔ پشتیبان بازمی‌کند. */
    private fun resolveBackupFileUri(root: TreeFolder, path: String): android.net.Uri? {
        val segments = path.split('/').filter { it.isNotBlank() && it != "." && it != ".." }
        if (segments.isEmpty()) return null
        val directorySegments = segments.dropLast(1)
        var folder = root
        for (segment in directorySegments) {
            val child = folder.child(segment) ?: return null
            if (child.mimeType != android.provider.DocumentsContract.Document.MIME_TYPE_DIR) return null
            folder = TreeFolder(folder.resolver, root.treeUri, child.uri)
        }
        val directoryKey = folder.documentUri.toString()
        if (verifyFolderKey != directoryKey) {
            verifyFolderKey = directoryKey
            verifyFolderFiles = folder.childFileUrisByName()
        }
        return verifyFolderFiles?.get(segments.last())?.let { android.net.Uri.parse(it) }
    }

    private fun sha256AndSizeOf(stream: InputStream?): Pair<Long, String>? {
        if (stream == null) return null
        stream.use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                size += read
            }
            return size to digest.digest().toHex()
        }
    }

    private fun writeManifest(database: ArchiveDatabase) {
        val dir = backupFolder(database)
        val state = database.backupState()
        streamJsonFile(dir, "manifest.json") { emit ->
            emit("{\"app\":\"smart-archive-tv\",\"version\":1,")
            emit("\"created_ms\":${System.currentTimeMillis()},")
            emit("\"counts\":{\"media\":${database.backupManifestCount("media")},\"thumbnails\":${database.backupManifestCount("thumb")}},")
            emit("\"verify\":{\"checked\":${state.verifiedFiles + state.failedFiles},\"ok\":${state.verifiedFiles},\"failed\":${state.failedFiles}},")
            emitSection(database, emit, "media", "media") { item ->
                """{"name":${jsonString(item.fileName)},"uri":${jsonString(item.mediaUri)},"mime":${jsonString(item.mimeType)},"path":${jsonString(item.path)},"size_bytes":${item.sizeBytes},"sha256":${jsonString(item.sha256)}}"""
            }
            emit(",")
            emitSection(database, emit, "thumbnails", "thumb") { item ->
                """{"uri":${jsonString(item.mediaUri)},"path":${jsonString(item.path)},"size_bytes":${item.sizeBytes},"sha256":${jsonString(item.sha256)}}"""
            }
            emit(",")
            emitSection(database, emit, "catalog", "catalog") { item ->
                """{"path":${jsonString(item.path)},"size_bytes":${item.sizeBytes},"sha256":${jsonString(item.sha256)}}"""
            }
        }
    }

    private fun emitSection(
        database: ArchiveDatabase,
        emit: (String) -> Unit,
        fieldName: String,
        kind: String,
        toJson: (BackupManifestItem) -> String
    ) {
        emit("\"$fieldName\":[")
        var offset = 0
        var first = true
        while (true) {
            val page = database.backupManifestPage(kind, offset, MANIFEST_PAGE)
            if (page.isEmpty()) break
            page.forEach { item ->
                if (!first) emit(",")
                first = false
                emit(toJson(item))
            }
            offset += page.size
        }
        emit("]")
    }

    private fun finishRun(database: ArchiveDatabase, cancelled: Boolean) {
        val state = database.backupState()
        database.finishBackupRun(cancelled, "")
        if (!cancelled && state.verifiedFiles > 0) {
            database.setLastVerifyAtMs(System.currentTimeMillis())
        }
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
        private const val CATALOG_PAGE = 200
        private const val MANIFEST_PAGE = 300
        private const val WORK_BUDGET_NS = 240L * 1_000_000_000L
        private val ACTIVE_PHASES = setOf("preparing", "catalog", "thumbnails", "media", "verify")
    }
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
