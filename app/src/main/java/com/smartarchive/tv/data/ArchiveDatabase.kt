package com.smartarchive.tv.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ArchiveDatabase(context: Context) : SQLiteOpenHelper(context, "archive.db", null, 2) {
    private data class ExistingFace(
        val id: Long,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    )

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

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
                faces_indexed INTEGER NOT NULL DEFAULT 0,
                analysis_error TEXT NOT NULL DEFAULT ''
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX media_date_idx ON media(date_taken DESC)")
        db.execSQL("CREATE INDEX media_pending_idx ON media(analyzed, date_taken ASC)")
        createPeopleTables(db)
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

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE media ADD COLUMN faces_indexed INTEGER NOT NULL DEFAULT 0")
            createPeopleTables(db)
        }
    }

    private fun createPeopleTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE people (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL DEFAULT ''
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE person_faces (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                media_uri TEXT NOT NULL,
                left_norm REAL NOT NULL,
                top_norm REAL NOT NULL,
                right_norm REAL NOT NULL,
                bottom_norm REAL NOT NULL,
                person_id INTEGER NOT NULL,
                confidence REAL NOT NULL DEFAULT 0,
                reviewed INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE,
                FOREIGN KEY(person_id) REFERENCES people(id) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX person_faces_person_idx ON person_faces(person_id, reviewed)")
        db.execSQL("CREATE INDEX person_faces_media_idx ON person_faces(media_uri)")
    }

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
            COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed
            FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
            WHERE m.analyzed=0 OR m.faces_indexed=0 GROUP BY m.uri ORDER BY m.date_taken ASC LIMIT 1""",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toMediaEntry() else null }

    fun markAnalyzed(uri: String, faces: List<DetectedFace>, labels: List<Pair<String, Float>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            persistFaceDetections(db, uri, faces)
            db.delete("tags", "media_uri=?", arrayOf(uri))
            labels.forEach { (label, confidence) ->
                db.insertWithOnConflict(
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
            db.update(
                "media",
                ContentValues().apply {
                    put("analyzed", 1)
                    put("analysis_error", "")
                },
                "uri=?",
                arrayOf(uri)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markFacesIndexed(uri: String, faces: List<DetectedFace>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            persistFaceDetections(db, uri, faces)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun persistFaceDetections(db: SQLiteDatabase, uri: String, detections: List<DetectedFace>) {
        val existing = db.rawQuery(
            "SELECT id, left_norm, top_norm, right_norm, bottom_norm FROM person_faces WHERE media_uri=?",
            arrayOf(uri)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(ExistingFace(cursor.getLong(0), cursor.getFloat(1), cursor.getFloat(2), cursor.getFloat(3), cursor.getFloat(4)))
                }
            }
        }.toMutableList()

        detections.forEach { detection ->
            val bounds = DetectedFace(
                detection.left.coerceIn(0f, 1f),
                detection.top.coerceIn(0f, 1f),
                detection.right.coerceIn(0f, 1f),
                detection.bottom.coerceIn(0f, 1f)
            )
            if (bounds.right <= bounds.left || bounds.bottom <= bounds.top) return@forEach

            val match = existing
                .map { it to intersectionOverUnion(it, bounds) }
                .maxByOrNull { it.second }
                ?.takeIf { it.second >= FACE_MATCH_IOU }
                ?.first
            if (match != null) {
                db.update(
                    "person_faces",
                    ContentValues().apply {
                        put("left_norm", bounds.left)
                        put("top_norm", bounds.top)
                        put("right_norm", bounds.right)
                        put("bottom_norm", bounds.bottom)
                    },
                    "id=?",
                    arrayOf(match.id.toString())
                )
                existing.remove(match)
            } else {
                val personId = db.insert("people", null, ContentValues())
                if (personId >= 0) {
                    db.insert(
                        "person_faces",
                        null,
                        ContentValues().apply {
                            put("media_uri", uri)
                            put("left_norm", bounds.left)
                            put("top_norm", bounds.top)
                            put("right_norm", bounds.right)
                            put("bottom_norm", bounds.bottom)
                            put("person_id", personId)
                            put("confidence", 0f)
                            put("reviewed", 0)
                        }
                    )
                }
            }
        }

        val faceCount = db.rawQuery(
            "SELECT COUNT(*) FROM person_faces WHERE media_uri=?",
            arrayOf(uri)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        db.update(
            "media",
            ContentValues().apply {
                put("face_count", faceCount)
                put("faces_indexed", 1)
            },
            "uri=?",
            arrayOf(uri)
        )
    }

    private fun intersectionOverUnion(face: ExistingFace, bounds: DetectedFace): Float {
        val width = (minOf(face.right, bounds.right) - maxOf(face.left, bounds.left)).coerceAtLeast(0f)
        val height = (minOf(face.bottom, bounds.bottom) - maxOf(face.top, bounds.top)).coerceAtLeast(0f)
        val intersection = width * height
        val oldArea = (face.right - face.left) * (face.bottom - face.top)
        val newArea = (bounds.right - bounds.left) * (bounds.bottom - bounds.top)
        val union = oldArea + newArea - intersection
        return if (union > 0f) intersection / union else 0f
    }

    fun markAnalysisFailed(uri: String, reason: String) {
        writableDatabase.update(
            "media",
            ContentValues().apply {
                put("face_count", -1)
                put("analyzed", 1)
                put("faces_indexed", 1)
                put("analysis_error", reason.take(180))
            },
            "uri=?",
            arrayOf(uri)
        )
    }

    fun peoplePage(offset: Int = 0, limit: Int = 200): PeoplePage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT p.id, p.name, COUNT(f.id),
                SUM(CASE WHEN f.reviewed=0 OR TRIM(p.name)='' THEN 1 ELSE 0 END),
                (SELECT id FROM person_faces WHERE person_id=p.id ORDER BY reviewed ASC, id ASC LIMIT 1)
                FROM people p JOIN person_faces f ON f.person_id=p.id
                GROUP BY p.id ORDER BY 4 DESC, p.id DESC LIMIT ? OFFSET ?""",
            arrayOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        PersonCluster(
                            id = cursor.getLong(0),
                            name = cursor.getString(1),
                            faceCount = cursor.getInt(2),
                            reviewCount = cursor.getInt(3),
                            preview = if (cursor.isNull(4)) null else personFaceById(cursor.getLong(4))
                        )
                    )
                }
            }
        }
        return PeoplePage(rows.take(safeLimit), rows.size > safeLimit)
    }

    fun personFacesPage(personId: Long, offset: Int = 0, limit: Int = 200): PersonFacesPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT f.id, f.media_uri, m.name, f.left_norm, f.top_norm, f.right_norm, f.bottom_norm,
                f.person_id, f.confidence, f.reviewed
                FROM person_faces f JOIN media m ON m.uri=f.media_uri
                WHERE f.person_id=? ORDER BY f.reviewed ASC, m.date_taken DESC, f.id DESC LIMIT ? OFFSET ?""",
            arrayOf(personId.toString(), (safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toPersonFace())
            }
        }
        return PersonFacesPage(rows.take(safeLimit), rows.size > safeLimit)
    }

    private fun personFaceById(faceId: Long): PersonFace? = readableDatabase.rawQuery(
        """SELECT f.id, f.media_uri, m.name, f.left_norm, f.top_norm, f.right_norm, f.bottom_norm,
            f.person_id, f.confidence, f.reviewed
            FROM person_faces f JOIN media m ON m.uri=f.media_uri WHERE f.id=?""",
        arrayOf(faceId.toString())
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toPersonFace() else null }

    private fun android.database.Cursor.toPersonFace(): PersonFace = PersonFace(
        id = getLong(0),
        mediaUri = getString(1),
        mediaName = getString(2),
        left = getFloat(3),
        top = getFloat(4),
        right = getFloat(5),
        bottom = getFloat(6),
        personId = getLong(7),
        confidence = getFloat(8),
        reviewed = getInt(9) != 0
    )

    fun renamePerson(personId: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update("people", ContentValues().apply { put("name", trimmed) }, "id=?", arrayOf(personId.toString()))
            db.update("person_faces", ContentValues().apply { put("reviewed", 1) }, "person_id=?", arrayOf(personId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun reviewFaces(faceIds: List<Long>) {
        updateFaces(faceIds, null, reviewed = true)
    }

    fun moveFaces(faceIds: List<Long>, targetPersonId: Long) {
        if (faceIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            updateFaceSet(db, faceIds, targetPersonId, reviewed = true)
            deleteEmptyPeople(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun splitFaces(faceIds: List<Long>) {
        if (faceIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val newPersonId = db.insert("people", null, ContentValues())
            if (newPersonId >= 0) {
                updateFaceSet(db, faceIds, newPersonId, reviewed = false)
                deleteEmptyPeople(db)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun mergePeople(sourcePersonId: Long, targetPersonId: Long) {
        if (sourcePersonId == targetPersonId) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update(
                "person_faces",
                ContentValues().apply {
                    put("person_id", targetPersonId)
                    put("reviewed", 1)
                },
                "person_id=?",
                arrayOf(sourcePersonId.toString())
            )
            db.delete("people", "id=?", arrayOf(sourcePersonId.toString()))
            db.update("person_faces", ContentValues().apply { put("reviewed", 1) }, "person_id=?", arrayOf(targetPersonId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun updateFaces(faceIds: List<Long>, targetPersonId: Long?, reviewed: Boolean) {
        if (faceIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            updateFaceSet(db, faceIds, targetPersonId, reviewed)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun updateFaceSet(db: SQLiteDatabase, faceIds: List<Long>, targetPersonId: Long?, reviewed: Boolean) {
        if (faceIds.isEmpty()) return
        val idPlaceholders = faceIds.joinToString(",") { "?" }
        val values = ContentValues().apply {
            targetPersonId?.let { put("person_id", it) }
            put("reviewed", if (reviewed) 1 else 0)
        }
        val args = faceIds.map { it.toString() }.toTypedArray()
        db.update("person_faces", values, "id IN ($idPlaceholders)", args)
    }

    private fun deleteEmptyPeople(db: SQLiteDatabase) {
        db.execSQL("DELETE FROM people WHERE NOT EXISTS (SELECT 1 FROM person_faces WHERE person_id=people.id)")
    }

    fun mediaPage(offset: Int = 0, limit: Int = 200): MediaPage = readMediaPage(
        """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed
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
            COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed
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
        val pendingAnalysis = scalar("SELECT COUNT(*) FROM media WHERE analyzed=0 OR faces_indexed=0")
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
            labels = labels,
            facesIndexed = getInt(13) != 0
        )
    }

    companion object {
        const val MEDIA_STORE_SOURCE = "media-store://device"
        private const val FACE_MATCH_IOU = 0.18f
    }
}
