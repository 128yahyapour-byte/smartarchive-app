package com.smartarchive.tv.processing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.smartarchive.tv.data.BackupVerificationIssue
import com.smartarchive.tv.data.BackupVerificationProgress
import com.smartarchive.tv.data.RestoreItem
import com.smartarchive.tv.data.RestoreManifest
import com.smartarchive.tv.data.RestoreProgress
import com.smartarchive.tv.data.RestoreResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest

object BackupRestore {
    private data class ManifestFileToVerify(
        val path: String,
        val sizeBytes: Long?,
        val sha256: String?
    )

    fun readManifest(context: Context, backupTreeUri: Uri): RestoreManifest {
        val resolver = context.contentResolver
        val root = rootTreeFolder(resolver, backupTreeUri)
        val manifest = root.child("manifest.json")
            ?: throw IOException("در این پوشه فایل manifest.json پیدا نشد")
        val json = resolver.openInputStream(manifest.uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        } ?: throw IOException("خواندن manifest.json انجام نشد")

        val rootObject = JSONObject(json)
        val version = rootObject.optInt("version", 0)
        if (version < 1) throw IOException("این پوشه نسخهٔ پشتیبان شناخته‌شده‌ای نیست")
        val media = rootObject.optJSONArray("media") ?: JSONArray()
        val items = mutableListOf<RestoreItem>()
        for (index in 0 until media.length()) {
            val item = media.optJSONObject(index) ?: continue
            val name = item.optString("name", "")
            val path = item.optString("path", "")
            if (name.isBlank() || path.isBlank()) continue
            items.add(
                RestoreItem(
                    fileName = name,
                    mediaUri = item.optString("uri", ""),
                    mimeType = item.optString("mime", "application/octet-stream"),
                    path = path,
                    sizeBytes = item.optLong("size_bytes", 0L),
                    sha256 = item.optString("sha256", "")
                )
            )
        }
        return RestoreManifest(
            dirUri = backupTreeUri.toString(),
            createdMs = rootObject.optLong("created_ms", 0L),
            items = items
        )
    }

