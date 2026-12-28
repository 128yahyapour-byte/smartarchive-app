package com.smartarchive.tv.processing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.DuplicateCleanupEligibility
import com.smartarchive.tv.data.DuplicateCleanupFile
import com.smartarchive.tv.data.DuplicateCleanupPlan
import com.smartarchive.tv.data.DuplicateCleanupResult
import com.smartarchive.tv.data.MediaEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CancellationException

object DuplicateCleanup {
    fun checkEligibility(context: Context, entry: MediaEntry): DuplicateCleanupEligibility = try {
        ensureDeletableDocument(context, Uri.parse(entry.uri), entry.name)
        DuplicateCleanupEligibility(canDelete = true)
    } catch (error: Exception) {
        DuplicateCleanupEligibility(
            canDelete = false,
            reason = error.message ?: "امکان حذف امن این فایل بررسی نشد"
        )
    }

    fun prepareBackup(
        context: Context,
        database: ArchiveDatabase,
        selectedEntries: List<MediaEntry>,
        destinationTreeUri: Uri,
        onProgress: (Int, Int, String) -> Unit
    ): DuplicateCleanupPlan {
        val entries = selectedEntries.distinctBy { it.uri }
        if (entries.isEmpty()) throw IOException("ابتدا فایل‌های زائد را در گروه‌ها انتخاب کن")

        val currentEntries = entries.map { selected ->
            database.mediaByUri(selected.uri) ?: throw IOException("${selected.name} دیگر در آرشیو موجود نیست")
        }
        currentEntries.forEach { ensureDeletableDocument(context, Uri.parse(it.uri), it.name) }

        val resolver = context.contentResolver
        val root = rootTreeFolder(resolver, destinationTreeUri)
        val backupRoot = root.findOrCreateFolder(BackupWorker.BACKUP_ROOT_DIR)
        val folderName = "duplicate-cleanup-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}"
        val sessionFolder = backupRoot.createFolder(folderName)
        val createdFolders = mutableListOf(sessionFolder.documentUri)
        val createdFiles = mutableListOf<Uri>()
        try {
            val mediaFolder = sessionFolder.createFolder("media")
            createdFolders.add(mediaFolder.documentUri)
            val backedUp = currentEntries.mapIndexed { index, entry ->
                onProgress(index, currentEntries.size, entry.name)
                val backupName = backupName(index, entry.name)
                val backupUri = DocumentsContract.createDocument(
                    resolver,
                    mediaFolder.documentUri,
                    entry.mimeType.ifBlank { "application/octet-stream" },
                    backupName
                ) ?: throw IOException("ساخت نسخهٔ پشتیبان برای ${entry.name} انجام نشد")
                createdFiles.add(backupUri)

                val copied = copyAndDigest(resolver, Uri.parse(entry.uri), backupUri, entry.name)
                val verified = digestAndSize(resolver.openInputStream(backupUri), entry.name)
                if (copied != verified) throw IOException("بررسی نسخهٔ پشتیبان ${entry.name} ناموفق بود")

                onProgress(index + 1, currentEntries.size, entry.name)
                DuplicateCleanupFile(
                    mediaUri = entry.uri,
                    name = entry.name,
                    mimeType = entry.mimeType.ifBlank { "application/octet-stream" },
                    sizeBytes = copied.first,
                    backupUri = backupUri.toString(),
                    backupPath = "media/$backupName",
                    sha256 = copied.second
                )
            }

            val manifestBytes = createManifest(backedUp).toByteArray(Charsets.UTF_8)
            val manifestUri = DocumentsContract.createDocument(
                resolver,
                sessionFolder.documentUri,
                "application/json",
                "manifest.json"
            ) ?: throw IOException("ساخت فهرست نسخهٔ پشتیبان انجام نشد")
            createdFiles.add(manifestUri)
            resolver.openOutputStream(manifestUri, "w")?.use { output ->
                output.write(manifestBytes)
                output.flush()
            } ?: throw IOException("نوشتن فهرست نسخهٔ پشتیبان انجام نشد")
            val verifiedManifest = resolver.openInputStream(manifestUri)?.use { it.readBytes() }
                ?: throw IOException("خواندن فهرست نسخهٔ پشتیبان انجام نشد")
            if (!verifiedManifest.contentEquals(manifestBytes)) {
                throw IOException("بررسی فهرست نسخهٔ پشتیبان ناموفق بود")
            }

            return DuplicateCleanupPlan(
                backupFolderName = folderName,
                backupFolderUri = sessionFolder.documentUri.toString(),
                files = backedUp
            )
        } catch (error: Exception) {
            createdFiles.asReversed().forEach { uri ->
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            }
            createdFolders.asReversed().forEach { uri ->
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            }
            throw error
        }
    }

