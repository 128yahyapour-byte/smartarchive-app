package com.smartarchive.tv.processing

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.BaseColumns
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.net.Uri
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.MediaEntry
import java.io.IOException

object MediaStoreIndexer {
    /** هر گردش کارگر چند صد ردیف را در یک تراکنش می‌نویسد تا اسکن ده‌ها هزار فایل طول نکشد. */
    private const val BATCH_SIZE = 400

    fun scanNextBatch(context: Context, database: ArchiveDatabase, stateKey: String): Boolean {
        val (lastId, done) = database.storeScanState(stateKey)
        if (done) return false

        val isVideo = stateKey == "videos"
        val permission = if (isVideo) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_MEDIA_IMAGES
        val mediaPermissionGranted = when {
            Build.VERSION.SDK_INT >= 34 -> context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
            Build.VERSION.SDK_INT >= 33 -> context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            else -> context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        if (!mediaPermissionGranted) {
            database.updateScanState(stateKey, lastId, true)
            return true
        }
        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        }
        val projection = if (isVideo) {
            arrayOf(
                BaseColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.DATE_TAKEN,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT,
                MediaStore.Video.VideoColumns.DURATION
            )
        } else {
            arrayOf(
                BaseColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.Images.ImageColumns.DATE_TAKEN,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT
            )
        }

        val cursor = context.contentResolver.query(
            collection,
            projection,
            "${BaseColumns._ID} > ?",
            arrayOf(lastId.toString()),
            "${BaseColumns._ID} ASC"
        ) ?: throw IOException("MediaStore did not return a cursor")

        var seen = 0
        var newestId = lastId
        val batch = ArrayList<MediaEntry>(BATCH_SIZE)
        cursor.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(BaseColumns._ID)
            val nameColumn = rows.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeColumn = rows.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val addedColumn = rows.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
            val takenColumn = rows.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
            val sizeColumn = rows.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val widthColumn = rows.getColumnIndex(MediaStore.MediaColumns.WIDTH)
            val heightColumn = rows.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
            val durationColumn = if (isVideo) rows.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

            while (rows.moveToNext() && seen < BATCH_SIZE) {
                val id = rows.getLong(idColumn)
                val name = rows.getString(nameColumn) ?: "بدون نام"
                val mime = if (mimeColumn >= 0 && !rows.isNull(mimeColumn)) {
                    rows.getString(mimeColumn)
                } else if (isVideo) "video/*" else "image/*"
                val taken = if (takenColumn >= 0 && !rows.isNull(takenColumn)) rows.getLong(takenColumn) else 0L
                val added = if (addedColumn >= 0 && !rows.isNull(addedColumn)) rows.getLong(addedColumn) * 1000L else 0L
                val uri = ContentUris.withAppendedId(collection, id)

                batch.add(
                    MediaEntry(
                        uri = uri.toString(),
                        name = name,
                        mimeType = mime,
                        dateTaken = taken.takeIf { it > 0 } ?: added,
                        durationMs = if (durationColumn >= 0 && !rows.isNull(durationColumn)) rows.getLong(durationColumn) else 0L,
                        sizeBytes = rows.longOrZero(sizeColumn),
                        width = rows.intOrZero(widthColumn),
                        height = rows.intOrZero(heightColumn),
                        source = ArchiveDatabase.MEDIA_STORE_SOURCE,
                        faceCount = -1,
                        analyzed = false
                    )
                )
                newestId = id
                seen++
            }
        }
        database.upsertMediaBatch(batch)

        database.updateScanState(stateKey, newestId, seen < BATCH_SIZE)
        return true
    }

    /**
     * فهرست‌سازی یک پوشهٔ SAF با دو ویژگی مهم برای آرشیوهای بزرگ:
     * ۱) قابل‌ادامه است — هر بار از ردیفی که در scan_state ثبت شده ادامه می‌دهد،
     * بنابراین پوشه‌ای با ده‌ها هزار فایل چند بار قطع‌ووصل نمی‌شود و از نو شروع نمی‌شود.
     * ۲) زمان‌بندی‌شده است — پس از گذشت مهلت (deadlineNs) می‌ایستد تا حلقهٔ تحلیل
     * چهره در همان گردش هم فرصت اجرا داشته باشد.
     */
    fun scanFolderDirectory(
        context: Context,
        database: ArchiveDatabase,
        treeUriString: String,
        directoryUriString: String,
        deadlineNs: Long = Long.MAX_VALUE
    ) {
        val treeUri = Uri.parse(treeUriString)
        val directoryUri = Uri.parse(directoryUriString)
        val documentId = DocumentsContract.getDocumentId(directoryUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: throw IOException("Folder provider did not return a cursor")

        // نقطهٔ ادامه: شمار ردیف‌هایی که در گردش‌های قبلی کامل پردازش شده‌اند.
        val resumeKey = "dir:$directoryUriString"
        val (resumeRows, resumeDone) = database.storeScanState(resumeKey)
        val startRow = if (resumeDone) 0L else resumeRows

        cursor.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modifiedColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val sizeColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val batch = ArrayList<MediaEntry>()
            var processed = 0L
            var overDeadline = false

            while (rows.moveToNext()) {
                processed += 1
                if (processed <= startRow) continue
                if (System.nanoTime() >= deadlineNs) {
                    overDeadline = true
                    break
                }
                val documentId = rows.getString(idColumn) ?: continue
                val name = rows.getString(nameColumn) ?: "بدون نام"
                val mime = rows.getString(mimeColumn) ?: "application/octet-stream"
                val itemUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    database.addDirectory(treeUriString, itemUri.toString())
                } else if (mime.startsWith("image/") || mime.startsWith("video/")) {
                    batch.add(
                        MediaEntry(
                            uri = itemUri.toString(),
                            name = name,
                            mimeType = mime,
                            dateTaken = if (modifiedColumn >= 0 && !rows.isNull(modifiedColumn)) rows.getLong(modifiedColumn) else 0L,
                            durationMs = 0L,
                            sizeBytes = rows.longOrZero(sizeColumn),
                            width = 0,
                            height = 0,
                            source = treeUriString,
                            faceCount = -1,
                            analyzed = false
                        )
                    )
                    if (batch.size >= 400) {
                        database.upsertMediaBatch(batch)
                        batch.clear()
                    }
                }
            }
            database.upsertMediaBatch(batch)

            if (overDeadline) {
                // ردیف جاری خوانده شده ولی پردازش نشده؛ از آن دوباره شروع می‌شود.
                database.updateScanState(resumeKey, processed - 1, false)
                return
            }
            database.updateScanState(resumeKey, processed, true)
        }
        database.markDirectoryScanned(treeUriString, directoryUriString)
    }

    private fun android.database.Cursor.longOrZero(column: Int): Long =
        if (column >= 0 && !isNull(column)) getLong(column) else 0L

    private fun android.database.Cursor.intOrZero(column: Int): Int =
        if (column >= 0 && !isNull(column)) getInt(column) else 0
}
