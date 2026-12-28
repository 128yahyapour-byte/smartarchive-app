package com.smartarchive.tv.processing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.smartarchive.tv.data.RestoreItem
import com.smartarchive.tv.data.RestoreManifest
import com.smartarchive.tv.data.RestoreProgress
import com.smartarchive.tv.data.RestoreResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest

object BackupRestore {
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