    fun deleteAfterConfirmation(
        context: Context,
        database: ArchiveDatabase,
        plan: DuplicateCleanupPlan,
        onProgress: (Int, Int, String) -> Unit,
        onFileStatus: ((file: DuplicateCleanupFile, status: String, error: String) -> Unit)? = null
    ): DuplicateCleanupResult {
        if (plan.files.isEmpty()) throw IOException("نسخهٔ پشتیبان حاوی فایلی نیست")
        val resolver = context.contentResolver
        var deletedCount = 0
        var failedCount = 0
        var freedBytes = 0L
        val errors = mutableListOf<String>()

        plan.files.forEachIndexed { index, file ->
            onProgress(index, plan.files.size, file.name)
            try {
                val sourceUri = Uri.parse(file.mediaUri)
                ensureDeletableDocument(context, sourceUri, file.name)
                val sourceDigest = digestAndSize(resolver.openInputStream(sourceUri), file.name)
                val backupDigest = digestAndSize(resolver.openInputStream(Uri.parse(file.backupUri)), file.name)
                if (sourceDigest != backupDigest || sourceDigest.first != file.sizeBytes || sourceDigest.second != file.sha256) {
                    throw IOException("فایل اصلی پس از پشتیبان‌گیری تغییر کرده یا نسخهٔ پشتیبان ناسازگار است")
                }
                if (!DocumentsContract.deleteDocument(resolver, sourceUri)) {
                    throw IOException("ارائه‌دهندهٔ فایل حذف را تأیید نکرد")
                }
                database.removeMediaEntry(file.mediaUri)
                deletedCount++
                freedBytes += file.sizeBytes
                onFileStatus?.invoke(file, "deleted", "")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failedCount++
                errors.add("${file.name}: ${error.message ?: "حذف انجام نشد"}")
                onFileStatus?.invoke(file, "failed", error.message ?: "حذف انجام نشد")
            } finally {
                onProgress(index + 1, plan.files.size, file.name)
            }
        }

        return DuplicateCleanupResult(
            deletedCount = deletedCount,
            failedCount = failedCount,
            freedBytes = freedBytes,
            errors = errors
        )
    }

    private fun ensureDeletableDocument(context: Context, uri: Uri, name: String) {
        if (!DocumentsContract.isDocumentUri(context, uri)) {
            throw IOException("این URI سند SAF نیست و از این مسیر قابل حذف نیست")
        }
        val hasWriteGrant = context.contentResolver.persistedUriPermissions.any { permission ->
            if (!permission.isWritePermission || permission.uri.scheme != uri.scheme || permission.uri.authority != uri.authority) {
                false
            } else {
                val grantedPath = permission.uri.pathSegments
                val documentPath = uri.pathSegments
                grantedPath.size >= 2 && grantedPath[0] == "tree" &&
                    documentPath.size >= 4 && documentPath[0] == "tree" &&
                    documentPath[1] == grantedPath[1] && documentPath[2] == "document"
            }
        }
        if (!hasWriteGrant) {
            throw IOException("دسترسی نوشتن پایدار برای منبع ثبت نشده است؛ پوشه را دوباره انتخاب کن تا دسترسی نوشتن ثبت شود")
        }
        val flags = context.contentResolver.query(
            uri,
            arrayOf(Document.COLUMN_FLAGS),
            null,
            null,
            null
        )?.use { cursor ->
            val flagsColumn = cursor.getColumnIndex(Document.COLUMN_FLAGS)
            if (!cursor.moveToFirst() || flagsColumn < 0 || cursor.isNull(flagsColumn)) {
                throw IOException("ارائه‌دهنده وضعیت حذف این فایل را اعلام نکرد")
            }
            cursor.getInt(flagsColumn)
        } ?: throw IOException("منبع در دسترس نیست یا دسترسی آن لغو شده است")

        if ((flags and Document.FLAG_SUPPORTS_DELETE) == 0) {
            throw IOException("ارائه‌دهنده حذف این فایل را پشتیبانی نمی‌کند")
        }
    }

    private fun copyAndDigest(
        resolver: android.content.ContentResolver,
        sourceUri: Uri,
        destinationUri: Uri,
        name: String
    ): Pair<Long, String> {
        val source = resolver.openInputStream(sourceUri)
            ?: throw IOException("بازکردن فایل اصلی $name انجام نشد")
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        source.use { inputStream ->
            val destination = resolver.openOutputStream(destinationUri, "w")
                ?: throw IOException("نوشتن نسخهٔ پشتیبان $name انجام نشد")
            destination.use { outputStream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = inputStream.read(buffer)
                    if (read < 0) break
                    outputStream.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    size += read
                }
                outputStream.flush()
            }
        }
        return size to digest.digest().toHexString()
    }

    private fun digestAndSize(input: java.io.InputStream?, name: String): Pair<Long, String> {
        val stream = input ?: throw IOException("خواندن فایل $name انجام نشد")
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        stream.use {
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
                size += read
            }
        }
        return size to digest.digest().toHexString()
    }

    private fun createManifest(files: List<DuplicateCleanupFile>): String {
        val media = JSONArray()
        files.forEach { file ->
            media.put(
                JSONObject()
                    .put("name", file.name)
                    .put("uri", file.mediaUri)
                    .put("mime", file.mimeType)
                    .put("path", file.backupPath)
                    .put("size_bytes", file.sizeBytes)
                    .put("sha256", file.sha256)
            )
        }
        return JSONObject()
            .put("app", "smart-archive-tv")
            .put("version", 1)
            .put("created_ms", System.currentTimeMillis())
            .put("counts", JSONObject().put("media", files.size).put("thumbnails", 0))
            .put("verify", JSONObject().put("checked", files.size).put("ok", files.size).put("failed", 0))
            .put("media", media)
            .put("thumbnails", JSONArray())
            .put("catalog", JSONArray())
            .toString()
    }

    private fun backupName(index: Int, originalName: String): String {
        val safeName = originalName
            .replace('/', '_')
            .replace('\\', '_')
            .trim()
            .ifBlank { "media" }
        return String.format(Locale.ROOT, "%04d-%s", index + 1, safeName)
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
