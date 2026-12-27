package com.smartarchive.tv.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale

class ArchiveDatabase(context: Context) : SQLiteOpenHelper(context, "archive.db", null, 4) {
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
        createSearchIndexes(db)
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
        createVideoSceneTables(db)
        db.execSQL("PRAGMA foreign_keys=ON")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE media ADD COLUMN faces_indexed INTEGER NOT NULL DEFAULT 0")
            createPeopleTables(db)
        }
        if (oldVersion < 3) createSearchIndexes(db)
        if (oldVersion < 4) createVideoSceneTables(db)
    }

    private fun createSearchIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS tags_label_idx ON tags(label, media_uri)")
        db.execSQL("CREATE INDEX IF NOT EXISTS people_name_idx ON people(name)")
        db.execSQL("CREATE INDEX IF NOT EXISTS media_type_date_idx ON media(mime_type, date_taken DESC)")
    }

    private fun createVideoSceneTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS video_scene_state (
                media_uri TEXT PRIMARY KEY NOT NULL,
                next_sample_ms INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                last_scene_ms INTEGER NOT NULL DEFAULT -1,
                previous_signature BLOB,
                complete INTEGER NOT NULL DEFAULT 0,
                error TEXT NOT NULL DEFAULT '',
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS video_scenes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                media_uri TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                thumbnail_path TEXT NOT NULL,
                UNIQUE(media_uri, timestamp_ms),
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS video_scenes_media_time_idx ON video_scenes(media_uri, timestamp_ms)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS archive_settings (
                setting_key TEXT PRIMARY KEY NOT NULL,
                int_value INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL("INSERT OR IGNORE INTO archive_settings(setting_key, int_value) VALUES('video_scenes_paused', 0)")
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

    fun searchOptions(): SearchOptions {
        val people = readableDatabase.rawQuery(
            """SELECT p.id, p.name, COUNT(DISTINCT f.media_uri)
                FROM people p JOIN person_faces f ON f.person_id=p.id
                WHERE TRIM(p.name)<>'' GROUP BY p.id ORDER BY p.name COLLATE NOCASE""",
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(SearchPersonOption(cursor.getLong(0), cursor.getString(1), cursor.getInt(2)))
            }
        }
        val labels = readableDatabase.rawQuery(
            "SELECT label, COUNT(DISTINCT media_uri) FROM tags GROUP BY label ORDER BY 2 DESC, label COLLATE NOCASE",
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(SearchLabelOption(cursor.getString(0), cursor.getInt(1)))
            }
        }
        return SearchOptions(people = people, labels = labels, dates = searchDateOptions())
    }

    private fun searchDateOptions(): List<SearchDateOption> {
        val now = System.currentTimeMillis()
        val calendar = GregorianCalendar().apply { timeInMillis = now }
        val yearStart = (calendar.clone() as Calendar).apply {
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val yearFrom = yearStart.timeInMillis
        yearStart.add(Calendar.YEAR, 1)
        val yearUntil = yearStart.timeInMillis

        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.forLanguageTag("fa-IR"))
        val months = readableDatabase.rawQuery(
            "SELECT DISTINCT strftime('%Y-%m', date_taken / 1000, 'unixepoch', 'localtime') FROM media WHERE date_taken>0 ORDER BY 1 DESC",
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val parts = cursor.getString(0)?.split('-') ?: continue
                    val year = parts.getOrNull(0)?.toIntOrNull() ?: continue
                    val month = parts.getOrNull(1)?.toIntOrNull() ?: continue
                    val start = GregorianCalendar().apply {
                        clear()
                        set(year, month - 1, 1, 0, 0, 0)
                    }
                    val from = start.timeInMillis
                    start.add(Calendar.MONTH, 1)
                    add(SearchDateOption("month:$year-$month", monthFormat.format(Date(from)), from, start.timeInMillis))
                }
            }
        }
        return listOf(
            SearchDateOption("all", "همهٔ تاریخ‌ها", null, null),
            SearchDateOption("last30", "۳۰ روز اخیر", now - 30L * 24 * 60 * 60 * 1000, now + 1),
            SearchDateOption("year", "امسال", yearFrom, yearUntil)
        ) + months
    }

    fun searchMedia(criteria: SearchCriteria, offset: Int = 0, limit: Int = 48): SearchMediaPage {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        val query = criteria.query.trim()
        if (query.isNotEmpty()) {
            val pattern = "%$query%"
            where += """(m.name LIKE ? OR EXISTS (
                SELECT 1 FROM tags query_tags WHERE query_tags.media_uri=m.uri AND query_tags.label LIKE ?
            ) OR EXISTS (
                SELECT 1 FROM person_faces query_faces JOIN people query_people ON query_people.id=query_faces.person_id
                WHERE query_faces.media_uri=m.uri AND query_people.name LIKE ?
            ))"""
            args += listOf(pattern, pattern, pattern)
        }
        criteria.personId?.let {
            where += "EXISTS (SELECT 1 FROM person_faces filter_faces WHERE filter_faces.media_uri=m.uri AND filter_faces.person_id=?)"
            args += it.toString()
        }
        criteria.label?.let {
            where += "EXISTS (SELECT 1 FROM tags filter_tags WHERE filter_tags.media_uri=m.uri AND filter_tags.label=?)"
            args += it
        }
        criteria.dateFrom?.let {
            where += "m.date_taken>=?"
            args += it.toString()
        }
        criteria.dateUntil?.let {
            where += "m.date_taken<?"
            args += it.toString()
        }
        when (criteria.mediaType) {
            "image" -> where += "m.mime_type LIKE 'image/%'"
            "video" -> where += "m.mime_type LIKE 'video/%'"
        }

        val safeLimit = limit.coerceAtLeast(1)
        val sql = """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed
            FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
            WHERE ${where.joinToString(" AND ").ifBlank { "1=1" }}
            GROUP BY m.uri ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?"""
        args += listOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        val rows = readableDatabase.rawQuery(sql, args.toTypedArray()).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val entry = cursor.toMediaEntry()
                    val matchedTags = entry.labels.filter { label ->
                        (criteria.label != null && label.equals(criteria.label, ignoreCase = true)) ||
                            (query.isNotEmpty() && label.contains(query, ignoreCase = true))
                    }
                    add(
                        SearchMediaResult(
                            entry = entry,
                            matchedTags = matchedTags,
                            matchedPeople = matchingPeople(entry.uri, criteria, query),
                            matchedByFileName = query.isNotEmpty() && entry.name.contains(query, ignoreCase = true)
                        )
                    )
                }
            }
        }
        return SearchMediaPage(rows.take(safeLimit), rows.size > safeLimit)
    }

    private fun matchingPeople(mediaUri: String, criteria: SearchCriteria, query: String): List<String> = readableDatabase.rawQuery(
        """SELECT DISTINCT p.id, p.name FROM person_faces f JOIN people p ON p.id=f.person_id
            WHERE f.media_uri=? AND TRIM(p.name)<>'' ORDER BY p.name COLLATE NOCASE""",
        arrayOf(mediaUri)
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val name = cursor.getString(1)
                if (criteria.personId == id || (query.isNotEmpty() && name.contains(query, ignoreCase = true))) add(name)
            }
        }
    }

    fun correctLabels(mediaUri: String, corrections: Map<String, String?>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val originalConfidence = corrections.keys.associateWith { oldLabel ->
                db.rawQuery(
                    "SELECT confidence FROM tags WHERE media_uri=? AND label=?",
                    arrayOf(mediaUri, oldLabel)
                ).use { cursor -> if (cursor.moveToFirst()) cursor.getFloat(0) else null }
            }
            val edits = corrections.mapNotNull { (oldLabel, rawNewLabel) ->
                val confidence = originalConfidence[oldLabel] ?: return@mapNotNull null
                val newLabel = rawNewLabel?.trim()?.takeIf { it.isNotEmpty() }
                if (newLabel == oldLabel) null else Triple(oldLabel, newLabel, confidence)
            }
            edits.forEach { (oldLabel, _, _) ->
                db.delete("tags", "media_uri=? AND label=?", arrayOf(mediaUri, oldLabel))
            }
            edits.forEach { (_, newLabel, confidence) ->
                if (newLabel != null) {
                    db.insertWithOnConflict(
                        "tags",
                        null,
                        ContentValues().apply {
                            put("media_uri", mediaUri)
                            put("label", newLabel)
                            put("confidence", confidence)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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
        val pendingScenes = !isVideoSceneProcessingPaused() && scalar(
            """SELECT COUNT(*) FROM media m LEFT JOIN video_scene_state s ON s.media_uri=m.uri
                WHERE m.mime_type LIKE 'video/%' AND COALESCE(s.complete, 0)=0"""
        ) > 0
        return counts.pendingAnalysis > 0 || counts.pendingScan > 0 || pendingScenes
    }

    fun setVideoSceneProcessingPaused(paused: Boolean) {
        writableDatabase.insertWithOnConflict(
            "archive_settings",
            null,
            ContentValues().apply {
                put("setting_key", "video_scenes_paused")
                put("int_value", if (paused) 1 else 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun isVideoSceneProcessingPaused(): Boolean = readableDatabase.rawQuery(
        "SELECT int_value FROM archive_settings WHERE setting_key='video_scenes_paused'",
        null
    ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) != 0 }

    fun videoSceneProgress(): VideoSceneProgress {
        val totalVideos = scalar("SELECT COUNT(*) FROM media WHERE mime_type LIKE 'video/%'")
        val completedVideos = scalar("SELECT COUNT(*) FROM video_scene_state WHERE complete=1")
        val sceneCount = scalar("SELECT COUNT(*) FROM video_scenes")
        return VideoSceneProgress(
            totalVideos = totalVideos,
            completedVideos = completedVideos,
            sceneCount = sceneCount,
            paused = isVideoSceneProcessingPaused()
        )
    }

    fun nextVideoSceneTask(): VideoSceneTask? = readableDatabase.rawQuery(
        """SELECT m.uri, MAX(m.duration_ms, COALESCE(s.duration_ms, 0)),
            COALESCE(s.next_sample_ms, 0), COALESCE(s.last_scene_ms, -1), s.previous_signature
            FROM media m LEFT JOIN video_scene_state s ON s.media_uri=m.uri
            WHERE m.mime_type LIKE 'video/%' AND COALESCE(s.complete, 0)=0
            ORDER BY m.date_taken DESC, m.uri ASC LIMIT 1""",
        null
    ).use { cursor ->
        if (cursor.moveToFirst()) {
            VideoSceneTask(
                videoUri = cursor.getString(0),
                durationMs = cursor.getLong(1),
                nextSampleMs = cursor.getLong(2),
                lastSceneMs = cursor.getLong(3),
                previousSignature = if (cursor.isNull(4)) null else cursor.getBlob(4)
            )
        } else {
            null
        }
    }

    fun updateVideoDuration(videoUri: String, durationMs: Long) {
        if (durationMs <= 0L) return
        writableDatabase.update(
            "media",
            ContentValues().apply { put("duration_ms", durationMs) },
            "uri=? AND duration_ms<=0",
            arrayOf(videoUri)
        )
        writableDatabase.update(
            "video_scene_state",
            ContentValues().apply { put("duration_ms", durationMs) },
            "media_uri=?",
            arrayOf(videoUri)
        )
    }

    fun checkpointVideoScene(
        videoUri: String,
        durationMs: Long,
        nextSampleMs: Long,
        lastSceneMs: Long,
        previousSignature: ByteArray?,
        complete: Boolean,
        scene: VideoScene? = null
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val state = ContentValues().apply {
                put("media_uri", videoUri)
                put("duration_ms", durationMs)
                put("next_sample_ms", nextSampleMs)
                put("last_scene_ms", lastSceneMs)
                if (previousSignature == null) putNull("previous_signature") else put("previous_signature", previousSignature)
                put("complete", if (complete) 1 else 0)
                put("error", "")
            }
            db.insertWithOnConflict("video_scene_state", null, state, SQLiteDatabase.CONFLICT_REPLACE)
            scene?.let {
                db.insertWithOnConflict(
                    "video_scenes",
                    null,
                    ContentValues().apply {
                        put("media_uri", it.videoUri)
                        put("timestamp_ms", it.timestampMs)
                        put("thumbnail_path", it.thumbnailPath)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markVideoScenesFailed(videoUri: String, reason: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("complete", 1)
            put("error", reason.take(180))
        }
        val changed = db.update("video_scene_state", values, "media_uri=?", arrayOf(videoUri))
        if (changed == 0) {
            db.insertWithOnConflict(
                "video_scene_state",
                null,
                ContentValues().apply {
                    put("media_uri", videoUri)
                    put("complete", 1)
                    put("error", reason.take(180))
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    fun videoSceneVideosPage(offset: Int = 0, limit: Int = 32): VideoSceneVideosPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
                m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
                COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed,
                (SELECT COUNT(*) FROM video_scenes v WHERE v.media_uri=m.uri),
                COALESCE(s.complete, 0), COALESCE(s.next_sample_ms, 0), COALESCE(s.error, '')
                FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
                LEFT JOIN video_scene_state s ON s.media_uri=m.uri
                WHERE m.mime_type LIKE 'video/%' GROUP BY m.uri
                ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
            arrayOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        VideoSceneVideo(
                            media = cursor.toMediaEntry(),
                            sceneCount = cursor.getInt(14),
                            complete = cursor.getInt(15) != 0,
                            nextSampleMs = cursor.getLong(16),
                            error = cursor.getString(17)
                        )
                    )
                }
            }
        }
        return VideoSceneVideosPage(rows.take(safeLimit), rows.size > safeLimit)
    }

    fun videoScenesPage(videoUri: String, offset: Int = 0, limit: Int = 48): VideoScenePage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT id, media_uri, timestamp_ms, thumbnail_path FROM video_scenes
                WHERE media_uri=? ORDER BY timestamp_ms ASC LIMIT ? OFFSET ?""",
            arrayOf(videoUri, (safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(VideoScene(cursor.getLong(0), cursor.getString(1), cursor.getLong(2), cursor.getString(3)))
                }
            }
        }
        return VideoScenePage(rows.take(safeLimit), rows.size > safeLimit)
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
