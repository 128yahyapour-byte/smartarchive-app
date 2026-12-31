package com.smartarchive.tv.processing

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.BaseColumns
import android.provider.DocumentsContract
import android.provider.MediaStore

/** یک ریشهٔ قابل مرور در «فایل منیجر»: حافظهٔ دستگاه، درایو USB، یا پوشهٔ ثبت‌شدهٔ SAF. */
data class BrowserRoot(
    val id: String,
    val label: String,
    val kind: Kind,
    val volume: String = "",
    val treeUri: String = ""
) {
    enum class Kind { DEVICE, EXTERNAL, TREE }
}

/** یک ردیف فهرست: پوشه یا فایل، با اطلاعات نمایشی و کلید ورود/شناسایی. */
data class BrowserEntry(
    val key: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val mimeType: String,
    val uri: String,
    val path: String = ""
)

data class BrowserListing(
    val entries: List<BrowserEntry> = emptyList(),
    val truncated: Boolean = false,
    val error: String = ""
) {
    val fileCount: Int get() = entries.count { !it.isDirectory }
    val dirCount: Int get() = entries.count { it.isDirectory }
    val totalBytes: Long get() = entries.filter { !it.isDirectory }.sumOf { it.sizeBytes }
}

/**
 * مرور فقط‌خواندنی درایوها: از MediaStore برای حافظهٔ دستگاه و درایوهای USB، و از
 * DocumentsContract برای پوشه‌هایی که کاربر ثبت کرده است. هیچ فایلی جابه‌جا، تغییر یا
 * حذف نمی‌شود؛ تنها نام، اندازه، تاریخ و نوع خوانده می‌شود.
 */
object FileBrowser {
    private const val ROW_LIMIT = 12_000

    fun roots(context: Context, treeSources: List<Pair<String, String>>): List<BrowserRoot> {
        val roots = mutableListOf<BrowserRoot>()
        roots += BrowserRoot(
            id = "device",
            label = "حافظهٔ دستگاه",
            kind = BrowserRoot.Kind.DEVICE,
            volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        )
        val volumes = runCatching { MediaStore.getExternalVolumeNames(context) }.getOrDefault(emptySet())
        volumes.filter { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }
            .sorted()
            .forEach { volume ->
                roots += BrowserRoot(
                    id = "volume-$volume",
                    label = "درایو $volume",
                    kind = BrowserRoot.Kind.EXTERNAL,
                    volume = volume
                )
            }
        treeSources.forEach { (treeUri, label) ->
            roots += BrowserRoot(
                id = "tree-$treeUri",
                label = label.ifBlank { "پوشهٔ ثبت‌شده" },
                kind = BrowserRoot.Kind.TREE,
                treeUri = treeUri
            )
        }
        return roots
    }

    fun list(context: Context, root: BrowserRoot, directoryKey: String): BrowserListing = try {
        when (root.kind) {
            BrowserRoot.Kind.TREE -> listTree(context, root.treeUri, directoryKey)
            else -> listVolume(context, root.volume, directoryKey)
        }
    } catch (error: Exception) {
        BrowserListing(error = error.message ?: "خواندن این پوشه انجام نشد")
    }

    private fun listVolume(context: Context, volume: String, directoryKey: String): BrowserListing {
        val collection = MediaStore.Files.getContentUri(volume)
        val projection = arrayOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE
        )
        val current = normalizePath(directoryKey)
        val selection = if (current.isEmpty()) null else "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = if (current.isEmpty()) null else arrayOf("$current%")
        val cursor = context.contentResolver.query(
            collection,
            projection,
            selection,
            args,
            "${MediaStore.MediaColumns.RELATIVE_PATH} ASC"
        ) ?: return BrowserListing(error = "این درایو در دسترس نیست (اتصال آن را بررسی کنید)")

        val directories = LinkedHashMap<String, BrowserEntry>()
        val files = mutableListOf<BrowserEntry>()
        var read = 0
        var truncated = false
        cursor.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(BaseColumns._ID)
            val nameColumn = rows.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val pathColumn = rows.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            val sizeColumn = rows.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val modifiedColumn = rows.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val mimeColumn = rows.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)

            while (rows.moveToNext()) {
                if (read >= ROW_LIMIT) {
                    truncated = true
                    break
                }
                read++
                val relative = if (pathColumn >= 0 && !rows.isNull(pathColumn)) {
                    normalizePath(rows.getString(pathColumn) ?: "")
                } else {
                    ""
                }
                if (relative != current && !relative.startsWith(current)) continue
                if (relative == current) {
                    val id = rows.getLong(idColumn)
                    val uri = ContentUris.withAppendedId(collection, id).toString()
                    val name = rows.getString(nameColumn) ?: uri.substringAfterLast('/')
                    files += BrowserEntry(
                        key = uri,
                        name = name,
                        isDirectory = false,
                        sizeBytes = rows.longOrZero(sizeColumn),
                        modifiedMs = rows.longOrZero(modifiedColumn) * 1000L,
                        mimeType = if (mimeColumn >= 0 && !rows.isNull(mimeColumn)) {
                            rows.getString(mimeColumn) ?: ""
                        } else {
                            ""
                        },
                        uri = uri,
                        path = current + name
                    )
                } else {
                    val rest = relative.substring(current.length)
                    val segment = rest.substringBefore('/')
                    if (segment.isNotBlank()) {
                        val childKey = (current + segment).let { "$it/" }
                        directories.getOrPut(childKey) {
                            BrowserEntry(
                                key = childKey,
                                name = segment,
                                isDirectory = true,
                                sizeBytes = 0L,
                                modifiedMs = 0L,
                                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                                uri = childKey,
                                path = childKey
                            )
                        }
                    }
                }
            }
        }
        return BrowserListing(entries = directories.values.toList() + files, truncated = truncated)
    }

    private fun listTree(context: Context, treeUriString: String, directoryKey: String): BrowserListing {
        val treeUri = Uri.parse(treeUriString)
        val documentId = directoryKey.ifBlank { DocumentsContract.getTreeDocumentId(treeUri) }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: return BrowserListing(error = "این پوشه در دسترس نیست (اتصال درایو را بررسی کنید)")

        var read = 0
        var truncated = false
        val entries = mutableListOf<BrowserEntry>()
        cursor.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modifiedColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (rows.moveToNext()) {
                if (read >= ROW_LIMIT) {
                    truncated = true
                    break
                }
                read++
                val id = rows.getString(idColumn) ?: continue
                val mime = rows.getString(mimeColumn) ?: "application/octet-stream"
                entries += BrowserEntry(
                    key = id,
                    name = rows.getString(nameColumn) ?: id.substringAfterLast('/'),
                    isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    sizeBytes = rows.longOrZero(sizeColumn),
                    modifiedMs = rows.longOrZero(modifiedColumn),
                    mimeType = mime,
                    uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString()
                )
            }
        }
        return BrowserListing(entries = entries, truncated = truncated)
    }

    private fun normalizePath(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "/") return ""
        var value = trimmed.removePrefix("/")
        if (!value.endsWith("/")) value += "/"
        return value
    }

    private fun android.database.Cursor.longOrZero(column: Int): Long =
        if (column >= 0 && !isNull(column)) getLong(column) else 0L
}
