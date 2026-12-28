package com.smartarchive.tv.processing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

object DriveHealth {
    /**
     * فضای آزاد درایو یک منبع درختی: از ریشه‌های همان ارائه‌دهنده، ریشهٔ متناظر
     * با درخت پیدا و ستون فضای آزاد خوانده می‌شود؛ اگر ارائه‌دهنده پشتیبانی نکند
     * نتیجهٔ نامشخص برمی‌گردد.
     */
    fun freeBytesOf(context: Context, sourceUri: String): Long? = runCatching {
        val treeUri = Uri.parse(sourceUri)
        val rootId = DocumentsContract.getTreeDocumentId(treeUri).substringBefore(':')
        val authority = treeUri.authority ?: return@runCatching null
        val rootsUri = DocumentsContract.buildRootsUri(authority)
        context.contentResolver.query(
            rootsUri,
            arrayOf(
                DocumentsContract.Root.COLUMN_ROOT_ID,
                DocumentsContract.Root.COLUMN_AVAILABLE_BYTES
            ),
            null,
            null,
            null
        )?.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_ROOT_ID)
            val freeColumn = rows.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES)
            while (rows.moveToNext()) {
                if (rows.getString(idColumn) == rootId) {
                    return if (rows.isNull(freeColumn)) null else rows.getLong(freeColumn)
                }
            }
            null
        } ?: null
    }.getOrNull()
}
