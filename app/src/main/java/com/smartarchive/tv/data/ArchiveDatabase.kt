package com.smartarchive.tv.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ArchiveDatabase(context: Context) : SQLiteOpenHelper(context, "archive.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE media (
                uri TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                date_taken INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                width INTEGER NOT NULL DEFAULT 0,
                height INTEGER NOT NULL DEFAULT 0,
                source TEXT NOT NULL,
                face_count INTEGER NOT NULL DEFAULT -1,
                analyzed INTEGER NOT NULL DEFAULT 0,
                analysis_error TEXT NOT NULL DEFAULT ''
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX media_date_idx ON media(date_taken DESC)")
        db.execSQL("CREATE INDEX media_pending_idx ON media(analyzed, date_taken ASC)")
        db.execSQL(
            """CREATE TABLE tags (
                media_uri TEXT NOT NULL,
                label TEXT NOT NULL,
                confidence REAL NOT NULL,
                PRIMARY KEY(media_uri, label),
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE collections (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                created_ms INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE collection_media (
                collection_id INTEGER NOT NULL,
                media_uri TEXT NOT NULL,
                PRIMARY KEY(collection_id, media_uri),
                FOREIGN KEY(collection_id) REFERENCES collections(id) ON DELETE CASCADE,
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE sources (
                uri TEXT PRIMARY KEY NOT NULL,
                label TEXT NOT NULL,
                kind TEXT NOT NULL,
                added_ms INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE scan_dirs (
                source_uri TEXT NOT NULL,
                dir_uri TEXT NOT NULL,
                scanned INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(source_uri, dir_uri)
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE scan_state (
                state_key TEXT PRIMARY KEY NOT NULL,
                last_id INTEGER NOT NULL DEFAULT 0,
                done INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL("PRAGMA foreign_keys=ON")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun addMediaStoreSource() {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.insertWithOnConflict(
                "sources",
                null,
                ContentValues().apply {
                    put("uri", MEDIA_STORE_SOURCE)
                    put("label", "حافظهٔ دستگاه")
                    put("kind", "media_store")
                    put("added_ms", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
            listOf("images", "videos").forEach { key ->
                writableDatabase.insertWithOnConflict(
                    "scan_state",
                    null,
                    ContentValues().apply { put("state_key", key) },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun addFolderSource(treeUri: String, label: String, rootDocumentUri: String) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.insertWithOnConflict(
                "sources",
                null,
                ContentValues().apply {
                    put("uri", treeUri)
                    put("label", label)
                    put("kind", "tree")
                    put("added_ms", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
            writableDatabase.insertWithOnConflict(
                "scan_dirs",
                null,
                ContentValues().apply {
                    put("source_uri", treeUri)
                    put("dir_uri", rootDocumentUri)
                    put("scanned", 0)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun folderSources(): List<Pair<String, String>> = readableDatabase.rawQuery(
        "SELECT uri, label FROM sources WHERE kind='tree' ORDER BY added_ms",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1))
        }
    }

    fun nextUnscannedDirectory(): Pair<String, String>? = readableDatabase.rawQuery(
        "SELECT source_uri, dir_uri FROM scan_dirs WHERE scanned=0 LIMIT 1",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null }

    fun addDirectory(sourceUri: String, directoryUri: String) {
        writableDatabase.insertWithOnConflict(
            "scan_dirs",
            null,
            ContentValues().apply {
                put("source_uri", sourceUri)
                put("dir_uri", directoryUri)
                put("scanned", 0)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun markDirectoryScanned(sourceUri: String, directoryUri: String) {
        writableDatabase.update(
            "scan_dirs",
            ContentValues().apply { put("scanned", 1) },
            "source_uri=? AND dir_uri=?",
            arrayOf(sourceUri, directoryUri)
        )
    }

    fun hasSources(): Boolean = scalar("SELECT COUNT(*) FROM sources") > 0

    fun nextPendingStoreKey(): String? = readableDatabase.rawQuery(
        "SELECT state_key FROM scan_state WHERE done=0 ORDER BY CASE state_key WHEN 'images' THEN 0 ELSE 1 END LIMIT 1",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    fun storeScanState(key: String): Pair<Long, Boolean> = readableDatabase.rawQuery(
        "SELECT last_id, done FROM scan_state WHERE state_key=?",
        arrayOf(key)
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getLong(0) to (cursor.getInt(1) != 0) else 0L to true
    }

    fun updateScanState(key: String, lastId: Long, done: Boolean) {
        writableDatabase.insertWithOnConflict(
            "scan_state",
            null,
            ContentValues().apply {
                put("state_key", key)
                put("last_id", lastId)
                put("done", if (done) 1 else 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun resetScanCheckpoints() {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.execSQL("UPDATE scan_dirs SET scanned=0")
            writableDatabase.execSQL("UPDATE scan_state SET last_id=0, done=0")
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun upsertMedia(entry: MediaEntry) {
        val values = ContentValues().apply {
            put("uri", entry.uri)
            put("name", entry.name)
            put("mime_type", entry.mimeType)
            put("date_taken", entry.dateTaken)
            put("duration_ms", entry.durationMs)
            put("size_bytes", entry.sizeBytes)
            put("width", entry.width)
            put("height", entry.height)
            put("source", entry.source)
        }
        writableDatabase.insertWithOnConflict("media", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun nextUnanalyzed(): MediaEntry? = readableDatabase.rawQuery(
        """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), '')
            FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
            WHERE m.analyzed=0 GROUP BY m.uri ORDER BY m.date_taken ASC LIMIT 1""",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toMediaEntry() else null }

    fun markAnalyzed(uri: String, faceCount: Int, labels: List<Pair<String, Float>>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("tags", "media_uri=?", arrayOf(uri))
            labels.forEach { (label, confidence) ->
                writableDatabase.insertWithOnConflict(
                    "tags",
                    null,
                    ContentValues().apply {
                        put("media_uri", uri)
                        put("label", label)
                        put("confidence", confidence)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            writableDatabase.update(
                "media",
                ContentValues().apply {
                    put("face_count", faceCount)
                    put("analyzed", 1)
                    put("analysis_error", "")
                },
                "uri=?",
                arrayOf(uri)
            )
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun markAnalysisFailed(uri: String, reason: String) {
        writableDatabase.update(
            "media",
            ContentValues().apply {
                put("face_count", -1)
                put("analyzed", 1)
                put("analysis_error", reason.take(180))
            },
            "uri=?",
            arrayOf(uri)
        )
    }

    fun mediaPage(offset: Int = 0, limit: Int = 200): MediaPage = readMediaPage(
        """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), '')
            FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
            GROUP BY m.uri ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf((limit + 1).toString(), offset.coerceAtLeast(0).toString()),
        limit
    )

    fun collections(): List<ArchiveCollection> = readableDatabase.rawQuery(
        """SELECT c.id, c.name, COUNT(cm.media_uri)
            FROM collections c LEFT JOIN collection_media cm ON cm.collection_id=c.id
            GROUP BY c.id ORDER BY c.created_ms DESC""",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(ArchiveCollection(cursor.getLong(0), cursor.getString(1), cursor.getInt(2)))
        }
    }

    fun createCollection(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        writableDatabase.insertWithOnConflict(
            "collections",
            null,
            ContentValues().apply {
                put("name", trimmed)
                put("created_ms", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun addToCollection(collectionId: Long, mediaUri: String) {
        writableDatabase.insertWithOnConflict(
            "collection_media",
            null,
            ContentValues().apply {
                put("collection_id", collectionId)
                put("media_uri", mediaUri)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun mediaInCollectionPage(collectionId: Long, offset: Int = 0, limit: Int = 200): MediaPage = readMediaPage(
        """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), '')
            FROM media m JOIN collection_media cm ON cm.media_uri=m.uri
            LEFT JOIN tags t ON t.media_uri=m.uri
            WHERE cm.collection_id=? GROUP BY m.uri ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf(collectionId.toString(), (limit + 1).toString(), offset.coerceAtLeast(0).toString()),
        limit
    )

    private fun readMediaPage(sql: String, args: Array<String>, limit: Int): MediaPage = readableDatabase.rawQuery(sql, args).use { cursor ->
        val rows = buildList {
            while (cursor.moveToNext()) add(cursor.toMediaEntry())
        }
        MediaPage(
            entries = rows.take(limit.coerceAtLeast(1)),
            hasMore = rows.size > limit.coerceAtLeast(1)
        )
    }

    fun counts(): ArchiveCounts {
        val mediaCount = scalar("SELECT COUNT(*) FROM media")
        val pendingAnalysis = scalar("SELECT COUNT(*) FROM media WHERE analyzed=0")
        val pendingDirs = scalar("SELECT COUNT(*) FROM scan_dirs WHERE scanned=0")
        val pendingStore = scalar("SELECT COUNT(*) FROM scan_state WHERE done=0")
        return ArchiveCounts(mediaCount, pendingAnalysis, pendingDirs + pendingStore)
    }

    fun hasPendingWork(): Boolean {
        val counts = counts()
        return counts.pendingAnalysis > 0 || counts.pendingScan > 0
    }

    private fun scalar(sql: String): Int = readableDatabase.rawQuery(sql, null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    private fun android.database.Cursor.toMediaEntry(): MediaEntry {
        val labels = getString(12).takeIf { it.isNotBlank() }?.split('|') ?: emptyList()
        return MediaEntry(
            uri = getString(0),
            name = getString(1),
            mimeType = getString(2),
            dateTaken = getLong(3),
            durationMs = getLong(4),
            sizeBytes = getLong(5),
            width = getInt(6),
            height = getInt(7),
            source = getString(8),
            faceCount = getInt(9),
            analyzed = getInt(10) != 0,
            analysisError = getString(11),
            labels = labels
        )
    }

    companion object {
        const val MEDIA_STORE_SOURCE = "media-store://device"
    }
}
