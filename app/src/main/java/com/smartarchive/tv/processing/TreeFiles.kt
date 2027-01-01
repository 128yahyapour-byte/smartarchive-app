package com.smartarchive.tv.processing

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

data class TreeChild(
    val uri: Uri,
    val documentId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long
)

class TreeFolder(
    val resolver: ContentResolver,
    val treeUri: Uri,
    val documentUri: Uri
) {
    private val documentId: String = DocumentsContract.getDocumentId(documentUri)

    fun children(): List<TreeChild> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            return buildList {
                while (rows.moveToNext()) {
                    val id = rows.getString(idColumn) ?: continue
                    add(
                        TreeChild(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                            documentId = id,
                            name = rows.getString(nameColumn) ?: "",
                            mimeType = rows.getString(mimeColumn) ?: "",
                            sizeBytes = if (sizeColumn >= 0 && !rows.isNull(sizeColumn)) rows.getLong(sizeColumn) else 0L
                        )
                    )
                }
            }
        } ?: throw IOException("مسیر انتخاب‌شده در دسترس نیست")
    }

    fun child(name: String): TreeChild? = children().firstOrNull { it.name == name }

    /** نقشهٔ سبک نام → URI فقط برای فایل‌های یک پوشه؛ برای بررسی دسته‌های بزرگ manifest. */
    fun childFileUrisByName(): Map<String, String> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { rows ->
            val nameColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val idColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val mimeColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val result = HashMap<String, String>(maxOf(16, rows.count))
            while (rows.moveToNext()) {
                val name = rows.getString(nameColumn) ?: continue
                val id = rows.getString(idColumn) ?: continue
                val mime = rows.getString(mimeColumn) ?: ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                result[name] = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString()
            }
            return result
        } ?: throw IOException("مسیر انتخاب‌شده در دسترس نیست")
    }

    fun createFolder(name: String): TreeFolder {
        val created = DocumentsContract.createDocument(
            resolver,
            documentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            name
        ) ?: throw IOException("ساخت پوشهٔ $name انجام نشد")
        return TreeFolder(resolver, treeUri, created)
    }

    fun findOrCreateFolder(name: String): TreeFolder {
        val existing = child(name)
        return if (existing != null && existing.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
            TreeFolder(resolver, treeUri, existing.uri)
        } else {
            createFolder(name)
        }
    }

    fun delete(child: TreeChild) {
        DocumentsContract.deleteDocument(resolver, child.uri)
    }

    fun writeFile(mime: String, name: String, replaceExisting: Boolean = true, block: (ContentResolver, Uri) -> Long): TreeChild {
        if (replaceExisting) {
            child(name)?.let { existing ->
                if (existing.mimeType != DocumentsContract.Document.MIME_TYPE_DIR) delete(existing)
            }
        }
        val created = DocumentsContract.createDocument(resolver, documentUri, mime, name)
            ?: throw IOException("ساخت فایل $name انجام نشد")
        val size = block(resolver, created)
        val documentId = DocumentsContract.getDocumentId(created)
        return TreeChild(
            uri = created,
            documentId = documentId,
            name = name,
            mimeType = mime,
            sizeBytes = size
        )
    }
}

fun rootTreeFolder(resolver: ContentResolver, treeUri: Uri): TreeFolder {
    val rootDocumentUri = DocumentsContract.buildDocumentUriUsingTree(
        treeUri,
        DocumentsContract.getTreeDocumentId(treeUri)
    )
    return TreeFolder(resolver, treeUri, rootDocumentUri)
}