    fun verifyBackup(
        context: Context,
        backupTreeUri: Uri,
        onProgress: (BackupVerificationProgress) -> Unit
    ): BackupVerificationProgress {
        val resolver = context.contentResolver
        val root = rootTreeFolder(resolver, backupTreeUri)
        val manifest = root.child("manifest.json")
            ?: throw IOException("در این پوشه فایل manifest.json پیدا نشد")
        val json = resolver.openInputStream(manifest.uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        } ?: throw IOException("خواندن manifest.json انجام نشد")
        val manifestObject = JSONObject(json)
        if (manifestObject.optInt("version", 0) < 1) {
            throw IOException("این پوشه نسخهٔ پشتیبان شناخته‌شده‌ای نیست")
        }
        val sections = listOf("media", "thumbnails", "catalog")
        if (sections.none { manifestObject.has(it) }) {
            throw IOException("فهرست فایل‌های نسخهٔ پشتیبان در manifest پیدا نشد")
        }
        val files = buildList {
            sections.forEach { section ->
                if (!manifestObject.has(section)) return@forEach
                val items = manifestObject.optJSONArray(section)
                    ?: throw IOException("بخش $section در manifest معتبر نیست")
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index)
                    if (item == null) {
                        add(ManifestFileToVerify("$section[$index]", null, null))
                    } else {
                        val path = item.optString("path", "")
                        val size = if (item.has("size_bytes") && !item.isNull("size_bytes")) {
                            item.optLong("size_bytes", -1L).takeIf { it >= 0L }
                        } else null
                        val sha256 = item.optString("sha256", "").takeIf { it.isNotBlank() }
                        add(ManifestFileToVerify(path, size, sha256))
                    }
                }
            }
        }

        var healthy = 0
        var corrupted = 0
        var checked = 0
        val issues = mutableListOf<BackupVerificationIssue>()
        var publishedIssues: List<BackupVerificationIssue> = emptyList()
        onProgress(BackupVerificationProgress(total = files.size, isRunning = true))

        files.forEachIndexed { index, item ->
            onProgress(
                BackupVerificationProgress(
                    total = files.size,
                    checked = checked,
                    healthy = healthy,
                    corrupted = corrupted,
                    currentPath = item.path.ifBlank { "فایل ${index + 1}" },
                    issues = publishedIssues,
                    isRunning = true
                )
            )
            val path = item.path
            val reasons = mutableListOf<String>()
            val segments = path.split('/')
            val validPath = path.isNotBlank() && !path.startsWith('/') &&
                segments.none { it.isBlank() || it == "." || it == ".." }
            if (!validPath) {
                reasons.add("مسیر معتبر در manifest ثبت نشده")
            } else {
                try {
                    val file = resolveManifestFile(resolver, root, segments)
                    if (file == null) {
                        reasons.add("فایل مفقود است")
                    } else {
                        val actual = digestFile(resolver, file.uri)
                        if (item.sizeBytes == null) {
                            reasons.add("اندازه در manifest ثبت نشده")
                        } else if (actual.first != item.sizeBytes) {
                            reasons.add("اندازه ناسازگار است؛ manifest: ${item.sizeBytes}، فایل: ${actual.first} بایت")
                        }
                        val expectedHash = item.sha256
                        if (expectedHash == null || expectedHash.length != 64 ||
                            !expectedHash.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }
                        ) {
                            reasons.add("SHA-256 معتبر در manifest ثبت نشده")
                        } else if (!actual.second.equals(expectedHash, ignoreCase = true)) {
                            reasons.add("SHA-256 ناسازگار است")
                        }
                    }
                } catch (error: Exception) {
                    reasons.add("بررسی فایل انجام نشد: ${error.message ?: "خطای دسترسی"}")
                }
            }
            checked++
            if (reasons.isEmpty()) {
                healthy++
            } else {
                corrupted++
                issues.add(
                    BackupVerificationIssue(
                        path = path.ifBlank { "فایل ${index + 1}" },
                        reason = reasons.joinToString("؛ ")
                    )
                )
            }
            if (checked % 10 == 0 || checked == files.size) {
                publishedIssues = issues.toList()
                onProgress(
                    BackupVerificationProgress(
                        total = files.size,
                        checked = checked,
                        healthy = healthy,
                        corrupted = corrupted,
                        currentPath = item.path.ifBlank { "فایل ${index + 1}" },
                        issues = publishedIssues,
                        isRunning = true
                    )
                )
            }
        }
        return BackupVerificationProgress(
            total = files.size,
            checked = checked,
            healthy = healthy,
            corrupted = corrupted,
            issues = issues.toList(),
            isRunning = false
        ).also(onProgress)
    }

    private fun resolveManifestFile(
        resolver: android.content.ContentResolver,
        root: TreeFolder,
        segments: List<String>
    ): TreeChild? {
        if (segments.isEmpty()) return null
        var folder = root
        segments.dropLast(1).forEach { segment ->
            val child = folder.child(segment) ?: return null
            if (child.mimeType != DocumentsContract.Document.MIME_TYPE_DIR) return null
            folder = TreeFolder(resolver, root.treeUri, child.uri)
        }
        return folder.child(segments.last())?.takeIf {
            it.mimeType != DocumentsContract.Document.MIME_TYPE_DIR
        }
    }

    private fun digestFile(resolver: android.content.ContentResolver, uri: Uri): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = resolver.openInputStream(uri) ?: throw IOException("بازکردن فایل انجام نشد")
        var size = 0L
        input.use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
                size += read
            }
        }
        return size to digest.digest().toHex()
    }

    fun restore(
        context: Context,
        backupTreeUri: Uri,
        destinationTreeUri: Uri,
        items: List<RestoreItem>,
        onProgress: (RestoreProgress) -> Unit
    ): RestoreResult {
        val resolver = context.contentResolver
        val backupRoot = rootTreeFolder(resolver, backupTreeUri)
        val destination = rootTreeFolder(resolver, destinationTreeUri)
        val destinationNames = destination.children().mapTo(mutableSetOf()) { it.name }

        var restored = 0
        var skipped = 0
        var failed = 0
        items.forEachIndexed { index, item ->
            val progress = RestoreProgress(
                total = items.size,
                done = index,
                currentLabel = item.fileName,
                restored = restored,
                skipped = skipped,
                failed = failed
            )
            onProgress(progress)

            if (item.fileName in destinationNames) {
                // A file with this name already exists: never overwrite it.
                skipped++
                return@forEachIndexed
            }
            try {
                val segments = item.path.split('/')
                val sourceFolderName = segments.dropLast(1).lastOrNull() ?: ""
                val sourceName = segments.last()
                val sourceFolder = backupRoot.findOrCreateFolder(sourceFolderName)
                val source = sourceFolder.child(sourceName)
                    ?: throw IOException("فایل در نسخهٔ پشتیبان پیدا نشد")
                val digest = MessageDigest.getInstance("SHA-256")
                val writtenName = destination.writeFile(
                    item.mimeType.ifBlank { "application/octet-stream" },
                    item.fileName,
                    replaceExisting = false
                ) { r, target ->
                    val input = r.openInputStream(source.uri)
                        ?: throw IOException("بازکردن فایل پشتیبان انجام نشد")
                    input.use { stream ->
                        r.openOutputStream(target, "w")?.use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = stream.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                            }
                            output.flush()
                        } ?: throw IOException("نوشتن در مقصد بازیابی انجام نشد")
                    }
                    0L
                }
                val writtenDigest = digest.digest().toHex()
                if (item.sha256.isNotBlank() && writtenDigest != item.sha256) {
                    runCatching {
                        DocumentsContract.deleteDocument(resolver, writtenName.uri)
                    }
                    throw IOException("بازیابی این فایل ناقص ماند و حذف شد")
                }
                destinationNames.add(item.fileName)
                restored++
            } catch (error: Exception) {
                failed++
            }
        }
        onProgress(
            RestoreProgress(
                total = items.size,
                done = items.size,
                currentLabel = "",
                restored = restored,
                skipped = skipped,
                failed = failed
            )
        )
        return RestoreResult(restored = restored, skipped = skipped, failed = failed)
    }
}
