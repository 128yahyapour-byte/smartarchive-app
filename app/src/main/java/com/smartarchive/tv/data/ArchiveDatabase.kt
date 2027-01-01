package com.smartarchive.tv.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.sqrt

class ArchiveDatabase(context: Context) : SQLiteOpenHelper(context, "archive.db", null, 22) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    private data class ExistingFace(
        val id: Long,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val personId: Long,
        val reviewed: Boolean
    )

    private data class FaceAssignmentCandidate(
        val personId: Long,
        val centroidSimilarity: Float
    )

    private data class FaceMatch(
        val personId: Long,
        val similarity: Float
    )

    private data class SimilarityCandidate(
        val assetId: String,
        val visualHash: String,
        val exactHash: String?
    )

    private data class VideoSceneExtra(
        val sceneCount: Int,
        val complete: Boolean,
        val nextSampleMs: Long,
        val error: String
    )

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE places (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                created_ms INTEGER NOT NULL
            )""".trimIndent()
        )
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
                analysis_error TEXT NOT NULL DEFAULT '',
                place_scanned INTEGER NOT NULL DEFAULT 0,
                latitude REAL,
                longitude REAL,
                place_id INTEGER,
                sensitive INTEGER NOT NULL DEFAULT 0,
                favorite INTEGER NOT NULL DEFAULT 0,
                memory_scanned INTEGER NOT NULL DEFAULT 0,
                face_embedding_model INTEGER NOT NULL DEFAULT 0,
                label_model INTEGER NOT NULL DEFAULT 0,
                camera_scanned INTEGER NOT NULL DEFAULT 0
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
        createSimilarityTables(db)
        createBackupTables(db)
        createPlaceTables(db)
        createSlideshowTables(db)
        createArrangeTables(db)
        createCleanupHistoryTables(db)
        createMemoriesTables(db)
        createAutoBackupTables(db)
        createCameraTables(db)
        createPerformanceIndexes(db)
        createClipTables(db)
        createSavedSearchTables(db)
        db.execSQL("PRAGMA foreign_keys=ON")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE media ADD COLUMN faces_indexed INTEGER NOT NULL DEFAULT 0")
            createPeopleTables(db)
        }
        if (oldVersion < 3) createSearchIndexes(db)
        if (oldVersion < 4) createVideoSceneTables(db)
        if (oldVersion < 5) createSimilarityTables(db)
        if (oldVersion < 6) createBackupTables(db)
        if (oldVersion < 7) createPlaceTables(db)
        if (oldVersion < 8) createSlideshowTables(db)
        if (oldVersion < 9) createScreensaverTables(db)
        if (oldVersion < 10) createArrangeTables(db)
        if (oldVersion < 11) createArrangeTables(db)
        if (oldVersion < 12) createCleanupHistoryTables(db)
        if (oldVersion < 13) createFavoriteColumn(db)
        if (oldVersion < 14) createAutoBackupTables(db)
        if (oldVersion < 15) createMemoriesTables(db)
        if (oldVersion < 16) upgradeFaceRecognition(db)
        if (oldVersion < 17) upgradeVisualLabels(db)
        if (oldVersion < 18) createCameraTables(db)
        if (oldVersion < 19) createPerformanceIndexes(db)
        if (oldVersion < 20) upgradePlaceDetails(db)
        if (oldVersion < 21) {
            createClipTables(db)
            createSavedSearchTables(db)
        }
        if (oldVersion < 22) {
            createAutoBackupTables(db)
        }
    }

    private fun createClipTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS clip_jobs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_ms INTEGER NOT NULL,
                config_json TEXT NOT NULL,
                items_json TEXT NOT NULL DEFAULT '[]',
                status TEXT NOT NULL DEFAULT 'draft',
                progress INTEGER NOT NULL DEFAULT 0,
                phase TEXT NOT NULL DEFAULT '',
                output_uri TEXT NOT NULL DEFAULT '',
                output_name TEXT NOT NULL DEFAULT '',
                output_size INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                item_count INTEGER NOT NULL DEFAULT 0,
                error TEXT NOT NULL DEFAULT '',
                updated_ms INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS clip_jobs_created_idx ON clip_jobs(id DESC)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS beat_cache (
                audio_key TEXT PRIMARY KEY NOT NULL,
                analysis_json TEXT NOT NULL,
                created_ms INTEGER NOT NULL
            )"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS clip_draft (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                config_json TEXT NOT NULL,
                items_json TEXT NOT NULL DEFAULT '[]',
                updated_ms INTEGER NOT NULL DEFAULT 0
            )"""
        )
    }

    private fun createSavedSearchTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS saved_searches (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                criteria_json TEXT NOT NULL,
                created_ms INTEGER NOT NULL
            )"""
        )
    }

    // ---------- جست‌وجوهای ذخیره‌شده ----------

    fun savedSearches(): List<SavedSearch> = readableDatabase.rawQuery(
        "SELECT id, name, criteria_json, created_ms FROM saved_searches ORDER BY created_ms DESC LIMIT 60",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                SavedSearch(
                    id = cursor.getLong(0),
                    name = cursor.getString(1),
                    criteria = criteriaFromJson(cursor.getString(2)),
                    createdMs = cursor.getLong(3)
                ).let(::add)
            }
        }
    }

    fun createSavedSearch(name: String, criteria: SearchCriteria) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        writableDatabase.insert(
            "saved_searches",
            null,
            ContentValues().apply {
                put("name", trimmed)
                put("criteria_json", criteriaToJson(criteria))
                put("created_ms", System.currentTimeMillis())
            }
        )
    }

    fun deleteSavedSearch(id: Long) {
        writableDatabase.delete("saved_searches", "id=?", arrayOf(id.toString()))
    }

    private fun criteriaToJson(criteria: SearchCriteria): String = JSONObject().apply {
        put("query", criteria.query)
        criteria.personId?.let { put("personId", it) }
        criteria.label?.let { put("label", it) }
        put("dateKey", criteria.dateKey)
        criteria.dateFrom?.let { put("dateFrom", it) }
        criteria.dateUntil?.let { put("dateUntil", it) }
        put("mediaType", criteria.mediaType)
    }.toString()

    private fun criteriaFromJson(text: String): SearchCriteria = try {
        val root = JSONObject(text)
        SearchCriteria(
            query = root.optString("query"),
            personId = root.optLong("personId", -1L).takeIf { it >= 0 },
            label = root.optString("label").takeIf { it.isNotBlank() },
            dateKey = root.optString("dateKey", "all"),
            dateFrom = root.optLong("dateFrom", -1L).takeIf { it >= 0 },
            dateUntil = root.optLong("dateUntil", -1L).takeIf { it >= 0 },
            mediaType = root.optString("mediaType", "all")
        )
    } catch (_: Exception) {
        SearchCriteria()
    }

    // ---------- کلیپ: کارها، پیش‌نویس، کش ضربان ----------

    fun createClipJob(configJson: String, itemsJson: String, itemCount: Int): Long =
        writableDatabase.insert(
            "clip_jobs",
            null,
            ContentValues().apply {
                put("created_ms", System.currentTimeMillis())
                put("config_json", configJson)
                put("items_json", itemsJson)
                put("status", "queued")
                put("item_count", itemCount)
                put("updated_ms", System.currentTimeMillis())
            }
        )

    fun clipJobs(limit: Int = 20): List<ClipJobRow> = readableDatabase.rawQuery(
        """SELECT id, created_ms, status, progress, phase, output_name, output_size, duration_ms, error, item_count
            FROM clip_jobs ORDER BY id DESC LIMIT ?""",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    ClipJobRow(
                        id = cursor.getLong(0),
                        createdMs = cursor.getLong(1),
                        status = cursor.getString(2),
                        progress = cursor.getInt(3),
                        phase = cursor.getString(4),
                        outputName = cursor.getString(5),
                        outputSizeBytes = cursor.getLong(6),
                        durationMs = cursor.getLong(7),
                        error = cursor.getString(8),
                        itemCount = cursor.getInt(9)
                    )
                )
            }
        }
    }

    fun updateClipJobProgress(jobId: Long, progress: Int, phase: String) {
        runCatching {
            writableDatabase.execSQL(
                "UPDATE clip_jobs SET status='running' WHERE id=? AND status='queued'",
                arrayOf(jobId.toString())
            )
        }
        writableDatabase.update(
            "clip_jobs",
            ContentValues().apply {
                put("progress", progress.coerceIn(0, 100))
                put("phase", phase.take(60))
                put("updated_ms", System.currentTimeMillis())
            },
            "id=?",
            arrayOf(jobId.toString())
        )
    }

    fun finishClipJob(
        jobId: Long,
        status: String,
        outputUri: String,
        outputName: String,
        outputSizeBytes: Long,
        durationMs: Long,
        error: String
    ) {
        writableDatabase.update(
            "clip_jobs",
            ContentValues().apply {
                put("status", status)
                put("output_uri", outputUri)
                put("output_name", outputName)
                put("output_size", outputSizeBytes)
                put("duration_ms", durationMs)
                put("error", error.take(400))
                put("updated_ms", System.currentTimeMillis())
            },
            "id=?",
            arrayOf(jobId.toString())
        )
    }

    fun requestClipJobCancel(jobId: Long) {
        writableDatabase.execSQL(
            "UPDATE clip_jobs SET status='cancel_requested', updated_ms=? WHERE id=? AND (status='queued' OR status='running')",
            arrayOf(System.currentTimeMillis().toString(), jobId.toString())
        )
    }

    fun clipJobCanceled(jobId: Long): Boolean = readableDatabase.rawQuery(
        "SELECT status FROM clip_jobs WHERE id=?",
        arrayOf(jobId.toString())
    ).use { cursor -> cursor.moveToFirst() && cursor.getString(0) == "cancel_requested" }

    fun clipJob(jobId: Long): Triple<String, String, String>? = readableDatabase.rawQuery(
        "SELECT config_json, items_json, status FROM clip_jobs WHERE id=?",
        arrayOf(jobId.toString())
    ).use { cursor ->
        if (cursor.moveToFirst()) Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)) else null
    }

    fun deleteClipJob(jobId: Long) {
        writableDatabase.delete("clip_jobs", "id=?", arrayOf(jobId.toString()))
    }

    fun saveClipDraft(configJson: String, itemsJson: String) {
        writableDatabase.insertWithOnConflict(
            "clip_draft",
            null,
            ContentValues().apply {
                put("id", 1)
                put("config_json", configJson)
                put("items_json", itemsJson)
                put("updated_ms", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun clipDraft(): Pair<String, String>? = readableDatabase.rawQuery(
        "SELECT config_json, items_json FROM clip_draft WHERE id=1",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null }

    fun saveBeatAnalysis(audioKey: String, analysisJson: String) {
        writableDatabase.insertWithOnConflict(
            "beat_cache",
            null,
            ContentValues().apply {
                put("audio_key", audioKey)
                put("analysis_json", analysisJson)
                put("created_ms", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun beatAnalysis(audioKey: String): BeatAnalysis? = readableDatabase.rawQuery(
        "SELECT analysis_json FROM beat_cache WHERE audio_key=?",
        arrayOf(audioKey)
    ).use { cursor ->
        if (cursor.moveToFirst()) BeatAnalysis.fromJson(cursor.getString(0)) else null
    }

    private fun createPerformanceIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS media_date_uri_idx ON media(date_taken DESC, uri ASC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS media_favorite_date_idx ON media(favorite, date_taken DESC, uri ASC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS media_sensitive_uri_idx ON media(sensitive, uri)")
        db.execSQL("CREATE INDEX IF NOT EXISTS media_memory_scanned_idx ON media(memory_scanned, uri)")
        db.execSQL("CREATE INDEX IF NOT EXISTS media_camera_scanned_idx ON media(camera_scanned, uri)")
        db.execSQL("CREATE INDEX IF NOT EXISTS media_place_date_idx ON media(place_id, date_taken DESC, uri ASC)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS media_place_progress_idx " +
                "ON media(place_scanned, place_id, latitude, date_taken, mime_type, uri)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS media_analysis_state_idx " +
                "ON media(analyzed, faces_indexed, face_embedding_model, label_model)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_days_year_idx ON memory_days(year, media_uri)")
        db.execSQL("CREATE INDEX IF NOT EXISTS similarity_media_complete_idx ON similarity_media(complete, media_uri)")
    }
    private fun createCameraTables(db: SQLiteDatabase) {
        val columns = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(media)", null).use { rows ->
            val nameColumn = rows.getColumnIndex("name")
            while (rows.moveToNext()) columns.add(rows.getString(nameColumn))
        }
        if (!columns.contains("camera_scanned")) {
            db.execSQL("ALTER TABLE media ADD COLUMN camera_scanned INTEGER NOT NULL DEFAULT 0")
        }
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS camera_groups (
                media_uri TEXT PRIMARY KEY NOT NULL,
                camera TEXT NOT NULL
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS camera_groups_name_idx ON camera_groups(camera)")
    }

    private fun upgradeVisualLabels(db: SQLiteDatabase) {
        ensureColumn(db, "media", "label_model", "INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE media SET label_model=0")
    }

    private fun upgradeFaceRecognition(db: SQLiteDatabase) {
        ensureColumn(db, "media", "face_embedding_model", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(db, "person_faces", "embedding", "BLOB")
        ensureColumn(db, "person_faces", "embedding_model", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(db, "person_faces", "geometry", "BLOB")
        ensureColumn(db, "person_faces", "quality", "REAL NOT NULL DEFAULT 0")
        ensureColumn(db, "people", "centroid", "BLOB")
        ensureColumn(db, "people", "centroid_model", "INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE media SET faces_indexed=0, face_embedding_model=0")
        db.execSQL("UPDATE person_faces SET embedding=NULL, embedding_model=0")
        db.execSQL("UPDATE people SET centroid=NULL, centroid_model=0")
    }

    private fun createMemoriesTables(db: SQLiteDatabase) {
        val columns = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(media)", null).use { rows ->
            val nameColumn = rows.getColumnIndex("name")
            while (rows.moveToNext()) columns.add(rows.getString(nameColumn))
        }
        if (!columns.contains("memory_scanned")) {
            db.execSQL("ALTER TABLE media ADD COLUMN memory_scanned INTEGER NOT NULL DEFAULT 0")
        }
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS memory_days (
                media_uri TEXT PRIMARY KEY NOT NULL,
                year INTEGER NOT NULL,
                mmdd TEXT NOT NULL
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_days_mmdd_idx ON memory_days(mmdd, year)")
    }

    private fun createAutoBackupTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS auto_backup_files (
                media_uri TEXT PRIMARY KEY NOT NULL,
                date_taken INTEGER NOT NULL DEFAULT 0,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                backed_up_ms INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS auto_backup_sessions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_ms INTEGER NOT NULL,
                folder_name TEXT NOT NULL,
                folder_uri TEXT NOT NULL,
                failed_count INTEGER NOT NULL DEFAULT 0,
                history_id INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS auto_backup_session_files (
                session_id INTEGER NOT NULL,
                media_uri TEXT NOT NULL,
                file_name TEXT NOT NULL,
                mime_type TEXT NOT NULL DEFAULT '',
                path TEXT NOT NULL,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                sha256 TEXT NOT NULL DEFAULT '',
                PRIMARY KEY(session_id, media_uri)
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS auto_backup_session_attempts (
                session_id INTEGER NOT NULL,
                media_uri TEXT NOT NULL,
                PRIMARY KEY(session_id, media_uri)
            )""".trimIndent()
        )
    }

    private fun createFavoriteColumn(db: SQLiteDatabase) {
        val columns = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(media)", null).use { rows ->
            val nameColumn = rows.getColumnIndex("name")
            while (rows.moveToNext()) columns.add(rows.getString(nameColumn))
        }
        if (!columns.contains("favorite")) {
            db.execSQL("ALTER TABLE media ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
        }
    }

    private fun createCleanupHistoryTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS cleanup_runs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_ms INTEGER NOT NULL,
                finished_ms INTEGER NOT NULL DEFAULT 0,
                folder_name TEXT NOT NULL,
                folder_uri TEXT NOT NULL,
                total_files INTEGER NOT NULL DEFAULT 0,
                deleted_count INTEGER NOT NULL DEFAULT 0,
                failed_count INTEGER NOT NULL DEFAULT 0,
                freed_bytes INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'running'
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS cleanup_run_files (
                run_id INTEGER NOT NULL,
                file_uri TEXT NOT NULL,
                file_name TEXT NOT NULL,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL,
                error TEXT NOT NULL DEFAULT '',
                PRIMARY KEY(run_id, file_uri)
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS cleanup_runs_time_idx ON cleanup_runs(id DESC)")
    }

    private fun createArrangeTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS arrange_plans (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_ms INTEGER NOT NULL,
                scope_source TEXT NOT NULL DEFAULT '',
                scope_label TEXT NOT NULL DEFAULT '',
                suffix_tag INTEGER NOT NULL DEFAULT 1,
                suffix_place INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'building',
                file_count INTEGER NOT NULL DEFAULT 0,
                folder_count INTEGER NOT NULL DEFAULT 0,
                moved_count INTEGER NOT NULL DEFAULT 0,
                failed_count INTEGER NOT NULL DEFAULT 0,
                folders_created INTEGER NOT NULL DEFAULT 0,
                error TEXT NOT NULL DEFAULT ''
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS arrange_plan_items (
                plan_id INTEGER NOT NULL,
                media_uri TEXT NOT NULL,
                source_tree TEXT NOT NULL DEFAULT '',
                origin_dir TEXT NOT NULL DEFAULT '',
                folder_position INTEGER NOT NULL DEFAULT 1,
                target_folder TEXT NOT NULL,
                moved INTEGER NOT NULL DEFAULT 0,
                move_error TEXT NOT NULL DEFAULT '',
                new_uri TEXT NOT NULL DEFAULT '',
                PRIMARY KEY(plan_id, media_uri)
            )""".trimIndent()
        )
        addArrangeMoveColumns(db)
        db.execSQL("CREATE INDEX IF NOT EXISTS arrange_items_plan_idx ON arrange_plan_items(plan_id, folder_position)")
        db.execSQL("CREATE INDEX IF NOT EXISTS arrange_items_group_idx ON arrange_plan_items(plan_id, origin_dir, target_folder)")
        db.execSQL("CREATE INDEX IF NOT EXISTS arrange_items_moved_idx ON arrange_plan_items(plan_id, moved)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS arrange_folders (
                plan_id INTEGER NOT NULL,
                position INTEGER NOT NULL,
                name TEXT NOT NULL,
                file_count INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(plan_id, position)
            )""".trimIndent()
        )
    }

    private fun addArrangeMoveColumns(db: SQLiteDatabase) {
        val planColumns = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(arrange_plans)", null).use { rows ->
            val nameColumn = rows.getColumnIndex("name")
            while (rows.moveToNext()) planColumns.add(rows.getString(nameColumn))
        }
        if (planColumns.isNotEmpty()) {
            if (!planColumns.contains("moved_count")) {
                db.execSQL("ALTER TABLE arrange_plans ADD COLUMN moved_count INTEGER NOT NULL DEFAULT 0")
            }
            if (!planColumns.contains("failed_count")) {
                db.execSQL("ALTER TABLE arrange_plans ADD COLUMN failed_count INTEGER NOT NULL DEFAULT 0")
            }
            if (!planColumns.contains("folders_created")) {
                db.execSQL("ALTER TABLE arrange_plans ADD COLUMN folders_created INTEGER NOT NULL DEFAULT 0")
            }
            if (!planColumns.contains("error")) {
                db.execSQL("ALTER TABLE arrange_plans ADD COLUMN error TEXT NOT NULL DEFAULT ''")
            }
        }
        val itemColumns = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(arrange_plan_items)", null).use { rows ->
            val nameColumn = rows.getColumnIndex("name")
            while (rows.moveToNext()) itemColumns.add(rows.getString(nameColumn))
        }
        if (itemColumns.isNotEmpty()) {
            if (!itemColumns.contains("source_tree")) {
                db.execSQL("ALTER TABLE arrange_plan_items ADD COLUMN source_tree TEXT NOT NULL DEFAULT ''")
            }
            if (!itemColumns.contains("moved")) {
                db.execSQL("ALTER TABLE arrange_plan_items ADD COLUMN moved INTEGER NOT NULL DEFAULT 0")
            }
            if (!itemColumns.contains("move_error")) {
                db.execSQL("ALTER TABLE arrange_plan_items ADD COLUMN move_error TEXT NOT NULL DEFAULT ''")
            }
            if (!itemColumns.contains("new_uri")) {
                db.execSQL("ALTER TABLE arrange_plan_items ADD COLUMN new_uri TEXT NOT NULL DEFAULT ''")
            }
        }
    }

    private fun createScreensaverTables(db: SQLiteDatabase) {
        val columns = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(media)", null).use { rows ->
            val nameColumn = rows.getColumnIndex("name")
            while (rows.moveToNext()) columns.add(rows.getString(nameColumn))
        }
        if (!columns.contains("sensitive")) {
            db.execSQL("ALTER TABLE media ADD COLUMN sensitive INTEGER NOT NULL DEFAULT 0")
        }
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
                visual_hash TEXT,
                similarity_indexed INTEGER NOT NULL DEFAULT 0,
                similarity_error TEXT NOT NULL DEFAULT '',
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
        db.execSQL("CREATE INDEX IF NOT EXISTS video_scenes_similarity_idx ON video_scenes(similarity_indexed, id)")
        db.execSQL("INSERT OR IGNORE INTO archive_settings(setting_key, int_value) VALUES('video_scenes_paused', 0)")
    }

    private fun createSimilarityTables(db: SQLiteDatabase) {
        ensureColumn(db, "video_scenes", "visual_hash", "TEXT")
        ensureColumn(db, "video_scenes", "similarity_indexed", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(db, "video_scenes", "similarity_error", "TEXT NOT NULL DEFAULT ''")
        db.execSQL("CREATE INDEX IF NOT EXISTS video_scenes_similarity_idx ON video_scenes(similarity_indexed, id)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS similarity_media (
                media_uri TEXT PRIMARY KEY NOT NULL,
                exact_hash TEXT,
                visual_hash TEXT,
                latitude REAL,
                longitude REAL,
                complete INTEGER NOT NULL DEFAULT 0,
                error TEXT NOT NULL DEFAULT '',
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS similarity_media_hash_idx ON similarity_media(exact_hash)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS similarity_assets (
                asset_id TEXT PRIMARY KEY NOT NULL,
                asset_type TEXT NOT NULL,
                media_uri TEXT NOT NULL,
                scene_id INTEGER,
                timestamp_ms INTEGER NOT NULL DEFAULT 0,
                visual_hash TEXT NOT NULL,
                exact_hash TEXT,
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE,
                FOREIGN KEY(scene_id) REFERENCES video_scenes(id) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS similarity_assets_type_media_idx ON similarity_assets(asset_type, media_uri)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS similarity_bands (
                asset_id TEXT NOT NULL,
                band_index INTEGER NOT NULL,
                band_value TEXT NOT NULL,
                PRIMARY KEY(asset_id, band_index),
                FOREIGN KEY(asset_id) REFERENCES similarity_assets(asset_id) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS similarity_bands_lookup_idx ON similarity_bands(band_index, band_value, asset_id)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS similarity_groups (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                group_type TEXT NOT NULL
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS similarity_group_items (
                group_id INTEGER NOT NULL,
                asset_id TEXT NOT NULL,
                PRIMARY KEY(group_id, asset_id),
                FOREIGN KEY(group_id) REFERENCES similarity_groups(id) ON DELETE CASCADE,
                FOREIGN KEY(asset_id) REFERENCES similarity_assets(asset_id) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS similarity_group_items_asset_idx ON similarity_group_items(asset_id)")
    }

    private fun createSlideshowTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS slideshow_state (
                source_key TEXT PRIMARY KEY NOT NULL,
                current_position INTEGER NOT NULL DEFAULT 0,
                media_uri TEXT NOT NULL DEFAULT '',
                interval_seconds INTEGER NOT NULL DEFAULT 10,
                random_order INTEGER NOT NULL DEFAULT 0,
                updated_ms INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS slideshow_items (
                source_key TEXT NOT NULL,
                position INTEGER NOT NULL,
                media_uri TEXT NOT NULL,
                PRIMARY KEY(source_key, position),
                UNIQUE(source_key, media_uri),
                FOREIGN KEY(media_uri) REFERENCES media(uri) ON DELETE CASCADE
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS slideshow_items_media_idx ON slideshow_items(media_uri)")
    }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, definition: String) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameColumn = cursor.getColumnIndex("name")
            nameColumn >= 0 && buildList {
                while (cursor.moveToNext()) add(cursor.getString(nameColumn))
            }.contains(column)
        }
        if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
    }

    private fun createPeopleTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE people (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL DEFAULT '',
                centroid BLOB,
                centroid_model INTEGER NOT NULL DEFAULT 0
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
                embedding BLOB,
                embedding_model INTEGER NOT NULL DEFAULT 0,
                geometry BLOB,
                quality REAL NOT NULL DEFAULT 0,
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
        // کلیدهای «dir:…» نقطهٔ ادامهٔ فهرست‌سازی پوشه‌ها هستند و در اینجا نباید به‌عنوان
        // دستهٔ MediaStore خوانده شوند.
        "SELECT state_key FROM scan_state WHERE done=0 AND state_key IN ('images','videos') " +
            "ORDER BY CASE state_key WHEN 'images' THEN 0 ELSE 1 END LIMIT 1",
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

    /** پس از دادن دسترسی یا افزودن رسانهٔ تازه، اسکن افزایشی MediaStore از آخرین شناسه ادامه پیدا می‌کند. */
    fun resumeMediaStoreScan() {
        runCatching {
            writableDatabase.execSQL(
                "UPDATE scan_state SET done=0 WHERE state_key IN ('images', 'videos')"
            )
        }
    }

    fun hasMediaStoreSource(): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM sources WHERE uri=? LIMIT 1",
        arrayOf(MEDIA_STORE_SOURCE)
    ).use { it.moveToFirst() }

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

    /** درج دسته‌ای رسانه‌ها در یک تراکنش تا اسکن ده‌ها هزار فایل سریع انجام شود. */
    fun upsertMediaBatch(entries: List<MediaEntry>) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            entries.forEach { entry ->
                db.insertWithOnConflict(
                    "media",
                    null,
                    ContentValues().apply {
                        put("uri", entry.uri)
                        put("name", entry.name)
                        put("mime_type", entry.mimeType)
                        put("date_taken", entry.dateTaken)
                        put("duration_ms", entry.durationMs)
                        put("size_bytes", entry.sizeBytes)
                        put("width", entry.width)
                        put("height", entry.height)
                        put("source", entry.source)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun nextUnanalyzed(): MediaEntry? {
        // مسیر سریع برای صف اصلی: رسانه‌های تحلیل‌نشده به ترتیب تاریخ، با ایندکس media_pending_idx.
        readableDatabase.rawQuery(
            "SELECT $MEDIA_COLUMNS FROM media m WHERE m.analyzed=0 ORDER BY m.date_taken ASC LIMIT 1",
            null
        ).use { cursor -> if (cursor.moveToFirst()) return cursor.toMediaEntry() }
        // رسانه‌هایی که باید دوباره تحلیل شوند (نسخهٔ مدل تغییر کرده یا چهره‌ها ناقص‌اند).
        return readableDatabase.rawQuery(
            """SELECT $MEDIA_COLUMNS FROM media m
                WHERE m.analyzed=1 AND (m.faces_indexed=0 OR m.face_embedding_model<>? OR m.label_model<>?)
                ORDER BY CASE WHEN EXISTS (
                    SELECT 1 FROM person_faces f WHERE f.media_uri=m.uri AND f.reviewed=1
                ) THEN 0 ELSE 1 END, m.date_taken ASC LIMIT 1""",
            arrayOf(
                FACE_EMBEDDING_MODEL_VERSION.toString(),
                VISUAL_LABEL_MODEL_VERSION.toString()
            )
        ).use { cursor -> if (cursor.moveToFirst()) cursor.toMediaEntry() else null }
    }

    fun markAnalyzed(
        uri: String,
        faces: List<DetectedFace>,
        labels: List<Pair<String, Float>>,
        labelsDeferred: Boolean = false
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            persistFaceDetections(db, uri, faces)
            writeAutoLabels(db, uri, labels)
            db.update(
                "media",
                ContentValues().apply {
                    put("analyzed", 1)
                    put("analysis_error", "")
                    // در دور اول فقط چهره‌ها تحلیل می‌شوند؛ label_model صفر می‌ماند تا
                    // برچسب‌گذاری در دور دوم (بعد از چهره‌های کل آرشیو) انجام شود.
                    put("label_model", if (labelsDeferred) 0 else VISUAL_LABEL_MODEL_VERSION)
                },
                "uri=?",
                arrayOf(uri)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markLabelsIndexed(uri: String, labels: List<Pair<String, Float>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // برچسب‌های دستی (اطمینان ۱-) از پاک‌سازی اسکن دوباره محفوظ می‌مانند.
            writeAutoLabels(db, uri, labels)
            db.update(
                "media",
                ContentValues().apply {
                    put("analyzed", 1)
                    put("analysis_error", "")
                    put("label_model", VISUAL_LABEL_MODEL_VERSION)
                },
                "uri=?",
                arrayOf(uri)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun writeAutoLabels(db: SQLiteDatabase, uri: String, labels: List<Pair<String, Float>>) {
        db.delete("tags", "media_uri=? AND confidence>=0", arrayOf(uri))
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
    }

    /** برچسب‌های هر رسانه برای نمایش روی کلیپ. */
    fun labelsFor(mediaUris: List<String>): Map<String, List<String>> {
        if (mediaUris.isEmpty()) return emptyMap()
        val result = HashMap<String, List<String>>()
        mediaUris.distinct().chunked(200).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            readableDatabase.rawQuery(
                "SELECT media_uri, label FROM tags WHERE media_uri IN ($placeholders)",
                chunk.toTypedArray()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val uri = cursor.getString(0)
                    val current = result[uri] ?: emptyList()
                    result[uri] = current + cursor.getString(1)
                }
            }
        }
        return result
    }

    fun mediaLabelModel(uri: String): Int = readableDatabase.rawQuery(
        "SELECT label_model FROM media WHERE uri=?",
        arrayOf(uri)
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else VISUAL_LABEL_MODEL_VERSION }

    fun markLabelsFailed(uri: String, reason: String) {
        writableDatabase.update(
            "media",
            ContentValues().apply {
                put("label_model", VISUAL_LABEL_MODEL_VERSION)
                put("analysis_error", reason.take(180))
            },
            "uri=?",
            arrayOf(uri)
        )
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

    private data class PersistedFace(
        val id: Long,
        val reviewed: Boolean,
        val embedding: FloatArray?,
        val geometry: FloatArray?,
        val quality: Float
    )

    private fun persistFaceDetections(db: SQLiteDatabase, uri: String, detections: List<DetectedFace>) {
        val dateTaken = db.rawQuery(
            "SELECT date_taken FROM media WHERE uri=?",
            arrayOf(uri)
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else 0L }
        val existing = db.rawQuery(
            """SELECT id, left_norm, top_norm, right_norm, bottom_norm, person_id, reviewed
                FROM person_faces WHERE media_uri=?""",
            arrayOf(uri)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ExistingFace(
                            cursor.getLong(0),
                            cursor.getFloat(1),
                            cursor.getFloat(2),
                            cursor.getFloat(3),
                            cursor.getFloat(4),
                            cursor.getLong(5),
                            cursor.getInt(6) != 0
                        )
                    )
                }
            }
        }.toMutableList()

        val persisted = mutableListOf<PersistedFace>()
        detections.forEach { detection ->
            val bounds = DetectedFace(
                detection.left.coerceIn(0f, 1f),
                detection.top.coerceIn(0f, 1f),
                detection.right.coerceIn(0f, 1f),
                detection.bottom.coerceIn(0f, 1f)
            )
            if (bounds.right <= bounds.left || bounds.bottom <= bounds.top) return@forEach

            val embedding = detection.embedding?.let { normalizeEmbedding(it) }
            val geometry = detection.geometry?.takeIf { values ->
                values.size == GEOMETRY_DIMENSIONS && values.all { it.isFinite() }
            }
            val quality = detection.quality.coerceIn(0f, 1f)
            val model = if (embedding != null) detection.embeddingModel else 0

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
                        put("quality", quality)
                        if (embedding != null) {
                            put("embedding", floatsToBlob(embedding))
                            put("embedding_model", model)
                        }
                        if (geometry != null) put("geometry", floatsToBlob(geometry))
                    },
                    "id=?",
                    arrayOf(match.id.toString())
                )
                existing.remove(match)
                persisted.add(PersistedFace(match.id, match.reviewed, embedding, geometry, quality))
            } else {
                val personId = db.insert("people", null, ContentValues())
                if (personId >= 0) {
                    val faceId = db.insert(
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
                            put("quality", quality)
                            if (embedding != null) {
                                put("embedding", floatsToBlob(embedding))
                                put("embedding_model", model)
                            }
                            if (geometry != null) put("geometry", floatsToBlob(geometry))
                        }
                    )
                    if (faceId >= 0) {
                        persisted.add(PersistedFace(faceId, false, embedding, geometry, quality))
                    }
                }
            }
        }

        val affectedRemovedPeople = mutableSetOf<Long>()
        existing.forEach { stale ->
            if (!stale.reviewed) {
                db.delete("person_faces", "id=?", arrayOf(stale.id.toString()))
                affectedRemovedPeople.add(stale.personId)
            }
        }
        deleteEmptyPeople(db)
        affectedRemovedPeople.forEach { personId -> recomputePersonCentroid(db, personId) }
        deleteEmptyPeople(db)

        val reviewedPeopleToRefresh = mutableSetOf<Long>()
        persisted.forEach { face ->
            val embedding = face.embedding
            if (embedding != null) {
                if (face.reviewed) {
                    personIdOfFace(db, face.id)?.let { reviewedPeopleToRefresh.add(it) }
                } else {
                    assignFaceToCluster(db, face.id, embedding, face.geometry, dateTaken)
                }
            }
        }
        reviewedPeopleToRefresh.forEach { personId -> recomputePersonCentroid(db, personId) }

        val faceCount = db.rawQuery(
            "SELECT COUNT(*) FROM person_faces WHERE media_uri=?",
            arrayOf(uri)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        db.update(
            "media",
            ContentValues().apply {
                put("face_count", faceCount)
                put("faces_indexed", 1)
                // پس از یک بار تحلیل، نسخهٔ مدل ثبت می‌شود تا چهره‌ای که بردار هویتش
                // ساخته نشد صف تحلیل را برای همیشه در حلقهٔ بی‌پایان نگه ندارد.
                put("face_embedding_model", FACE_EMBEDDING_MODEL_VERSION)
            },
            "uri=?",
            arrayOf(uri)
        )
    }

    private fun assignFaceToCluster(
        db: SQLiteDatabase,
        faceId: Long,
        embedding: FloatArray,
        geometry: FloatArray?,
        dateTaken: Long
    ) {
        val currentPersonId = personIdOfFace(db, faceId) ?: return
        recomputePersonCentroid(db, currentPersonId)

        val candidates = db.rawQuery(
            "SELECT id, centroid, centroid_model FROM people WHERE id<>?",
            arrayOf(currentPersonId.toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val personId = cursor.getLong(0)
                    val model = cursor.getInt(2)
                    val centroid = if (cursor.isNull(1)) null else blobToFloats(cursor.getBlob(1))
                    if (centroid != null && model == FACE_EMBEDDING_MODEL_VERSION) {
                        add(
                            FaceAssignmentCandidate(
                                personId = personId,
                                centroidSimilarity = cosineSimilarity(embedding, centroid)
                            )
                        )
                    }
                }
            }
        }
            .sortedByDescending { it.centroidSimilarity }
            .take(CANDIDATE_LIMIT)

        val bestMatch = candidates.asSequence()
            .mapNotNull { candidate ->
                bestExemplarMatch(db, candidate.personId, faceId, embedding, geometry, dateTaken)
            }
            .maxByOrNull { it.similarity }
            ?: return

        db.update(
            "person_faces",
            ContentValues().apply {
                put("person_id", bestMatch.personId)
                put("confidence", bestMatch.similarity)
            },
            "id=?",
            arrayOf(faceId.toString())
        )
        deleteEmptyPeople(db)
        recomputePersonCentroid(db, bestMatch.personId)
        recomputePersonCentroid(db, currentPersonId)
    }

    private fun bestExemplarMatch(
        db: SQLiteDatabase,
        personId: Long,
        queryFaceId: Long,
        embedding: FloatArray,
        geometry: FloatArray?,
        queryDateTaken: Long
    ): FaceMatch? {
        var strongMatch: FaceMatch? = null
        var possibleMatch: FaceMatch? = null
        db.rawQuery(
            """SELECT f.embedding, f.geometry, m.date_taken
                FROM person_faces f JOIN media m ON m.uri=f.media_uri
                WHERE f.person_id=? AND f.id<>? AND f.embedding IS NOT NULL AND f.embedding_model=?
                ORDER BY f.quality DESC, f.id DESC LIMIT ?""",
            arrayOf(
                personId.toString(),
                queryFaceId.toString(),
                FACE_EMBEDDING_MODEL_VERSION.toString(),
                EXEMPLAR_LIMIT.toString()
            )
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val exemplar = blobToFloats(cursor.getBlob(0)) ?: continue
                val exemplarGeometry = if (cursor.isNull(1)) null else blobToFloats(cursor.getBlob(1))
                val exemplarDate = cursor.getLong(2)
                val similarity = cosineSimilarity(embedding, exemplar)
                val gapYears = FaceMatchPolicy.ageGapYears(queryDateTaken, exemplarDate)
                when (FaceMatchPolicy.evaluate(similarity, gapYears, geometry, exemplarGeometry)) {
                    FaceMatchPolicy.MatchLevel.STRONG -> {
                        if (strongMatch == null || similarity > strongMatch.similarity) {
                            strongMatch = FaceMatch(personId, similarity)
                        }
                    }
                    FaceMatchPolicy.MatchLevel.POSSIBLE -> {
                        if (possibleMatch == null || similarity > possibleMatch.similarity) {
                            possibleMatch = FaceMatch(personId, similarity)
                        }
                    }
                    FaceMatchPolicy.MatchLevel.NONE -> Unit
                }
            }
        }
        return strongMatch ?: possibleMatch
    }

    private fun recomputePersonCentroid(db: SQLiteDatabase, personId: Long) {
        val sum = FloatArray(FACE_EMBEDDING_DIMENSIONS)
        var count = 0
        db.rawQuery(
            "SELECT embedding FROM person_faces WHERE person_id=? AND embedding IS NOT NULL AND embedding_model=?",
            arrayOf(personId.toString(), FACE_EMBEDDING_MODEL_VERSION.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val unit = blobToFloats(cursor.getBlob(0))?.let { normalizeEmbedding(it) } ?: continue
                for (i in sum.indices) sum[i] += unit[i]
                count++
            }
        }
        val centroid = if (count == 0) null else normalizeEmbedding(sum)
        if (centroid == null) {
            db.update(
                "people",
                ContentValues().apply {
                    putNull("centroid")
                    put("centroid_model", 0)
                },
                "id=?",
                arrayOf(personId.toString())
            )
        } else {
            db.update(
                "people",
                ContentValues().apply {
                    put("centroid", floatsToBlob(centroid))
                    put("centroid_model", FACE_EMBEDDING_MODEL_VERSION)
                },
                "id=?",
                arrayOf(personId.toString())
            )
        }
    }

    private fun personIdOfFace(db: SQLiteDatabase, faceId: Long): Long? = db.rawQuery(
        "SELECT person_id FROM person_faces WHERE id=?",
        arrayOf(faceId.toString())
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    private fun normalizeEmbedding(values: FloatArray): FloatArray? {
        if (values.size != FACE_EMBEDDING_DIMENSIONS) return null
        var squaredSum = 0.0
        for (value in values) {
            if (!value.isFinite()) return null
            squaredSum += value * value
        }
        val norm = sqrt(squaredSum).toFloat()
        if (norm <= 1e-8f) return null
        return FloatArray(values.size) { values[it] / norm }
    }

    private fun cosineSimilarity(first: FloatArray, second: FloatArray): Float {
        if (first.size != second.size || first.isEmpty()) return 0f
        var dot = 0.0
        var firstSquared = 0.0
        var secondSquared = 0.0
        for (i in first.indices) {
            val a = first[i]
            val b = second[i]
            dot += a * b
            firstSquared += a * a
            secondSquared += b * b
        }
        val denominator = sqrt(firstSquared) * sqrt(secondSquared)
        return if (denominator > 1e-8) (dot / denominator).toFloat() else 0f
    }

    private fun floatsToBlob(values: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (value in values) buffer.putFloat(value)
        return buffer.array()
    }

    private fun blobToFloats(blob: ByteArray?): FloatArray? {
        if (blob == null || blob.isEmpty() || blob.size % 4 != 0) return null
        val buffer = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
        val values = FloatArray(blob.size / 4)
        for (i in values.indices) values[i] = buffer.float
        return values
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
                put("face_embedding_model", FACE_EMBEDDING_MODEL_VERSION)
                put("label_model", VISUAL_LABEL_MODEL_VERSION)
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
                AVG(CASE WHEN f.confidence>0 THEN f.confidence ELSE NULL END),
                pf.id, pf.media_uri, m.name, pf.left_norm, pf.top_norm, pf.right_norm,
                pf.bottom_norm, pf.person_id, pf.confidence, pf.reviewed
                FROM people p JOIN person_faces f ON f.person_id=p.id
                LEFT JOIN person_faces pf ON pf.id = (
                    SELECT id FROM person_faces WHERE person_id=p.id ORDER BY reviewed ASC, id ASC LIMIT 1
                )
                LEFT JOIN media m ON m.uri=pf.media_uri
                GROUP BY p.id ORDER BY 4 DESC, p.id DESC LIMIT ? OFFSET ?""",
            arrayOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val preview = if (cursor.isNull(5) || cursor.isNull(7)) {
                        null
                    } else {
                        PersonFace(
                            id = cursor.getLong(5),
                            mediaUri = cursor.getString(6),
                            mediaName = cursor.getString(7),
                            left = cursor.getFloat(8),
                            top = cursor.getFloat(9),
                            right = cursor.getFloat(10),
                            bottom = cursor.getFloat(11),
                            personId = cursor.getLong(12),
                            confidence = cursor.getFloat(13),
                            reviewed = cursor.getInt(14) != 0
                        )
                    }
                    add(
                        PersonCluster(
                            id = cursor.getLong(0),
                            name = cursor.getString(1),
                            faceCount = cursor.getInt(2),
                            reviewCount = cursor.getInt(3),
                            preview = preview,
                            averageConfidence = if (cursor.isNull(4)) 0f else cursor.getFloat(4)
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
            val sourcePeople = personIdsForFaces(db, faceIds)
            updateFaceSet(db, faceIds, targetPersonId, reviewed = true)
            deleteEmptyPeople(db)
            recomputePersonCentroid(db, targetPersonId)
            sourcePeople.forEach { personId -> recomputePersonCentroid(db, personId) }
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
            val sourcePeople = personIdsForFaces(db, faceIds)
            val newPersonId = db.insert("people", null, ContentValues())
            if (newPersonId >= 0) {
                // The user chose this split deliberately, so automatic matching must not undo it.
                updateFaceSet(db, faceIds, newPersonId, reviewed = true)
                deleteEmptyPeople(db)
                recomputePersonCentroid(db, newPersonId)
                sourcePeople.forEach { personId -> recomputePersonCentroid(db, personId) }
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
            recomputePersonCentroid(db, targetPersonId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun personIdsForFaces(db: SQLiteDatabase, faceIds: List<Long>): Set<Long> {
        if (faceIds.isEmpty()) return emptySet()
        val placeholders = faceIds.joinToString(",") { "?" }
        return db.rawQuery(
            "SELECT DISTINCT person_id FROM person_faces WHERE id IN ($placeholders)",
            faceIds.map { it.toString() }.toTypedArray()
        ).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getLong(0))
            }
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
            "image" -> where += "m.mime_type >= 'image/' AND m.mime_type < 'image0'"
            "video" -> where += "m.mime_type >= 'video/' AND m.mime_type < 'video0'"
        }

        val safeLimit = limit.coerceAtLeast(1)
        val sql = """SELECT $MEDIA_COLUMNS FROM media m
            WHERE ${where.joinToString(" AND ").ifBlank { "1=1" }}
            ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?"""
        args += listOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        val rawEntries = readRawMediaEntries(sql, args.toTypedArray())
        val entries = attachLabels(rawEntries.take(safeLimit))
        val peopleByUri = peopleForUris(entries.map { it.uri })
        val rows = entries.map { entry ->
            val matchedTags = entry.labels.filter { label ->
                (criteria.label != null && label.equals(criteria.label, ignoreCase = true)) ||
                    (query.isNotEmpty() && label.contains(query, ignoreCase = true))
            }
            val matchedPeople = (peopleByUri[entry.uri] ?: emptyList())
                .filter { person ->
                    criteria.personId == person.first ||
                        (query.isNotEmpty() && person.second.contains(query, ignoreCase = true))
                }
                .map { it.second }
            SearchMediaResult(
                entry = entry,
                matchedTags = matchedTags,
                matchedPeople = matchedPeople,
                matchedByFileName = query.isNotEmpty() && entry.name.contains(query, ignoreCase = true)
            )
        }
        return SearchMediaPage(rows, rawEntries.size > safeLimit)
    }

    private fun peopleForUris(uris: List<String>): Map<String, List<Pair<Long, String>>> {
        if (uris.isEmpty()) return emptyMap()
        val peopleByUri = HashMap<String, MutableList<Pair<Long, String>>>()
        uris.distinct().chunked(200).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            readableDatabase.rawQuery(
                """SELECT DISTINCT f.media_uri, p.id, p.name FROM person_faces f
                    JOIN people p ON p.id=f.person_id
                    WHERE f.media_uri IN ($placeholders) AND TRIM(p.name)<>''
                    ORDER BY p.name COLLATE NOCASE""",
                chunk.toTypedArray()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    peopleByUri.getOrPut(cursor.getString(0)) { mutableListOf() }
                        .add(cursor.getLong(1) to cursor.getString(2))
                }
            }
        }
        return peopleByUri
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

    fun mediaPage(offset: Int = 0, limit: Int = 200): MediaPage = readMediaRows(
        """SELECT $MEDIA_COLUMNS FROM media m
            ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf((limit.coerceAtLeast(1) + 1).toString(), offset.coerceAtLeast(0).toString()),
        limit
    )

    /**
     * Keyset pagination for the main gallery: avoids the growing OFFSET scan on huge archives.
     */
    fun mediaPageAfter(afterDateTaken: Long, afterUri: String, limit: Int = 200): MediaPage {
        val safeLimit = limit.coerceAtLeast(1)
        val sameDate = readRawMediaEntries(
            """SELECT $MEDIA_COLUMNS FROM media m
                WHERE m.date_taken=? AND m.uri>? ORDER BY m.uri ASC LIMIT ?""",
            arrayOf(afterDateTaken.toString(), afterUri, (safeLimit + 1).toString())
        )
        if (sameDate.size > safeLimit) {
            return MediaPage(attachLabels(sameDate.take(safeLimit)), hasMore = true)
        }
        val remaining = safeLimit + 1 - sameDate.size
        val older = readRawMediaEntries(
            """SELECT $MEDIA_COLUMNS FROM media m
                WHERE m.date_taken<? ORDER BY m.date_taken DESC, m.uri ASC LIMIT ?""",
            arrayOf(afterDateTaken.toString(), remaining.toString())
        )
        val combined = ArrayList<MediaEntry>(sameDate.size + older.size)
        combined.addAll(sameDate)
        combined.addAll(older)
        return MediaPage(
            entries = attachLabels(combined.take(safeLimit)),
            hasMore = combined.size > safeLimit
        )
    }

    private fun readRawMediaEntries(sql: String, args: Array<String>): List<MediaEntry> =
        readableDatabase.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toMediaEntry())
            }
        }

    private fun readMediaRows(sql: String, args: Array<String>, limit: Int): MediaPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readRawMediaEntries(sql, args)
        return MediaPage(
            entries = attachLabels(rows.take(safeLimit)),
            hasMore = rows.size > safeLimit
        )
    }

    private fun attachLabels(entries: List<MediaEntry>): List<MediaEntry> {
        if (entries.isEmpty()) return entries
        val labelsByUri = labelsForUris(entries.map { it.uri })
        if (labelsByUri.isEmpty()) return entries
        return entries.map { entry ->
            val labels = labelsByUri[entry.uri]
            if (labels == null) entry else entry.copy(labels = labels)
        }
    }

    private fun labelsForUris(uris: List<String>): Map<String, List<String>> {
        if (uris.isEmpty()) return emptyMap()
        val labelsByUri = HashMap<String, MutableList<String>>()
        uris.distinct().chunked(200).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            readableDatabase.rawQuery(
                "SELECT media_uri, label FROM tags WHERE media_uri IN ($placeholders)",
                chunk.toTypedArray()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    labelsByUri.getOrPut(cursor.getString(0)) { mutableListOf() }.add(cursor.getString(1))
                }
            }
        }
        return labelsByUri
    }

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

    /** افزودن گروهی چند رسانه به یک مجموعه در یک تراکنش. */
    fun addManyToCollection(collectionId: Long, mediaUris: List<String>) {
        if (mediaUris.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            mediaUris.forEach { uri ->
                db.insertWithOnConflict(
                    "collection_media",
                    null,
                    ContentValues().apply {
                        put("collection_id", collectionId)
                        put("media_uri", uri)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** رسانه‌هایی که نسخهٔ اضافی گروه‌های مشابه/تکراری‌اند؛ از هر گروه یک نماینده باقی می‌ماند. */
    fun similarDuplicateUris(): Set<String> {
        val redundant = mutableSetOf<String>()
        val exactRepresentatives = mutableSetOf<String>()
        readableDatabase.rawQuery(
            """SELECT sm.exact_hash, sm.media_uri
                FROM similarity_media sm JOIN media m ON m.uri=sm.media_uri
                WHERE sm.complete=1 AND sm.exact_hash IS NOT NULL
                ORDER BY m.date_taken DESC, sm.media_uri ASC""",
            null
        ).use { cursor ->
            val seen = HashMap<String, String>()
            while (cursor.moveToNext()) {
                val hash = cursor.getString(0) ?: continue
                val uri = cursor.getString(1) ?: continue
                val representative = seen.getOrPut(hash) { uri }
                if (representative == uri) exactRepresentatives.add(uri) else redundant.add(uri)
            }
        }
        val groups = LinkedHashMap<Long, LinkedHashSet<String>>()
        readableDatabase.rawQuery(
            """SELECT g.id, a.media_uri
                FROM similarity_groups g
                JOIN similarity_group_items gi ON gi.group_id=g.id
                JOIN similarity_assets a ON a.asset_id=gi.asset_id
                WHERE g.group_type IN ('similar_photo', 'similar_video_scene')
                ORDER BY g.id ASC, a.media_uri ASC""",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val groupId = cursor.getLong(0)
                val uri = cursor.getString(1) ?: continue
                groups.getOrPut(groupId) { LinkedHashSet() }.add(uri)
            }
        }
        groups.values.forEach { uris ->
            val candidates = uris.filter { it !in redundant }
            if (candidates.size <= 1) return@forEach
            val keep = candidates.firstOrNull { it in exactRepresentatives } ?: candidates.first()
            candidates.forEach { uri ->
                if (uri != keep && uri !in exactRepresentatives) redundant.add(uri)
            }
        }
        return redundant
    }

    fun mediaInCollectionPage(collectionId: Long, offset: Int = 0, limit: Int = 200): MediaPage = readMediaRows(
        """SELECT $MEDIA_COLUMNS FROM media m
            JOIN collection_media cm ON cm.media_uri=m.uri
            WHERE cm.collection_id=? ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf(collectionId.toString(), (limit.coerceAtLeast(1) + 1).toString(), offset.coerceAtLeast(0).toString()),
        limit
    )

    private fun readMediaPage(sql: String, args: Array<String>, limit: Int): MediaPage = readMediaRows(sql, args, limit)

    fun counts(): ArchiveCounts {
        val mediaCount = scalar("SELECT COUNT(*) FROM media")
        val pendingAnalysis = scalar(
            "SELECT COUNT(*) FROM media INDEXED BY media_analysis_state_idx WHERE analyzed=0 OR faces_indexed=0 OR face_embedding_model<>$FACE_EMBEDDING_MODEL_VERSION OR label_model<>$VISUAL_LABEL_MODEL_VERSION"
        )
        val pendingDirs = scalar("SELECT COUNT(*) FROM scan_dirs WHERE scanned=0")
        val pendingStore = scalar("SELECT COUNT(*) FROM scan_state WHERE done=0 AND state_key IN ('images','videos')")
        val faces = scalar("SELECT COUNT(*) FROM person_faces")
        val people = scalar("SELECT COUNT(*) FROM people p WHERE EXISTS(SELECT 1 FROM person_faces f WHERE f.person_id=p.id)")
        return ArchiveCounts(mediaCount, pendingAnalysis, pendingDirs + pendingStore, faces, people)
    }

    /** شمار رسانه‌ها و صف تحلیل هر منبع (دستگاه یا هر پوشهٔ USB) برای نمایش در رابط. */
    fun sourceProgress(): List<SourceProgressRow> = readableDatabase.rawQuery(
        """SELECT source, COUNT(*),
            SUM(CASE WHEN analyzed=0 OR faces_indexed=0
                OR face_embedding_model<>$FACE_EMBEDDING_MODEL_VERSION
                OR label_model<>$VISUAL_LABEL_MODEL_VERSION THEN 1 ELSE 0 END)
            FROM media GROUP BY source ORDER BY COUNT(*) DESC""",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(SourceProgressRow("", cursor.getString(0), cursor.getInt(1), cursor.getInt(2)))
            }
        }
    }

    /** منبعی که فهرست‌سازی آن در جریان است (اولین پوشهٔ فهرست‌نشده). */
    fun nextUnscannedSource(): String? = readableDatabase.rawQuery(
        "SELECT source_uri FROM scan_dirs WHERE scanned=0 LIMIT 1",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    fun hasPendingWork(): Boolean {
        val pendingAnalysis = scalar(
            "SELECT EXISTS(SELECT 1 FROM media INDEXED BY media_analysis_state_idx WHERE analyzed=0 OR faces_indexed=0 " +
                "OR face_embedding_model<>$FACE_EMBEDDING_MODEL_VERSION " +
                "OR label_model<>$VISUAL_LABEL_MODEL_VERSION)"
        )
        if (pendingAnalysis > 0) return true
        val pendingScan = scalar("SELECT EXISTS(SELECT 1 FROM scan_dirs WHERE scanned=0)") +
            scalar("SELECT EXISTS(SELECT 1 FROM scan_state WHERE done=0 AND state_key IN ('images','videos'))")
        if (pendingScan > 0) return true
        val pendingScenes = !isVideoSceneProcessingPaused() && scalar(
            """SELECT EXISTS(SELECT 1 FROM media m LEFT JOIN video_scene_state s ON s.media_uri=m.uri
                WHERE m.mime_type >= 'video/' AND m.mime_type < 'video0'
                AND COALESCE(s.complete, 0)=0)"""
        ) > 0
        if (pendingScenes) return true
        val pendingSimilarityMedia = scalar(
            "SELECT (SELECT COUNT(*) FROM media) > (SELECT COUNT(*) FROM similarity_media WHERE complete=1)"
        ) > 0
        if (pendingSimilarityMedia) return true
        return scalar("SELECT EXISTS(SELECT 1 FROM video_scenes WHERE similarity_indexed=0)") > 0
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

    /** حالت پردازش سنگین: اگر کاربر آن را متوقف کرده باشد، کارگرها تا شروع دوباره کار نمی‌کنند. */
    fun heavyProcessingEnabled(): Boolean = readableDatabase.rawQuery(
        "SELECT int_value FROM archive_settings WHERE setting_key='heavy_processing_enabled'",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) != 0 else true }

    fun setHeavyProcessingEnabled(enabled: Boolean) {
        writableDatabase.insertWithOnConflict(
            "archive_settings",
            null,
            ContentValues().apply {
                put("setting_key", "heavy_processing_enabled")
                put("int_value", if (enabled) 1 else 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun videoSceneProgress(): VideoSceneProgress {
        val totalVideos = scalar("SELECT COUNT(*) FROM media WHERE mime_type >= 'video/' AND mime_type < 'video0'")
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
            WHERE m.mime_type >= 'video/' AND m.mime_type < 'video0' AND COALESCE(s.complete, 0)=0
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
        val mediaRows = ArrayList<MediaEntry>()
        val extras = ArrayList<VideoSceneExtra>()
        readableDatabase.rawQuery(
            """SELECT $MEDIA_COLUMNS,
                (SELECT COUNT(*) FROM video_scenes v WHERE v.media_uri=m.uri),
                COALESCE(s.complete, 0), COALESCE(s.next_sample_ms, 0), COALESCE(s.error, '')
                FROM media m LEFT JOIN video_scene_state s ON s.media_uri=m.uri
                WHERE m.mime_type >= 'video/' AND m.mime_type < 'video0'
                ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
            arrayOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                mediaRows.add(cursor.toMediaEntry())
                extras.add(
                    VideoSceneExtra(
                        sceneCount = cursor.getInt(14),
                        complete = cursor.getInt(15) != 0,
                        nextSampleMs = cursor.getLong(16),
                        error = cursor.getString(17)
                    )
                )
            }
        }
        val pageEntries = attachLabels(mediaRows.take(safeLimit))
        val rows = pageEntries.mapIndexed { index, entry ->
            val extra = extras[index]
            VideoSceneVideo(
                media = entry,
                sceneCount = extra.sceneCount,
                complete = extra.complete,
                nextSampleMs = extra.nextSampleMs,
                error = extra.error
            )
        }
        return VideoSceneVideosPage(rows, mediaRows.size > safeLimit)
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

    fun nextSimilarityMediaTask(): SimilarityMediaTask? = readableDatabase.rawQuery(
        """SELECT m.uri, m.mime_type FROM media m LEFT JOIN similarity_media s ON s.media_uri=m.uri
            WHERE s.media_uri IS NULL OR s.complete=0
            ORDER BY CASE WHEN m.mime_type >= 'image/' AND m.mime_type < 'image0' THEN 0 ELSE 1 END,
                m.date_taken ASC, m.uri ASC LIMIT 1""",
        null
    ).use { cursor ->
        if (cursor.moveToFirst()) SimilarityMediaTask(cursor.getString(0), cursor.getString(1)) else null
    }

    fun nextSimilaritySceneTask(): SimilaritySceneTask? = readableDatabase.rawQuery(
        """SELECT id, media_uri, timestamp_ms, thumbnail_path FROM video_scenes
            WHERE similarity_indexed=0 ORDER BY id ASC LIMIT 1""",
        null
    ).use { cursor ->
        if (cursor.moveToFirst()) {
            SimilaritySceneTask(cursor.getLong(0), cursor.getString(1), cursor.getLong(2), cursor.getString(3))
        } else {
            null
        }
    }

    fun similarityProgress(): SimilarityProgress = SimilarityProgress(
        totalMedia = scalar("SELECT COUNT(*) FROM media"),
        indexedMedia = scalar("SELECT COUNT(*) FROM similarity_media WHERE complete=1"),
        totalScenes = scalar("SELECT COUNT(*) FROM video_scenes"),
        indexedScenes = scalar("SELECT COUNT(*) FROM video_scenes WHERE similarity_indexed=1")
    )

    fun recordSimilarityMedia(
        mediaUri: String,
        exactHash: String?,
        visualHash: String?,
        latitude: Double?,
        longitude: Double?
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "similarity_media",
                null,
                ContentValues().apply {
                    put("media_uri", mediaUri)
                    if (exactHash == null) putNull("exact_hash") else put("exact_hash", exactHash)
                    if (visualHash == null) putNull("visual_hash") else put("visual_hash", visualHash)
                    if (latitude == null) putNull("latitude") else put("latitude", latitude)
                    if (longitude == null) putNull("longitude") else put("longitude", longitude)
                    put("complete", 1)
                    put("error", "")
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            if (visualHash != null) {
                storeSimilarityAsset(
                    db = db,
                    assetId = "photo:$mediaUri",
                    assetType = "similar_photo",
                    mediaUri = mediaUri,
                    sceneId = null,
                    timestampMs = 0L,
                    visualHash = visualHash,
                    exactHash = exactHash
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markSimilarityMediaFailed(mediaUri: String, reason: String) {
        writableDatabase.insertWithOnConflict(
            "similarity_media",
            null,
            ContentValues().apply {
                put("media_uri", mediaUri)
                put("complete", 1)
                put("error", reason.take(180))
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun recordSimilarVideoScene(sceneId: Long, visualHash: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val scene = db.rawQuery(
                "SELECT media_uri, timestamp_ms FROM video_scenes WHERE id=?",
                arrayOf(sceneId.toString())
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) to cursor.getLong(1) else null
            } ?: return
            db.update(
                "video_scenes",
                ContentValues().apply {
                    put("visual_hash", visualHash)
                    put("similarity_indexed", 1)
                    put("similarity_error", "")
                },
                "id=?",
                arrayOf(sceneId.toString())
            )
            storeSimilarityAsset(
                db = db,
                assetId = "scene:$sceneId",
                assetType = "similar_video_scene",
                mediaUri = scene.first,
                sceneId = sceneId,
                timestampMs = scene.second,
                visualHash = visualHash,
                exactHash = null
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markVideoSceneSimilarityFailed(sceneId: Long, reason: String) {
        writableDatabase.update(
            "video_scenes",
            ContentValues().apply {
                put("similarity_indexed", 1)
                put("similarity_error", reason.take(180))
            },
            "id=?",
            arrayOf(sceneId.toString())
        )
    }

    private fun storeSimilarityAsset(
        db: SQLiteDatabase,
        assetId: String,
        assetType: String,
        mediaUri: String,
        sceneId: Long?,
        timestampMs: Long,
        visualHash: String,
        exactHash: String?
    ) {
        val candidates = findSimilarityCandidates(db, assetId, assetType, visualHash)
            .filter { candidate ->
                hammingDistance(candidate.visualHash, visualHash) <= SIMILARITY_HAMMING_THRESHOLD &&
                    !(exactHash != null && exactHash == candidate.exactHash)
            }
        db.insertWithOnConflict(
            "similarity_assets",
            null,
            ContentValues().apply {
                put("asset_id", assetId)
                put("asset_type", assetType)
                put("media_uri", mediaUri)
                if (sceneId == null) putNull("scene_id") else put("scene_id", sceneId)
                put("timestamp_ms", timestampMs)
                put("visual_hash", visualHash)
                if (exactHash == null) putNull("exact_hash") else put("exact_hash", exactHash)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
        for (band in 0 until SIMILARITY_BAND_COUNT) {
            db.insertWithOnConflict(
                "similarity_bands",
                null,
                ContentValues().apply {
                    put("asset_id", assetId)
                    put("band_index", band)
                    put("band_value", visualHash.substring(band * 2, band * 2 + 2))
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
        if (candidates.isEmpty()) return

        val candidateGroups = candidates.associate { candidate ->
            candidate.assetId to similarityGroupForAsset(db, candidate.assetId, assetType)
        }
        val existingGroups = candidateGroups.values.filterNotNull().distinct()
        val groupId = if (existingGroups.isEmpty()) {
            db.insert("similarity_groups", null, ContentValues().apply { put("group_type", assetType) })
        } else {
            val primary = existingGroups.minOrNull()!!
            existingGroups.filter { it != primary }.forEach { other ->
                db.update(
                    "similarity_group_items",
                    ContentValues().apply { put("group_id", primary) },
                    "group_id=?",
                    arrayOf(other.toString())
                )
                db.delete("similarity_groups", "id=?", arrayOf(other.toString()))
            }
            primary
        }
        if (groupId < 0L) return
        candidates.forEach { candidate ->
            if (candidateGroups[candidate.assetId] == null) {
                db.insertWithOnConflict(
                    "similarity_group_items",
                    null,
                    ContentValues().apply {
                        put("group_id", groupId)
                        put("asset_id", candidate.assetId)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
        }
        db.insertWithOnConflict(
            "similarity_group_items",
            null,
            ContentValues().apply {
                put("group_id", groupId)
                put("asset_id", assetId)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    private fun findSimilarityCandidates(
        db: SQLiteDatabase,
        assetId: String,
        assetType: String,
        visualHash: String
    ): List<SimilarityCandidate> {
        val bands = (0 until SIMILARITY_BAND_COUNT).joinToString(" OR ") { "(b.band_index=? AND b.band_value=?)" }
        val args = mutableListOf(assetType)
        for (band in 0 until SIMILARITY_BAND_COUNT) {
            args.add(band.toString())
            args.add(visualHash.substring(band * 2, band * 2 + 2))
        }
        args.add(assetId)
        return db.rawQuery(
            """SELECT DISTINCT a.asset_id, a.visual_hash, a.exact_hash
                FROM similarity_bands b JOIN similarity_assets a ON a.asset_id=b.asset_id
                WHERE a.asset_type=? AND ($bands) AND a.asset_id<>?""",
            args.toTypedArray()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        SimilarityCandidate(
                            assetId = cursor.getString(0),
                            visualHash = cursor.getString(1),
                            exactHash = if (cursor.isNull(2)) null else cursor.getString(2)
                        )
                    )
                }
            }
        }
    }

    private fun similarityGroupForAsset(db: SQLiteDatabase, assetId: String, groupType: String): Long? =
        db.rawQuery(
            """SELECT gi.group_id FROM similarity_group_items gi
                JOIN similarity_groups g ON g.id=gi.group_id
                WHERE gi.asset_id=? AND g.group_type=? LIMIT 1""",
            arrayOf(assetId, groupType)
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    private fun hammingDistance(first: String, second: String): Int = try {
        java.lang.Long.bitCount(
            java.lang.Long.parseUnsignedLong(first, 16) xor java.lang.Long.parseUnsignedLong(second, 16)
        )
    } catch (_: NumberFormatException) {
        Int.MAX_VALUE
    }

    fun similarGroupKeyForMedia(mediaUri: String): SimilarGroupKey? {
        val exact = readableDatabase.rawQuery(
            """SELECT 'exact_photo' AS kind, 'exact:' || sm.exact_hash AS group_key
                FROM similarity_media sm
                WHERE sm.media_uri=? AND sm.complete=1 AND sm.exact_hash IS NOT NULL
                  AND (SELECT COUNT(*) FROM similarity_media sm2
                       WHERE sm2.complete=1 AND sm2.exact_hash=sm.exact_hash) > 1""",
            arrayOf(mediaUri)
        ).use { cursor -> if (cursor.moveToFirst()) SimilarGroupKey(cursor.getString(0), cursor.getString(1)) else null }
        if (exact != null) return exact
        return readableDatabase.rawQuery(
            """SELECT g.group_type, CAST(g.id AS TEXT) FROM similarity_groups g
                JOIN similarity_group_items gi ON gi.group_id=g.id
                JOIN similarity_assets a ON a.asset_id=gi.asset_id
                WHERE a.media_uri=? LIMIT 1""",
            arrayOf(mediaUri)
        ).use { cursor -> if (cursor.moveToFirst()) SimilarGroupKey(cursor.getString(0), cursor.getString(1)) else null }
    }

    fun similarMediaGroupsPage(offset: Int = 0, limit: Int = 16): SimilarMediaGroupsPage {
        val safeLimit = limit.coerceAtLeast(1)
        val groupRows = readableDatabase.rawQuery(
            """SELECT group_key, group_type, item_count FROM (
                SELECT 'exact:' || exact_hash AS group_key, 'exact_photo' AS group_type,
                    COUNT(*) AS item_count, MIN(media_uri) AS sort_key
                FROM similarity_media WHERE complete=1 AND exact_hash IS NOT NULL
                GROUP BY exact_hash HAVING COUNT(*) > 1
                UNION ALL
                SELECT CAST(g.id AS TEXT) AS group_key, g.group_type AS group_type,
                    COUNT(DISTINCT gi.asset_id) AS item_count, MIN(a.media_uri) AS sort_key
                FROM similarity_groups g
                JOIN similarity_group_items gi ON gi.group_id=g.id
                JOIN similarity_assets a ON a.asset_id=gi.asset_id
                GROUP BY g.id, g.group_type
            ) ORDER BY group_type ASC, item_count DESC, sort_key ASC, group_key ASC LIMIT ? OFFSET ?""",
            arrayOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(Triple(cursor.getString(0), cursor.getString(1), cursor.getInt(2)))
            }
        }
        val groups = groupRows.take(safeLimit).map { (id, kind, _) ->
            SimilarMediaGroup(id = id, kind = kind, items = similarMediaGroupItems(id, kind))
        }
        return SimilarMediaGroupsPage(groups, groupRows.size > safeLimit)
    }

    private fun similarMediaGroupItems(groupId: String, groupType: String): List<SimilarMediaItem> {
        val mediaColumns = """m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed"""
        val sql: String
        val args: Array<String>
        if (groupType == "exact_photo") {
            sql = """SELECT $mediaColumns, NULL, 0, NULL, sm.exact_hash, sm.latitude, sm.longitude
                FROM similarity_media sm JOIN media m ON m.uri=sm.media_uri
                LEFT JOIN tags t ON t.media_uri=m.uri
                WHERE sm.complete=1 AND sm.exact_hash=? GROUP BY m.uri
                ORDER BY m.date_taken DESC, m.uri ASC"""
            args = arrayOf(groupId.removePrefix("exact:"))
        } else {
            sql = """SELECT $mediaColumns, a.scene_id, COALESCE(v.timestamp_ms, 0), v.thumbnail_path,
                    sm.exact_hash, sm.latitude, sm.longitude
                FROM similarity_group_items gi
                JOIN similarity_groups g ON g.id=gi.group_id
                JOIN similarity_assets a ON a.asset_id=gi.asset_id
                JOIN media m ON m.uri=a.media_uri
                LEFT JOIN video_scenes v ON v.id=a.scene_id
                LEFT JOIN similarity_media sm ON sm.media_uri=m.uri
                LEFT JOIN tags t ON t.media_uri=m.uri
                WHERE gi.group_id=? AND g.group_type=?
                GROUP BY a.asset_id ORDER BY m.date_taken DESC, v.timestamp_ms ASC, m.uri ASC"""
            args = arrayOf(groupId, groupType)
        }
        return readableDatabase.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        SimilarMediaItem(
                            media = cursor.toMediaEntry(),
                            sceneId = if (cursor.isNull(14)) null else cursor.getLong(14),
                            timestampMs = cursor.getLong(15),
                            thumbnailPath = if (cursor.isNull(16)) null else cursor.getString(16),
                            exactHash = if (cursor.isNull(17)) null else cursor.getString(17),
                            latitude = if (cursor.isNull(18)) null else cursor.getDouble(18),
                            longitude = if (cursor.isNull(19)) null else cursor.getDouble(19)
                        )
                    )
                }
            }
        }
    }

    private fun createBackupTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS backup_selection (
                media_uri TEXT PRIMARY KEY NOT NULL,
                added_ms INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS backup_queue (
                media_uri TEXT PRIMARY KEY NOT NULL,
                kind TEXT NOT NULL,
                done INTEGER NOT NULL DEFAULT 0,
                error TEXT NOT NULL DEFAULT ''
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS backup_queue_kind_idx ON backup_queue(kind, done)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS backup_manifest (
                path TEXT PRIMARY KEY NOT NULL,
                kind TEXT NOT NULL,
                media_uri TEXT NOT NULL DEFAULT '',
                file_name TEXT NOT NULL DEFAULT '',
                mime_type TEXT NOT NULL DEFAULT '',
                size_bytes INTEGER NOT NULL DEFAULT 0,
                sha256 TEXT NOT NULL DEFAULT '',
                verified INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS backup_state (
                state_key TEXT PRIMARY KEY NOT NULL,
                phase TEXT NOT NULL DEFAULT 'idle',
                dest_tree_uri TEXT NOT NULL DEFAULT '',
                backup_dir_uri TEXT NOT NULL DEFAULT '',
                media_total INTEGER NOT NULL DEFAULT 0,
                media_done INTEGER NOT NULL DEFAULT 0,
                media_failed INTEGER NOT NULL DEFAULT 0,
                thumb_total INTEGER NOT NULL DEFAULT 0,
                thumb_done INTEGER NOT NULL DEFAULT 0,
                thumb_failed INTEGER NOT NULL DEFAULT 0,
                verify_total INTEGER NOT NULL DEFAULT 0,
                verified_files INTEGER NOT NULL DEFAULT 0,
                failed_files INTEGER NOT NULL DEFAULT 0,
                current_label TEXT NOT NULL DEFAULT '',
                error TEXT NOT NULL DEFAULT '',
                cancel INTEGER NOT NULL DEFAULT 0,
                started_ms INTEGER NOT NULL DEFAULT 0,
                updated_ms INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS backup_settings (
                setting_key TEXT PRIMARY KEY NOT NULL,
                text_value TEXT NOT NULL DEFAULT ''
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS backup_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dest_tree_uri TEXT NOT NULL,
                dir_uri TEXT NOT NULL,
                started_ms INTEGER NOT NULL,
                finished_ms INTEGER NOT NULL,
                media_count INTEGER NOT NULL DEFAULT 0,
                thumb_count INTEGER NOT NULL DEFAULT 0,
                verified_files INTEGER NOT NULL DEFAULT 0,
                failed_files INTEGER NOT NULL DEFAULT 0,
                cancelled INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL(
            "INSERT OR IGNORE INTO backup_state(state_key, phase) VALUES('current', 'idle')"
        )
    }

    fun setBackupDestination(treeUri: String) {
        writableDatabase.insertWithOnConflict(
            "backup_settings",
            null,
            ContentValues().apply {
                put("setting_key", "dest_tree_uri")
                put("text_value", treeUri)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
        writableDatabase.update(
            "backup_state",
            ContentValues().apply { put("dest_tree_uri", treeUri) },
            "state_key='current'",
            null
        )
    }

    fun backupDestination(): String = readableDatabase.rawQuery(
        "SELECT text_value FROM backup_settings WHERE setting_key='dest_tree_uri'",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else "" }

    fun requestBackup() {
        writableDatabase.insertWithOnConflict(
            "backup_settings",
            null,
            ContentValues().apply {
                put("setting_key", "backup_requested")
                put("text_value", "1")
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun clearBackupRequest() {
        writableDatabase.delete("backup_settings", "setting_key='backup_requested'", null)
    }

    fun isBackupRequested(): Boolean {
        if (backupDestination().isBlank()) {
            writableDatabase.delete("backup_settings", "setting_key='backup_requested'", null)
            return false
        }
        return readableDatabase.rawQuery(
            "SELECT text_value FROM backup_settings WHERE setting_key='backup_requested'",
            null
        ).use { cursor -> cursor.moveToFirst() && cursor.getString(0) == "1" }
    }

    fun backupState(): BackupState = readableDatabase.rawQuery(
        """SELECT phase, dest_tree_uri, backup_dir_uri, media_total, media_done, media_failed,
            thumb_total, thumb_done, thumb_failed, verified_files, failed_files, verify_total,
            current_label, error, cancel, started_ms, updated_ms
            FROM backup_state WHERE state_key='current'""",
        null
    ).use { cursor ->
        if (cursor.moveToFirst()) {
            BackupState(
                phase = cursor.getString(0),
                destTreeUri = cursor.getString(1),
                backupDirUri = cursor.getString(2),
                mediaTotal = cursor.getInt(3),
                mediaDone = cursor.getInt(4),
                mediaFailed = cursor.getInt(5),
                thumbTotal = cursor.getInt(6),
                thumbDone = cursor.getInt(7),
                thumbFailed = cursor.getInt(8),
                verifiedFiles = cursor.getInt(9),
                failedFiles = cursor.getInt(10),
                verifyTotal = cursor.getInt(11),
                currentLabel = cursor.getString(12),
                error = cursor.getString(13),
                cancelled = cursor.getInt(14) != 0,
                startedMs = cursor.getLong(15),
                updatedMs = cursor.getLong(16)
            )
        } else {
            BackupState()
        }
    }

    private fun updateBackupState(values: ContentValues) {
        values.put("updated_ms", System.currentTimeMillis())
        writableDatabase.update("backup_state", values, "state_key='current'", null)
    }

    fun cancelBackup() {
        updateBackupState(ContentValues().apply { put("cancel", 1) })
    }

    fun beginBackupRun(destTreeUri: String, mediaTotal: Int, thumbTotal: Int) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("backup_queue", null, null)
            writableDatabase.delete("backup_manifest", null, null)
            writableDatabase.execSQL(
                """INSERT INTO backup_queue(media_uri, kind, done, error)
                    SELECT uri, 'media', 0, '' FROM backup_selection
                    UNION ALL
                    SELECT uri, 'thumb', 0, '' FROM media"""
            )
            updateBackupState(
                ContentValues().apply {
                    put("phase", "preparing")
                    put("dest_tree_uri", destTreeUri)
                    put("backup_dir_uri", "")
                    put("media_total", mediaTotal)
                    put("media_done", 0)
                    put("media_failed", 0)
                    put("thumb_total", thumbTotal)
                    put("thumb_done", 0)
                    put("thumb_failed", 0)
                    put("verify_total", 0)
                    put("verified_files", 0)
                    put("failed_files", 0)
                    put("current_label", "")
                    put("error", "")
                    put("cancel", 0)
                    put("started_ms", System.currentTimeMillis())
                }
            )
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun setBackupPhase(phase: String, label: String = "") {
        updateBackupState(
            ContentValues().apply {
                put("phase", phase)
                put("current_label", label)
                if (phase != "idle" && phase != "done" && phase != "failed") put("error", "")
            }
        )
    }

    fun setBackupDir(dirUri: String) {
        updateBackupState(ContentValues().apply { put("backup_dir_uri", dirUri) })
    }

    fun setBackupVerifyTotal(total: Int) {
        updateBackupState(ContentValues().apply { put("verify_total", total) })
    }

    fun setBackupError(reason: String) {
        updateBackupState(
            ContentValues().apply {
                put("phase", "failed")
                put("error", reason.take(180))
            }
        )
    }

    fun isBackupCancelRequested(): Boolean = readableDatabase.rawQuery(
        "SELECT cancel FROM backup_state WHERE state_key='current'",
        null
    ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) != 0 }

    fun finishBackupRun(cancelled: Boolean, errorMessage: String) {
        val state = backupState()
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insert(
                "backup_history",
                null,
                ContentValues().apply {
                    put("dest_tree_uri", state.destTreeUri)
                    put("dir_uri", state.backupDirUri)
                    put("started_ms", state.startedMs)
                    put("finished_ms", System.currentTimeMillis())
                    put("media_count", state.mediaDone)
                    put("thumb_count", state.thumbDone)
                    put("verified_files", state.verifiedFiles)
                    put("failed_files", state.failedFiles)
                    put("cancelled", if (cancelled) 1 else 0)
                }
            )
            db.delete("backup_queue", null, null)
            updateBackupState(
                ContentValues().apply {
                    put("phase", "idle")
                    put("current_label", "")
                    put("cancel", 0)
                    put("error", errorMessage)
                    if (!cancelled) put("backup_dir_uri", "")
                }
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun nextBackupQueueBatch(kind: String, limit: Int): List<String> = readableDatabase.rawQuery(
        "SELECT media_uri FROM backup_queue WHERE kind=? AND done=0 ORDER BY media_uri LIMIT ?",
        arrayOf(kind, limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun markBackupQueueDone(uri: String, kind: String, error: String) {
        writableDatabase.update(
            "backup_queue",
            ContentValues().apply {
                put("done", 1)
                put("error", error.take(180))
            },
            "media_uri=? AND kind=?",
            arrayOf(uri, kind)
        )
        val failed = error.isNotBlank()
        val column = when (kind) {
            "media" -> if (failed) "media_failed" else "media_done"
            else -> if (failed) "thumb_failed" else "thumb_done"
        }
        val db = writableDatabase
        db.execSQL("UPDATE backup_state SET $column=$column+1 WHERE state_key='current'")
    }

    fun pendingBackupQueueCount(kind: String): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM backup_queue WHERE kind=? AND done=0",
        arrayOf(kind)
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun pendingVerifyCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM backup_manifest WHERE verified=0",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun deleteBackupManifestKind(kind: String) {
        writableDatabase.delete("backup_manifest", "kind=?", arrayOf(kind))
    }

    fun mediaByUri(uri: String): MediaEntry? = readableDatabase.rawQuery(
        """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed
            FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
            WHERE m.uri=? GROUP BY m.uri""",
        arrayOf(uri)
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toMediaEntry() else null }

    fun removeMediaEntry(uri: String): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val removed = db.delete("media", "uri=?", arrayOf(uri)) > 0
            if (removed) {
                db.delete("backup_selection", "media_uri=?", arrayOf(uri))
                db.execSQL(
                    """DELETE FROM similarity_groups WHERE id IN (
                        SELECT g.id FROM similarity_groups g
                        LEFT JOIN similarity_group_items gi ON gi.group_id=g.id
                        GROUP BY g.id HAVING COUNT(DISTINCT gi.asset_id)<2
                    )""".trimIndent()
                )
            }
            db.setTransactionSuccessful()
            return removed
        } finally {
            db.endTransaction()
        }
    }

    fun tagsForMedia(uri: String): List<Pair<String, Float>> = readableDatabase.rawQuery(
        "SELECT label, confidence FROM tags WHERE media_uri=? ORDER BY confidence DESC, label",
        arrayOf(uri)
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getFloat(1))
        }
    }

    fun mediaCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM media",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /**
     * یک صفحهٔ کوچک از فهرست آرشیو با برچسب‌ها؛ برای نوشتن جریانیِ کاتالوگ به‌کار
     * می‌رود تا کل آرشیوِ چند ده هزار فایلی هرگز یک‌جا در حافظه نباشد.
     */
    fun catalogPage(offset: Int, limit: Int): List<CatalogMedia> {
        val safeLimit = limit.coerceAtLeast(1)
        return readableDatabase.rawQuery(
            """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
                m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
                COALESCE(GROUP_CONCAT(t.label || ':' || t.confidence, '|'), ''), m.faces_indexed
                FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
                GROUP BY m.uri ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
            arrayOf(safeLimit.toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val entry = cursor.toMediaEntry()
                    val tags = cursor.getString(12).takeIf { it.isNotBlank() }
                        ?.split('|')
                        ?.mapNotNull { part ->
                            val pieces = part.split(':', limit = 2)
                            if (pieces.size == 2) {
                                val label = pieces[0]
                                val confidence = pieces[1].toFloatOrNull() ?: return@mapNotNull null
                                label to confidence
                            } else null
                        }
                        .orEmpty()
                    add(CatalogMedia(entry, tags))
                }
            }
        }
    }

    fun backupManifestPage(kind: String, offset: Int, limit: Int): List<BackupManifestItem> = readableDatabase.rawQuery(
        """SELECT path, kind, media_uri, file_name, mime_type, size_bytes, sha256, verified
            FROM backup_manifest WHERE kind=? ORDER BY path LIMIT ? OFFSET ?""",
        arrayOf(kind, limit.toString(), offset.coerceAtLeast(0).toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.toBackupManifestItem())
        }
    }

    fun backupManifestCount(kind: String): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM backup_manifest WHERE kind=?",
        arrayOf(kind)
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun insertBackupManifestItem(item: BackupManifestItem) {
        writableDatabase.insertWithOnConflict(
            "backup_manifest",
            null,
            ContentValues().apply {
                put("path", item.path)
                put("kind", item.kind)
                put("media_uri", item.mediaUri)
                put("file_name", item.fileName)
                put("mime_type", item.mimeType)
                put("size_bytes", item.sizeBytes)
                put("sha256", item.sha256)
                put("verified", 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun nextBackupVerifyBatch(limit: Int): List<BackupManifestItem> = readableDatabase.rawQuery(
        """SELECT path, kind, media_uri, file_name, mime_type, size_bytes, sha256, verified
            FROM backup_manifest WHERE verified=0 ORDER BY path LIMIT ?""",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.toBackupManifestItem())
        }
    }

    fun markBackupVerified(path: String, ok: Boolean) {
        writableDatabase.update(
            "backup_manifest",
            ContentValues().apply { put("verified", if (ok) 1 else -1) },
            "path=?",
            arrayOf(path)
        )
        val column = if (ok) "verified_files" else "failed_files"
        writableDatabase.execSQL("UPDATE backup_state SET $column=$column+1 WHERE state_key='current'")
    }

    fun verifiedBackupCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM backup_manifest WHERE verified=1",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun allBackupManifestItems(): List<BackupManifestItem> = readableDatabase.rawQuery(
        """SELECT path, kind, media_uri, file_name, mime_type, size_bytes, sha256, verified
            FROM backup_manifest ORDER BY path""",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.toBackupManifestItem())
        }
    }

    private fun android.database.Cursor.toBackupManifestItem(): BackupManifestItem = BackupManifestItem(
        path = getString(0),
        kind = getString(1),
        mediaUri = getString(2),
        fileName = getString(3),
        mimeType = getString(4),
        sizeBytes = getLong(5),
        sha256 = getString(6),
        verified = getInt(7) == 1
    )

    fun toggleBackupSelection(mediaUri: String) {
        val exists = readableDatabase.rawQuery(
            "SELECT 1 FROM backup_selection WHERE media_uri=?",
            arrayOf(mediaUri)
        ).use { it.moveToFirst() }
        if (exists) {
            writableDatabase.delete("backup_selection", "media_uri=?", arrayOf(mediaUri))
        } else {
            writableDatabase.insertWithOnConflict(
                "backup_selection",
                null,
                ContentValues().apply {
                    put("media_uri", mediaUri)
                    put("added_ms", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }
    }

    fun clearBackupSelection() {
        writableDatabase.delete("backup_selection", null, null)
    }

    fun backupSelectionCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM backup_selection",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun backupSelectionPage(offset: Int = 0, limit: Int = 60): BackupSelectionPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
                m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
                COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed,
                (SELECT 1 FROM backup_selection s WHERE s.media_uri=m.uri)
                FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
                GROUP BY m.uri ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
            arrayOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.toMediaEntry() to (cursor.getInt(14) != 0))
                }
            }
        }
        return BackupSelectionPage(
            entries = rows.take(safeLimit).map { it.first },
            selectedUris = rows.filter { it.second }.map { it.first.uri }.toSet(),
            selectedCount = backupSelectionCount(),
            hasMore = rows.size > safeLimit
        )
    }

    fun backupHistory(limit: Int = 3): List<BackupHistoryEntry> = readableDatabase.rawQuery(
        """SELECT id, dir_uri, started_ms, finished_ms, media_count, thumb_count,
            verified_files, failed_files, cancelled FROM backup_history
            ORDER BY id DESC LIMIT ?""",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    BackupHistoryEntry(
                        id = cursor.getLong(0),
                        dirUri = cursor.getString(1),
                        startedMs = cursor.getLong(2),
                        finishedMs = cursor.getLong(3),
                        mediaCount = cursor.getInt(4),
                        thumbCount = cursor.getInt(5),
                        verifiedFiles = cursor.getInt(6),
                        failedFiles = cursor.getInt(7),
                        cancelled = cursor.getInt(8) != 0
                    )
                )
            }
        }
    }

    private fun createPlaceTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS places (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                created_ms INTEGER NOT NULL,
                address TEXT NOT NULL DEFAULT '',
                geocoded_ms INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        ensureColumn(db, "places", "address", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(db, "places", "geocoded_ms", "INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS geocode_cache (
                cell TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                address TEXT NOT NULL,
                created_ms INTEGER NOT NULL
            )""".trimIndent()
        )
        addMediaPlaceColumns(db)
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS place_suggestions (
                media_uri TEXT PRIMARY KEY NOT NULL,
                place_id INTEGER NOT NULL,
                status INTEGER NOT NULL DEFAULT 0
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS media_place_idx ON media(place_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS media_place_scanned_idx ON media(place_scanned)")
    }

    private fun upgradePlaceDetails(db: SQLiteDatabase) {
        ensureColumn(db, "places", "address", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(db, "places", "geocoded_ms", "INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS geocode_cache (
                cell TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                address TEXT NOT NULL,
                created_ms INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL("UPDATE places SET geocoded_ms=0")
    }

    private fun addMediaPlaceColumns(db: SQLiteDatabase) {
        val columns = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(media)", null).use { rows ->
            while (rows.moveToNext()) columns.add(rows.getString(1))
        }
        if (!columns.contains("place_scanned")) {
            db.execSQL("ALTER TABLE media ADD COLUMN place_scanned INTEGER NOT NULL DEFAULT 0")
        }
        if (!columns.contains("latitude")) db.execSQL("ALTER TABLE media ADD COLUMN latitude REAL")
        if (!columns.contains("longitude")) db.execSQL("ALTER TABLE media ADD COLUMN longitude REAL")
        if (!columns.contains("place_id")) db.execSQL("ALTER TABLE media ADD COLUMN place_id INTEGER")
    }

    fun placeProgress(): PlaceProgress {
        val totalPlaces = scalar("SELECT COUNT(*) FROM places")
        val imagesTotal = scalar(
            "SELECT COUNT(*) FROM media WHERE mime_type >= 'image/' AND mime_type < 'image0'"
        )
        val imagesScanned = scalar(
            "SELECT COUNT(*) FROM media WHERE mime_type >= 'image/' AND mime_type < 'image0' AND place_scanned=1"
        )
        val imagesLocated = scalar("SELECT COUNT(*) FROM media WHERE place_scanned=1 AND latitude IS NOT NULL")
        val assignedCount = scalar("SELECT COUNT(*) FROM media WHERE place_id IS NOT NULL")
        val pendingAssign = scalar(
            "SELECT COUNT(*) FROM media WHERE place_scanned=1 AND latitude IS NOT NULL AND place_id IS NULL"
        )
        val pendingSuggest = if (totalPlaces == 0) {
            0
        } else {
            scalar(
                """SELECT COUNT(*) FROM media m WHERE m.place_scanned=1 AND m.latitude IS NULL
                    AND m.place_id IS NULL AND m.date_taken>0 AND NOT EXISTS (
                        SELECT 1 FROM place_suggestions s WHERE s.media_uri=m.uri
                    )"""
            )
        }
        return PlaceProgress(
            imagesTotal = imagesTotal,
            imagesScanned = imagesScanned,
            imagesLocated = imagesLocated,
            assignedCount = assignedCount,
            pendingAssign = pendingAssign,
            pendingSuggest = pendingSuggest,
            totalPlaces = totalPlaces
        )
    }

    fun pendingPlacesWork(): Boolean {
        val progress = placeProgress()
        return progress.isWorking || placesNeedingGeocodeCount() > 0
    }

    fun nextPlaceExifBatch(limit: Int): List<String> = readableDatabase.rawQuery(
        "SELECT uri FROM media WHERE mime_type >= 'image/' AND mime_type < 'image0' AND place_scanned=0 ORDER BY uri LIMIT ?",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun markPlaceScanned(uri: String, latitude: Double?, longitude: Double?) {
        val values = ContentValues().apply {
            put("place_scanned", 1)
            if (latitude != null && longitude != null) {
                put("latitude", latitude)
                put("longitude", longitude)
            } else {
                putNull("latitude")
                putNull("longitude")
            }
        }
        writableDatabase.update("media", values, "uri=? AND place_scanned=0", arrayOf(uri))
    }

    fun nextPlaceClusterBatch(limit: Int): List<Pair<String, Pair<Double, Double>>> = readableDatabase.rawQuery(
        """SELECT uri, latitude, longitude FROM media
            WHERE place_scanned=1 AND latitude IS NOT NULL AND place_id IS NULL
            ORDER BY date_taken ASC, uri LIMIT ?""",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(cursor.getString(0) to Pair(cursor.getDouble(1), cursor.getDouble(2)))
            }
        }
    }

    fun assignPlace(mediaUri: String, placeId: Long) {
        writableDatabase.update(
            "media",
            ContentValues().apply { put("place_id", placeId) },
            "uri=? AND place_id IS NULL",
            arrayOf(mediaUri)
        )
    }

    fun deletePlace(placeId: Long) {
        writableDatabase.delete("places", "id=?", arrayOf(placeId.toString()))
    }

    fun createPlace(name: String, address: String, latitude: Double, longitude: Double): Long {
        return writableDatabase.insert(
            "places",
            null,
            ContentValues().apply {
                put("name", name)
                put("address", address)
                put("latitude", latitude)
                put("longitude", longitude)
                put("created_ms", System.currentTimeMillis())
                // نشانی دقیق‌تر در مرحلهٔ بعدی (Geocoder/Nominatim) تکمیل می‌شود.
                put("geocoded_ms", 0)
            }
        )
    }

    fun updatePlaceDetails(placeId: Long, name: String, address: String) {
        val values = ContentValues().apply {
            put("name", name)
            put("address", address)
            put("geocoded_ms", System.currentTimeMillis())
        }
        runCatching { writableDatabase.update("places", values, "id=?", arrayOf(placeId.toString())) }
    }

    fun markPlaceGeocodeAttempted(placeId: Long) {
        runCatching {
            writableDatabase.update(
                "places",
                ContentValues().apply { put("geocoded_ms", System.currentTimeMillis()) },
                "id=?",
                arrayOf(placeId.toString())
            )
        }
    }

    /** مکان‌هایی که هنوز نشانی فارسی دقیق برایشان ثبت نشده تا در پس‌زمینه تکمیل شوند. */
    fun nextPlacesNeedingGeocode(limit: Int): List<Triple<Long, Double, Double>> = readableDatabase.rawQuery(
        "SELECT id, latitude, longitude FROM places WHERE geocoded_ms=0 ORDER BY id LIMIT ?",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(Triple(cursor.getLong(0), cursor.getDouble(1), cursor.getDouble(2)))
        }
    }

    fun placesNeedingGeocodeCount(): Int = scalar("SELECT COUNT(*) FROM places WHERE geocoded_ms=0")

    fun geocodeCacheGet(cell: String): Pair<String, String>? = readableDatabase.rawQuery(
        "SELECT name, address FROM geocode_cache WHERE cell=?",
        arrayOf(cell)
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null
    }

    fun geocodeCachePut(cell: String, name: String, address: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "geocode_cache",
                null,
                ContentValues().apply {
                    put("cell", cell)
                    put("name", name)
                    put("address", address)
                    put("created_ms", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            val count = scalar("SELECT COUNT(*) FROM geocode_cache")
            if (count > 4000) {
                db.execSQL(
                    "DELETE FROM geocode_cache WHERE cell IN (SELECT cell FROM geocode_cache ORDER BY created_ms ASC LIMIT ?)",
                    arrayOf((count - 4000).toString())
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun mediaLocationBase(mediaUri: String): MediaLocationBase? = readableDatabase.rawQuery(
        """SELECT m.latitude, m.longitude, p.name, p.address
            FROM media m LEFT JOIN places p ON p.id=m.place_id
            WHERE m.uri=? LIMIT 1""",
        arrayOf(mediaUri)
    ).use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        MediaLocationBase(
            latitude = if (cursor.isNull(0)) null else cursor.getDouble(0),
            longitude = if (cursor.isNull(1)) null else cursor.getDouble(1),
            placeName = if (cursor.isNull(2)) null else cursor.getString(2),
            placeAddress = if (cursor.isNull(3)) null else cursor.getString(3)
        )
    }

    fun placeCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM places",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    data class PlaceTimeWindow(val placeId: Long, val earliestMs: Long, val latestMs: Long)

    fun placeTimeWindows(): List<PlaceTimeWindow> = readableDatabase.rawQuery(
        """SELECT m.place_id, MIN(m.date_taken), MAX(m.date_taken)
            FROM media m WHERE m.place_id IS NOT NULL AND m.date_taken>0
            GROUP BY m.place_id""",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(PlaceTimeWindow(cursor.getLong(0), cursor.getLong(1), cursor.getLong(2)))
            }
        }
    }

    fun nextPlaceSuggestBatch(limit: Int): List<Pair<String, Long>> = readableDatabase.rawQuery(
        """SELECT uri, date_taken FROM media
            WHERE place_scanned=1 AND latitude IS NULL AND place_id IS NULL AND date_taken>0
            AND NOT EXISTS (SELECT 1 FROM place_suggestions s WHERE s.media_uri=media.uri)
            ORDER BY date_taken DESC, uri LIMIT ?""",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getLong(1))
        }
    }

    fun addPlaceSuggestion(mediaUri: String, placeId: Long) {
        writableDatabase.insertWithOnConflict(
            "place_suggestions",
            null,
            ContentValues().apply {
                put("media_uri", mediaUri)
                put("place_id", placeId)
                put("status", 0)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun recordEmptySuggestion(mediaUri: String) {
        writableDatabase.insertWithOnConflict(
            "place_suggestions",
            null,
            ContentValues().apply {
                put("media_uri", mediaUri)
                put("place_id", 0)
                put("status", 2)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun acceptPlaceSuggestion(mediaUri: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val placeId = db.rawQuery(
                "SELECT place_id FROM place_suggestions WHERE media_uri=? AND status=0",
                arrayOf(mediaUri)
            ).use { if (it.moveToFirst()) it.getLong(0) else null }
            if (placeId != null) {
                db.update("media", ContentValues().apply { put("place_id", placeId) }, "uri=?", arrayOf(mediaUri))
                db.update("place_suggestions", ContentValues().apply { put("status", 1) }, "media_uri=?", arrayOf(mediaUri))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun dismissPlaceSuggestion(mediaUri: String) {
        writableDatabase.update(
            "place_suggestions",
            ContentValues().apply { put("status", 2) },
            "media_uri=? AND status=0",
            arrayOf(mediaUri)
        )
    }

    fun allPlaces(): List<PlaceSummary> = readableDatabase.rawQuery(
        """SELECT p.id, p.name, p.address, p.latitude, p.longitude,
            (SELECT COUNT(*) FROM media m WHERE m.place_id=p.id),
            (SELECT m.uri FROM media m WHERE m.place_id=p.id ORDER BY m.date_taken DESC LIMIT 1)
            FROM places p ORDER BY 6 DESC, p.id ASC""",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    PlaceSummary(
                        id = cursor.getLong(0),
                        name = cursor.getString(1),
                        address = if (cursor.isNull(2)) "" else cursor.getString(2),
                        latitude = cursor.getDouble(3),
                        longitude = cursor.getDouble(4),
                        mediaCount = cursor.getInt(5),
                        previewUri = if (cursor.isNull(6)) null else cursor.getString(6)
                    )
                )
            }
        }
    }

    fun placesPage(offset: Int = 0, limit: Int = 24): PlacesPage {
        val all = allPlaces()
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceAtLeast(1)
        val slice = all.drop(safeOffset).take(safeLimit + 1)
        return PlacesPage(slice.take(safeLimit), slice.size > safeLimit)
    }

    fun placeMediaPage(placeId: Long, offset: Int = 0, limit: Int = 48): MediaPage = readMediaRows(
        """SELECT $MEDIA_COLUMNS FROM media m
            WHERE m.place_id=? ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf(placeId.toString(), (limit.coerceAtLeast(1) + 1).toString(), offset.coerceAtLeast(0).toString()),
        limit
    )

    fun placeSuggestionsPage(placeId: Long, offset: Int = 0, limit: Int = 24): PlaceSuggestionsPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT s.media_uri, m.name, s.place_id, p.name
                FROM place_suggestions s
                JOIN media m ON m.uri=s.media_uri
                JOIN places p ON p.id=s.place_id
                WHERE s.place_id=? AND s.status=0
                ORDER BY m.date_taken DESC, s.media_uri LIMIT ? OFFSET ?""",
            arrayOf(placeId.toString(), (safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        PlaceSuggestion(
                            mediaUri = cursor.getString(0),
                            mediaName = cursor.getString(1) ?: "",
                            placeId = cursor.getLong(2),
                            placeName = cursor.getString(3)
                        )
                    )
                }
            }
        }
        return PlaceSuggestionsPage(rows.take(safeLimit), rows.size > safeLimit)
    }

    fun slideshowState(sourceKey: String): SlideshowState? = readableDatabase.rawQuery(
        "SELECT current_position, media_uri, interval_seconds, random_order FROM slideshow_state WHERE source_key=?",
        arrayOf(sourceKey)
    ).use { cursor ->
        if (cursor.moveToFirst()) {
            SlideshowState(
                sourceKey = sourceKey,
                currentPosition = cursor.getInt(0),
                mediaUri = cursor.getString(1),
                intervalSeconds = cursor.getInt(2).coerceIn(5, 30),
                randomOrder = cursor.getInt(3) != 0
            )
        } else {
            null
        }
    }

    fun saveSlideshowState(
        sourceKey: String,
        currentPosition: Int,
        mediaUri: String,
        intervalSeconds: Int,
        randomOrder: Boolean
    ) {
        writableDatabase.insertWithOnConflict(
            "slideshow_state",
            null,
            ContentValues().apply {
                put("source_key", sourceKey)
                put("current_position", currentPosition.coerceAtLeast(0))
                put("media_uri", mediaUri)
                put("interval_seconds", intervalSeconds.coerceIn(5, 30))
                put("random_order", if (randomOrder) 1 else 0)
                put("updated_ms", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun slideshowPage(
        source: SlideshowSource,
        offset: Int = 0,
        limit: Int = 1,
        randomOrder: Boolean = false
    ): SlideshowPage {
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceAtLeast(1)
        val totalCount = if (randomOrder) ensureSlideshowRandomItems(source) else slideshowCount(source)
        val mediaColumns = """m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error, '', m.faces_indexed"""
        val sql: String
        val args: Array<String>
        if (randomOrder) {
            sql = """SELECT $mediaColumns FROM slideshow_items s
                JOIN media m ON m.uri=s.media_uri
                WHERE s.source_key=? ORDER BY s.position LIMIT ? OFFSET ?"""
            args = arrayOf(source.key, safeLimit.toString(), safeOffset.toString())
        } else {
            val (where, whereArgs) = slideshowFilter(source)
            sql = """SELECT $mediaColumns FROM media m WHERE $where
                ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?"""
            args = whereArgs + arrayOf(safeLimit.toString(), safeOffset.toString())
        }
        val entries = readableDatabase.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toMediaEntry())
            }
        }
        return SlideshowPage(entries, totalCount)
    }

    fun slideshowPosition(source: SlideshowSource, mediaUri: String, randomOrder: Boolean): Int? {
        if (randomOrder) {
            ensureSlideshowRandomItems(source)
            return readableDatabase.rawQuery(
                "SELECT position FROM slideshow_items WHERE source_key=? AND media_uri=?",
                arrayOf(source.key, mediaUri)
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else null }
        }

        val (where, whereArgs) = slideshowFilter(source)
        val dateTaken = readableDatabase.rawQuery(
            "SELECT m.date_taken FROM media m WHERE m.uri=? AND ($where)",
            arrayOf(mediaUri) + whereArgs
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else return null }
        return readableDatabase.rawQuery(
            """SELECT COUNT(*) FROM media m WHERE ($where) AND
                (m.date_taken>? OR (m.date_taken=? AND m.uri<?))""",
            whereArgs + arrayOf(dateTaken.toString(), dateTaken.toString(), mediaUri)
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else null }
    }

    private fun slideshowCount(source: SlideshowSource): Int {
        val (where, args) = slideshowFilter(source)
        return readableDatabase.rawQuery("SELECT COUNT(*) FROM media m WHERE $where", args)
            .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
    }

    private fun ensureSlideshowRandomItems(source: SlideshowSource): Int {
        val db = writableDatabase
        val (where, whereArgs) = slideshowFilter(source)
        db.beginTransaction()
        try {
            val totalCount = db.rawQuery("SELECT COUNT(*) FROM media m WHERE $where", whereArgs)
                .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
            val sourceKey = source.key
            val existingCount = db.rawQuery(
                "SELECT COUNT(*) FROM slideshow_items WHERE source_key=?",
                arrayOf(sourceKey)
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
            val missing = db.rawQuery(
                "SELECT m.uri FROM media m WHERE $where EXCEPT " +
                    "SELECT media_uri FROM slideshow_items WHERE source_key=? LIMIT 1",
                whereArgs + arrayOf(sourceKey)
            ).use { it.moveToFirst() }
            val extra = db.rawQuery(
                "SELECT media_uri FROM slideshow_items WHERE source_key=? EXCEPT " +
                    "SELECT m.uri FROM media m WHERE $where LIMIT 1",
                arrayOf(sourceKey) + whereArgs
            ).use { it.moveToFirst() }
            if (existingCount != totalCount || missing || extra) {
                db.delete("slideshow_items", "source_key=?", arrayOf(sourceKey))
                val uris = db.rawQuery(
                    "SELECT m.uri FROM media m WHERE $where",
                    whereArgs
                ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }.toMutableList() }
                uris.shuffle()
                uris.forEachIndexed { position, uri ->
                    db.insertWithOnConflict(
                        "slideshow_items",
                        null,
                        ContentValues().apply {
                            put("source_key", sourceKey)
                            put("position", position)
                            put("media_uri", uri)
                        },
                        SQLiteDatabase.CONFLICT_IGNORE
                    )
                }
            }
            db.setTransactionSuccessful()
            return totalCount
        } finally {
            db.endTransaction()
        }
    }

    private fun slideshowFilter(source: SlideshowSource): Pair<String, Array<String>> {
        if (source.kind == "collection") {
            return "EXISTS (SELECT 1 FROM collection_media cm WHERE cm.media_uri=m.uri AND cm.collection_id=?)" to
                arrayOf((source.collectionId ?: -1L).toString())
        }
        if (source.kind == "favorites") {
            return "m.favorite=1" to emptyArray()
        }
        if (source.kind != "search") return "1=1" to emptyArray()

        val criteria = source.criteria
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
            "image" -> where += "m.mime_type >= 'image/' AND m.mime_type < 'image0'"
            "video" -> where += "m.mime_type >= 'video/' AND m.mime_type < 'video0'"
        }
        return where.joinToString(" AND ").ifBlank { "1=1" } to args.toTypedArray()
    }

    fun markMediaSensitive(uri: String, sensitive: Boolean) {
        writableDatabase.update(
            "media",
            ContentValues().apply { put("sensitive", if (sensitive) 1 else 0) },
            "uri=?",
            arrayOf(uri)
        )
    }

    fun markMediaFavorite(uri: String, favorite: Boolean) {
        writableDatabase.update(
            "media",
            ContentValues().apply { put("favorite", if (favorite) 1 else 0) },
            "uri=?",
            arrayOf(uri)
        )
    }

    fun favoriteUris(): List<String> = readableDatabase.rawQuery(
        "SELECT uri FROM media WHERE favorite=1",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun favoriteCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM media WHERE favorite=1",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun favoriteMediaPage(offset: Int = 0, limit: Int = 48): MediaPage = readMediaRows(
        """SELECT $MEDIA_COLUMNS FROM media m
            WHERE m.favorite=1 ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf((limit.coerceAtLeast(1) + 1).toString(), offset.coerceAtLeast(0).toString()),
        limit
    )

    fun addManualTag(mediaUri: String, label: String) {
        val trimmed = label.trim().take(40)
        if (trimmed.isEmpty()) return
        writableDatabase.insertWithOnConflict(
            "tags",
            null,
            ContentValues().apply {
                put("media_uri", mediaUri)
                put("label", trimmed)
                put("confidence", -1f)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun removeManualTag(mediaUri: String, label: String) {
        writableDatabase.delete(
            "tags",
            "media_uri=? AND label=? AND confidence<0",
            arrayOf(mediaUri, label)
        )
    }

    fun manualTagsForMedia(mediaUri: String): List<String> = readableDatabase.rawQuery(
        "SELECT label FROM tags WHERE media_uri=? AND confidence<0 ORDER BY label",
        arrayOf(mediaUri)
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun memoriesPendingCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM media WHERE memory_scanned=0",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun nextMemoriesBatch(limit: Int): List<Pair<String, Long>> = readableDatabase.rawQuery(
        "SELECT uri, date_taken FROM media WHERE memory_scanned=0 ORDER BY uri LIMIT ?",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getLong(1))
        }
    }

    fun markMemoriesScanned(mediaUri: String, dateTaken: Long) {
        markMemoriesScannedBatch(listOf(mediaUri to dateTaken))
    }

    fun markMemoriesScannedBatch(rows: List<Pair<String, Long>>) {
        if (rows.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val calendar = java.util.Calendar.getInstance()
            rows.forEach { (mediaUri, dateTaken) ->
                if (dateTaken > 0) {
                    calendar.timeInMillis = dateTaken
                    val year = calendar.get(java.util.Calendar.YEAR)
                    val mmdd = "%02d-%02d".format(
                        java.util.Locale.ROOT,
                        calendar.get(java.util.Calendar.MONTH) + 1,
                        calendar.get(java.util.Calendar.DAY_OF_MONTH)
                    )
                    db.insertWithOnConflict(
                        "memory_days",
                        null,
                        ContentValues().apply {
                            put("media_uri", mediaUri)
                            put("year", year)
                            put("mmdd", mmdd)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                }
                db.update("media", ContentValues().apply { put("memory_scanned", 1) }, "uri=?", arrayOf(mediaUri))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun currentMonthDay(): String {
        val calendar = Calendar.getInstance()
        return "%02d-%02d".format(
            Locale.ROOT,
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun memoryYears(): List<MemoryYear> {
        val mmdd = currentMonthDay()
        return readableDatabase.rawQuery(
            """SELECT d.year, COUNT(*),
                (SELECT m.uri FROM memory_days d2 JOIN media m ON m.uri=d2.media_uri
                 WHERE d2.year=d.year AND d2.mmdd=? ORDER BY m.date_taken DESC LIMIT 1)
                FROM memory_days d WHERE d.mmdd=? GROUP BY d.year ORDER BY d.year DESC""",
            arrayOf(mmdd, mmdd)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        MemoryYear(
                            year = cursor.getInt(0),
                            count = cursor.getInt(1),
                            previewUri = if (cursor.isNull(2)) null else cursor.getString(2)
                        )
                    )
                }
            }
        }
    }

    fun memoryMediaPage(year: Int, offset: Int = 0, limit: Int = 48): MediaPage = readMediaRows(
        """SELECT $MEDIA_COLUMNS FROM memory_days d JOIN media m ON m.uri=d.media_uri
            WHERE d.year=? AND d.mmdd=? ORDER BY m.date_taken ASC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf(
            year.toString(),
            currentMonthDay(),
            (limit.coerceAtLeast(1) + 1).toString(),
            offset.coerceAtLeast(0).toString()
        ),
        limit
    )

    fun camerasPendingCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM media WHERE camera_scanned=0",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun nextCameraBatch(limit: Int): List<String> = readableDatabase.rawQuery(
        "SELECT uri FROM media WHERE camera_scanned=0 ORDER BY uri LIMIT ?",
        arrayOf(limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun markCameraScanned(mediaUri: String, camera: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (!camera.isNullOrBlank()) {
                db.insertWithOnConflict(
                    "camera_groups",
                    null,
                    ContentValues().apply {
                        put("media_uri", mediaUri)
                        put("camera", camera.take(80))
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.update("media", ContentValues().apply { put("camera_scanned", 1) }, "uri=?", arrayOf(mediaUri))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun cameraGroups(): List<CameraGroup> = readableDatabase.rawQuery(
        """SELECT c.camera, COUNT(*),
            (SELECT m.uri FROM camera_groups c2 JOIN media m ON m.uri=c2.media_uri
             WHERE c2.camera=c.camera ORDER BY m.date_taken DESC LIMIT 1)
            FROM camera_groups c GROUP BY c.camera ORDER BY COUNT(*) DESC""",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    CameraGroup(
                        name = cursor.getString(0),
                        count = cursor.getInt(1),
                        previewUri = if (cursor.isNull(2)) null else cursor.getString(2)
                    )
                )
            }
        }
    }

    fun cameraMediaPage(camera: String, offset: Int = 0, limit: Int = 48): MediaPage = readMediaRows(
        """SELECT $MEDIA_COLUMNS FROM camera_groups c JOIN media m ON m.uri=c.media_uri
            WHERE c.camera=? ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
        arrayOf(camera, (limit.coerceAtLeast(1) + 1).toString(), offset.coerceAtLeast(0).toString()),
        limit
    )

    fun sensitiveUris(): List<String> = readableDatabase.rawQuery(
        "SELECT uri FROM media WHERE sensitive=1",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun mediaSensitive(uri: String): Boolean = readableDatabase.rawQuery(
        "SELECT sensitive FROM media WHERE uri=?",
        arrayOf(uri)
    ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) != 0 }

    private fun archiveSettingInt(key: String, default: Int): Int = readableDatabase.rawQuery(
        "SELECT int_value FROM archive_settings WHERE setting_key=?",
        arrayOf(key)
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else default }

    private fun setArchiveSettingInt(key: String, value: Int) {
        writableDatabase.insertWithOnConflict(
            "archive_settings",
            null,
            ContentValues().apply {
                put("setting_key", key)
                put("int_value", value)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun screensaverEnabled(): Boolean = archiveSettingInt("screensaver_enabled", 0) != 0

    fun setScreensaverEnabled(enabled: Boolean) {
        setArchiveSettingInt("screensaver_enabled", if (enabled) 1 else 0)
    }

    fun screensaverCollectionId(): Long? {
        val value = archiveSettingInt("screensaver_collection_id", -1).toLong()
        return value.takeIf { it >= 0 }
    }

    fun setScreensaverCollection(collectionId: Long?) {
        setArchiveSettingInt("screensaver_collection_id", collectionId?.toInt() ?: -1)
    }

    fun screensaverPlaylist(): List<String> {
        val collectionId = screensaverCollectionId()
        val where = if (collectionId == null) {
            "1=1"
        } else {
            "EXISTS (SELECT 1 FROM collection_media cm WHERE cm.media_uri=m.uri AND cm.collection_id=?)"
        }
        val args = if (collectionId == null) emptyArray() else arrayOf(collectionId.toString())
        return readableDatabase.rawQuery(
            """SELECT m.uri FROM media m WHERE m.mime_type >= 'image/' AND m.mime_type < 'image0' AND m.sensitive=0 AND $where""",
            args
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }.shuffled()
        }
    }

    private fun scalar(sql: String): Int = readableDatabase.rawQuery(sql, null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    fun lastBackupFinishedMs(): Long = readableDatabase.rawQuery(
        "SELECT COALESCE(MAX(finished_ms), 0) FROM backup_history",
        null
    ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun lastVerifyAtMs(): Long = readableDatabase.rawQuery(
        "SELECT text_value FROM backup_settings WHERE setting_key='last_verify_ms'",
        null
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.toLongOrNull() ?: 0L else 0L
    }

    fun setLastVerifyAtMs(timeMs: Long) {
        writableDatabase.insertWithOnConflict(
            "backup_settings",
            null,
            ContentValues().apply {
                put("setting_key", "last_verify_ms")
                put("text_value", timeMs.toString())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun updateUrl(): String = readableDatabase.rawQuery(
        "SELECT text_value FROM backup_settings WHERE setting_key='update_url'",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) ?: "" else "" }

    fun setUpdateUrl(url: String) {
        writableDatabase.insertWithOnConflict(
            "backup_settings",
            null,
            ContentValues().apply {
                put("setting_key", "update_url")
                put("text_value", url)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun autoBackupEnabled(): Boolean = readableDatabase.rawQuery(
        "SELECT text_value FROM backup_settings WHERE setting_key='auto_backup_enabled'",
        null
    ).use { cursor -> cursor.moveToFirst() && cursor.getString(0) == "1" }

    fun setAutoBackupEnabled(enabled: Boolean) {
        writableDatabase.insertWithOnConflict(
            "backup_settings",
            null,
            ContentValues().apply {
                put("setting_key", "auto_backup_enabled")
                put("text_value", if (enabled) "1" else "0")
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun autoBackupIntervalDays(): Int = readableDatabase.rawQuery(
        "SELECT text_value FROM backup_settings WHERE setting_key='auto_backup_interval_days'",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0)?.toIntOrNull() ?: 7 else 7 }

    fun setAutoBackupIntervalDays(days: Int) {
        writableDatabase.insertWithOnConflict(
            "backup_settings",
            null,
            ContentValues().apply {
                put("setting_key", "auto_backup_interval_days")
                put("text_value", days.toString())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun startBackupHistoryRun(folderName: String, folderUri: String): Long =
        writableDatabase.insert(
            "backup_history",
            null,
            ContentValues().apply {
                put("dest_tree_uri", "")
                put("dir_uri", folderUri)
                put("started_ms", System.currentTimeMillis())
                put("media_count", 0)
                put("thumb_count", 0)
                put("verified_files", 0)
                put("failed_files", 0)
                put("cancelled", 0)
            }
        )

    fun finishBackupHistoryRun(historyId: Long, mediaCount: Int, verifiedCount: Int, failedCount: Int) {
        writableDatabase.update(
            "backup_history",
            ContentValues().apply {
                put("finished_ms", System.currentTimeMillis())
                put("media_count", mediaCount)
                put("thumb_count", 0)
                put("verified_files", verifiedCount)
                put("failed_files", failedCount)
            },
            "id=?",
            arrayOf(historyId.toString())
        )
    }

    fun createAutoBackupSession(folderName: String, folderUri: String, historyId: Long): Long =
        writableDatabase.insert(
            "auto_backup_sessions",
            null,
            ContentValues().apply {
                put("started_ms", System.currentTimeMillis())
                put("folder_name", folderName)
                put("folder_uri", folderUri)
                put("failed_count", 0)
                put("history_id", historyId)
            }
        )

    fun activeAutoBackupSession(): Long? = readableDatabase.rawQuery(
        "SELECT id FROM auto_backup_sessions ORDER BY id LIMIT 1",
        null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

    fun activeAutoBackupSessionUri(sessionId: Long): String? = readableDatabase.rawQuery(
        "SELECT folder_uri FROM auto_backup_sessions WHERE id=?",
        arrayOf(sessionId.toString())
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    fun autoBackupSessionHistoryId(sessionId: Long): Long = readableDatabase.rawQuery(
        "SELECT history_id FROM auto_backup_sessions WHERE id=?",
        arrayOf(sessionId.toString())
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else 0L }

    fun nextAutoChangedBatch(sessionId: Long, limit: Int): List<MediaEntry> = readableDatabase.rawQuery(
        """SELECT m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            COALESCE(GROUP_CONCAT(t.label, '|'), ''), m.faces_indexed
            FROM media m LEFT JOIN tags t ON t.media_uri=m.uri
            WHERE m.sensitive=0
              AND NOT EXISTS (SELECT 1 FROM auto_backup_files a WHERE a.media_uri=m.uri AND a.date_taken=m.date_taken AND a.size_bytes=m.size_bytes)
              AND NOT EXISTS (SELECT 1 FROM auto_backup_session_files f WHERE f.media_uri=m.uri AND f.session_id=?)
              AND NOT EXISTS (SELECT 1 FROM auto_backup_session_attempts x WHERE x.media_uri=m.uri AND x.session_id=?)
            GROUP BY m.uri ORDER BY m.date_taken DESC, m.uri ASC LIMIT ?""",
        arrayOf(sessionId.toString(), sessionId.toString(), limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.toMediaEntry())
        }
    }

    fun totalChangedForSession(sessionId: Long): Int = readableDatabase.rawQuery(
        """SELECT COUNT(*) FROM media m
            WHERE m.sensitive=0
              AND NOT EXISTS (SELECT 1 FROM auto_backup_files a WHERE a.media_uri=m.uri AND a.date_taken=m.date_taken AND a.size_bytes=m.size_bytes)
              AND NOT EXISTS (SELECT 1 FROM auto_backup_session_files f WHERE f.media_uri=m.uri AND f.session_id=?)
              AND NOT EXISTS (SELECT 1 FROM auto_backup_session_attempts x WHERE x.media_uri=m.uri AND x.session_id=?)""",
        arrayOf(sessionId.toString(), sessionId.toString())
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun insertAutoBackupSessionFile(
        sessionId: Long,
        entry: MediaEntry,
        path: String,
        sizeBytes: Long,
        sha256: String
    ) {
        writableDatabase.insertWithOnConflict(
            "auto_backup_session_files",
            null,
            ContentValues().apply {
                put("session_id", sessionId)
                put("media_uri", entry.uri)
                put("file_name", entry.name)
                put("mime_type", entry.mimeType.ifBlank { "application/octet-stream" })
                put("path", path)
                put("size_bytes", sizeBytes)
                put("sha256", sha256)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** ثبت تلاش ناموفق تا همان فایل در همین دور بارها تکرار نشود و صف به پایان برسد. */
    fun recordAutoBackupAttempt(sessionId: Long, mediaUri: String) {
        writableDatabase.insertWithOnConflict(
            "auto_backup_session_attempts",
            null,
            ContentValues().apply {
                put("session_id", sessionId)
                put("media_uri", mediaUri)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun incrementAutoBackupSessionFailed(sessionId: Long) {
        writableDatabase.execSQL(
            "UPDATE auto_backup_sessions SET failed_count=failed_count+1 WHERE id=?",
            arrayOf(sessionId)
        )
    }

    fun autoBackupSessionFileCount(sessionId: Long): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM auto_backup_session_files WHERE session_id=?",
        arrayOf(sessionId.toString())
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun allAutoBackupSessionFiles(sessionId: Long): List<AutoBackupManifestFile> = readableDatabase.rawQuery(
        "SELECT path, file_name, mime_type, size_bytes, sha256 FROM auto_backup_session_files WHERE session_id=? ORDER BY path",
        arrayOf(sessionId.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    AutoBackupManifestFile(
                        path = cursor.getString(0),
                        fileName = cursor.getString(1),
                        mimeType = cursor.getString(2) ?: "application/octet-stream",
                        sizeBytes = cursor.getLong(3),
                        sha256 = cursor.getString(4)
                    )
                )
            }
        }
    }

    fun autoBackupSessionFailedCount(sessionId: Long): Int = readableDatabase.rawQuery(
        "SELECT failed_count FROM auto_backup_sessions WHERE id=?",
        arrayOf(sessionId.toString())
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }

    fun finishAutoBackupSession(sessionId: Long, historyId: Long, mediaCount: Int, verifiedCount: Int, failedCount: Int) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.rawQuery(
                "SELECT media_uri, date_taken, size_bytes FROM auto_backup_session_files WHERE session_id=?",
                arrayOf(sessionId.toString())
            ).use { rows ->
                while (rows.moveToNext()) {
                    db.insertWithOnConflict(
                        "auto_backup_files",
                        null,
                        ContentValues().apply {
                            put("media_uri", rows.getString(0))
                            put("date_taken", rows.getLong(1))
                            put("size_bytes", rows.getLong(2))
                            put("backed_up_ms", System.currentTimeMillis())
                        },
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                }
            }
            db.delete("auto_backup_session_files", "session_id=?", arrayOf(sessionId.toString()))
            db.delete("auto_backup_session_attempts", "session_id=?", arrayOf(sessionId.toString()))
            db.delete("auto_backup_sessions", "id=?", arrayOf(sessionId.toString()))
            if (historyId > 0) finishBackupHistoryRun(historyId, mediaCount, verifiedCount, failedCount)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun cleanupTotals(): CleanupTotals = readableDatabase.rawQuery(
        """SELECT COUNT(*), COALESCE(SUM(deleted_count), 0), COALESCE(SUM(failed_count), 0),
            COALESCE(SUM(freed_bytes), 0) FROM cleanup_runs""",
        null
    ).use { cursor ->
        if (cursor.moveToFirst()) {
            CleanupTotals(
                runs = cursor.getInt(0),
                deletedCount = cursor.getInt(1),
                failedCount = cursor.getInt(2),
                freedBytes = cursor.getLong(3)
            )
        } else {
            CleanupTotals(0, 0, 0, 0)
        }
    }

    fun startCleanupRun(folderName: String, folderUri: String, totalFiles: Int): Long =
        writableDatabase.insert(
            "cleanup_runs",
            null,
            ContentValues().apply {
                put("started_ms", System.currentTimeMillis())
                put("folder_name", folderName)
                put("folder_uri", folderUri)
                put("total_files", totalFiles)
                put("status", "running")
            }
        )

    fun recordCleanupFileStatus(runId: Long, fileUri: String, fileName: String, sizeBytes: Long, status: String, error: String) {
        writableDatabase.insertWithOnConflict(
            "cleanup_run_files",
            null,
            ContentValues().apply {
                put("run_id", runId)
                put("file_uri", fileUri)
                put("file_name", fileName)
                put("size_bytes", sizeBytes)
                put("status", status)
                put("error", error.take(180))
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun finishCleanupRun(runId: Long, deletedCount: Int, failedCount: Int, freedBytes: Long, status: String) {
        writableDatabase.update(
            "cleanup_runs",
            ContentValues().apply {
                put("finished_ms", System.currentTimeMillis())
                put("deleted_count", deletedCount)
                put("failed_count", failedCount)
                put("freed_bytes", freedBytes)
                put("status", status)
            },
            "id=?",
            arrayOf(runId.toString())
        )
    }

    fun cleanupRuns(offset: Int, limit: Int): CleanupRunsPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT id, started_ms, finished_ms, folder_name, folder_uri, total_files,
                deleted_count, failed_count, freed_bytes, status
                FROM cleanup_runs ORDER BY id DESC LIMIT ? OFFSET ?""",
            arrayOf((safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        CleanupRunRow(
                            id = cursor.getLong(0),
                            startedMs = cursor.getLong(1),
                            finishedMs = cursor.getLong(2),
                            folderName = cursor.getString(3),
                            folderUri = cursor.getString(4),
                            totalFiles = cursor.getInt(5),
                            deletedCount = cursor.getInt(6),
                            failedCount = cursor.getInt(7),
                            freedBytes = cursor.getLong(8),
                            status = cursor.getString(9)
                        )
                    )
                }
            }
        }
        return CleanupRunsPage(rows.take(safeLimit), rows.size > safeLimit)
    }

    fun cleanupRunFilePage(runId: Long, offset: Int, limit: Int): CleanupFileStatusPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT file_name, size_bytes, status, error FROM cleanup_run_files
                WHERE run_id=?
                ORDER BY CASE status WHEN 'failed' THEN 0 ELSE 1 END, file_name
                LIMIT ? OFFSET ?""",
            arrayOf(runId.toString(), (safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        CleanupFileStatusRow(
                            fileName = cursor.getString(0),
                            sizeBytes = cursor.getLong(1),
                            status = cursor.getString(2),
                            error = cursor.getString(3)
                        )
                    )
                }
            }
        }
        return CleanupFileStatusPage(rows.take(safeLimit), rows.size > safeLimit)
    }

    fun arrangeCandidateCount(scopeSource: String?): Int {
        val (where, args) = arrangeScopeFilter(scopeSource)
        return readableDatabase.rawQuery("SELECT COUNT(*) FROM media m WHERE $where", args)
            .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
    }

    fun arrangeSourcePage(scopeSource: String?, offset: Int, limit: Int): List<ArrangeCandidate> {
        val (where, args) = arrangeScopeFilter(scopeSource)
        return readableDatabase.rawQuery(
            """SELECT m.uri, m.source, m.date_taken, m.mime_type,
                (SELECT t.label FROM tags t WHERE t.media_uri=m.uri ORDER BY t.confidence DESC, t.label LIMIT 1),
                p.name
                FROM media m LEFT JOIN places p ON p.id=m.place_id
                WHERE $where
                ORDER BY m.date_taken DESC, m.uri ASC LIMIT ? OFFSET ?""",
            args + arrayOf(limit.toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ArrangeCandidate(
                            uri = cursor.getString(0),
                            sourceTreeUri = cursor.getString(1) ?: "",
                            dateTaken = cursor.getLong(2),
                            mimeType = cursor.getString(3) ?: "",
                            dominantTag = cursor.getString(4) ?: "",
                            placeName = cursor.getString(5) ?: ""
                        )
                    )
                }
            }
        }
    }

    private fun arrangeScopeFilter(scopeSource: String?): Pair<String, Array<String>> {
        return if (scopeSource.isNullOrBlank()) {
            "m.sensitive=0 AND EXISTS (SELECT 1 FROM sources s WHERE s.kind='tree' AND s.uri=m.source)" to emptyArray()
        } else {
            "m.sensitive=0 AND m.source=? AND EXISTS (SELECT 1 FROM sources s WHERE s.kind='tree' AND s.uri=m.source)" to
                arrayOf(scopeSource)
        }
    }

    fun createArrangePlan(scopeSource: String?, scopeLabel: String, suffixTag: Boolean, suffixPlace: Boolean): Long =
        writableDatabase.insert(
            "arrange_plans",
            null,
            ContentValues().apply {
                put("created_ms", System.currentTimeMillis())
                put("scope_source", scopeSource ?: "")
                put("scope_label", scopeLabel)
                put("suffix_tag", if (suffixTag) 1 else 0)
                put("suffix_place", if (suffixPlace) 1 else 0)
                put("status", "building")
            }
        )

    fun addArrangePlanItems(planId: Long, items: List<ArrangeItemRow>) {
        if (items.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            items.forEach { item ->
                db.insertWithOnConflict(
                    "arrange_plan_items",
                    null,
                    ContentValues().apply {
                        put("plan_id", planId)
                        put("media_uri", item.mediaUri)
                        put("source_tree", item.sourceTree)
                        put("origin_dir", item.originDir)
                        put("folder_position", item.folderPosition)
                        put("target_folder", item.targetFolder)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun arrangePlans(): List<ArrangePlanRow> = readableDatabase.rawQuery(
        """SELECT id, created_ms, status, scope_label, file_count, folder_count,
            moved_count, failed_count, folders_created, error
            FROM arrange_plans ORDER BY id DESC LIMIT 10""",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    ArrangePlanRow(
                        id = cursor.getLong(0),
                        createdMs = cursor.getLong(1),
                        status = cursor.getString(2),
                        scopeLabel = cursor.getString(3),
                        fileCount = cursor.getInt(4),
                        folderCount = cursor.getInt(5),
                        movedCount = cursor.getInt(6),
                        failedCount = cursor.getInt(7),
                        foldersCreated = cursor.getInt(8),
                        error = cursor.getString(9)
                    )
                )
            }
        }
    }

    fun confirmArrangePlan(planId: Long) {
        writableDatabase.update(
            "arrange_plans",
            ContentValues().apply {
                put("status", "confirmed")
                put("moved_count", 0)
                put("failed_count", 0)
                put("folders_created", 0)
                put("error", "")
            },
            "id=? AND status='preview'",
            arrayOf(planId.toString())
        )
        writableDatabase.execSQL(
            "UPDATE arrange_plan_items SET moved=0, move_error='', new_uri='' WHERE plan_id=?",
            arrayOf(planId)
        )
    }

    fun clearArrangePlanError(planId: Long) {
        writableDatabase.update(
            "arrange_plans",
            ContentValues().apply { put("error", "") },
            "id=?",
            arrayOf(planId.toString())
        )
    }

    fun setArrangePlanError(planId: Long, message: String) {
        writableDatabase.update(
            "arrange_plans",
            ContentValues().apply { put("error", message.take(180)) },
            "id=?",
            arrayOf(planId.toString())
        )
    }

    fun arrangeConfirmedPlan(): ArrangePlanRow? = arrangePlans().firstOrNull { it.status == "confirmed" }

    fun pendingArrangeMoveCount(planId: Long): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM arrange_plan_items WHERE plan_id=? AND moved=0",
        arrayOf(planId.toString())
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun nextArrangeMoves(planId: Long, limit: Int): List<ArrangeMoveItem> = readableDatabase.rawQuery(
        """SELECT media_uri, source_tree, target_folder FROM arrange_plan_items
            WHERE plan_id=? AND moved=0 ORDER BY rowid LIMIT ?""",
        arrayOf(planId.toString(), limit.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    ArrangeMoveItem(
                        mediaUri = cursor.getString(0),
                        sourceTree = cursor.getString(1) ?: "",
                        targetFolder = cursor.getString(2) ?: ""
                    )
                )
            }
        }
    }

    fun markArrangeMoveDone(planId: Long, mediaUri: String, newUri: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update(
                "arrange_plan_items",
                ContentValues().apply {
                    put("moved", 1)
                    put("new_uri", newUri)
                    put("move_error", "")
                },
                "plan_id=? AND media_uri=?",
                arrayOf(planId.toString(), mediaUri)
            )
            db.execSQL(
                "UPDATE arrange_plans SET moved_count=moved_count+1 WHERE id=?",
                arrayOf(planId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markArrangeMoveFailed(planId: Long, mediaUri: String, error: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update(
                "arrange_plan_items",
                ContentValues().apply {
                    put("moved", 2)
                    put("move_error", error.take(180))
                },
                "plan_id=? AND media_uri=?",
                arrayOf(planId.toString(), mediaUri)
            )
            db.execSQL(
                "UPDATE arrange_plans SET failed_count=failed_count+1 WHERE id=?",
                arrayOf(planId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun incrementArrangeFoldersCreated(planId: Long) {
        writableDatabase.execSQL(
            "UPDATE arrange_plans SET folders_created=folders_created+1 WHERE id=?",
            arrayOf(planId)
        )
    }

    fun finishArrangePlanExecution(planId: Long) {
        writableDatabase.update(
            "arrange_plans",
            ContentValues().apply { put("status", "done") },
            "id=? AND status='confirmed'",
            arrayOf(planId.toString())
        )
    }

    fun arrangeMoveErrors(planId: Long, offset: Int, limit: Int): ArrangeMoveErrorsPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT i.media_uri, m.name, i.move_error
                FROM arrange_plan_items i LEFT JOIN media m ON m.uri=i.media_uri
                WHERE i.plan_id=? AND i.moved=2
                ORDER BY i.rowid LIMIT ? OFFSET ?""",
            arrayOf(planId.toString(), (safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ArrangeMoveErrorRow(
                            mediaName = cursor.getString(1) ?: cursor.getString(0),
                            error = cursor.getString(2) ?: ""
                        )
                    )
                }
            }
        }
        return ArrangeMoveErrorsPage(rows.take(safeLimit), rows.size > safeLimit)
    }

    /**
     * به‌روزرسانی URI یک رسانه پس از جابه‌جایی، همراه با همهٔ جدول‌های فرزند، در یک
     * تراکنش با تعلیق محدودیت‌های کلید خارجی تا لحظهٔ ثبت.
     */
    fun renameMediaUri(oldUri: String, newUri: String) {
        if (oldUri == newUri) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("PRAGMA defer_foreign_keys = ON")
            listOf(
                "tags", "collection_media", "person_faces", "video_scene_state",
                "video_scenes", "similarity_media", "similarity_assets",
                "slideshow_items", "backup_selection", "backup_queue",
                "backup_manifest", "place_suggestions", "memory_days",
                "camera_groups", "auto_backup_files", "auto_backup_session_files",
                "auto_backup_session_attempts"
            ).forEach { table ->
                db.execSQL("UPDATE $table SET media_uri=? WHERE media_uri=?", arrayOf(newUri, oldUri))
            }
            db.execSQL("UPDATE cleanup_run_files SET file_uri=? WHERE file_uri=?", arrayOf(newUri, oldUri))
            db.execSQL("UPDATE media SET uri=? WHERE uri=?", arrayOf(newUri, oldUri))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun finishArrangePlan(planId: Long, folders: List<ArrangeFolder>, fileCount: Int) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("arrange_folders", "plan_id=?", arrayOf(planId.toString()))
            folders.forEachIndexed { index, folder ->
                db.insertWithOnConflict(
                    "arrange_folders",
                    null,
                    ContentValues().apply {
                        put("plan_id", planId)
                        put("position", index + 1)
                        put("name", folder.name)
                        put("file_count", folder.fileCount)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.update(
                "arrange_plans",
                ContentValues().apply {
                    put("status", "preview")
                    put("file_count", fileCount)
                    put("folder_count", folders.size)
                },
                "id=?",
                arrayOf(planId.toString())
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun discardArrangePlan(planId: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("arrange_plan_items", "plan_id=?", arrayOf(planId.toString()))
            db.delete("arrange_folders", "plan_id=?", arrayOf(planId.toString()))
            db.delete("arrange_plans", "id=?", arrayOf(planId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun pendingBuildingArrangePlan(): ArrangePlanRow? = arrangePlans().firstOrNull { it.status == "building" }

    fun arrangePreviewPage(planId: Long, offset: Int, limit: Int): ArrangePreviewPage {
        val safeLimit = limit.coerceAtLeast(1)
        val rows = readableDatabase.rawQuery(
            """SELECT origin_dir, target_folder, COUNT(*) FROM arrange_plan_items
                WHERE plan_id=? GROUP BY origin_dir, target_folder
                ORDER BY target_folder ASC, origin_dir ASC LIMIT ? OFFSET ?""",
            arrayOf(planId.toString(), (safeLimit + 1).toString(), offset.coerceAtLeast(0).toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ArrangePreviewRow(
                            originDir = cursor.getString(0) ?: "",
                            targetFolder = cursor.getString(1) ?: "",
                            fileCount = cursor.getInt(2)
                        )
                    )
                }
            }
        }
        return ArrangePreviewPage(
            rows = rows.take(safeLimit),
            hasMore = rows.size > safeLimit,
            totalFiles = readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM arrange_plan_items WHERE plan_id=?",
                arrayOf(planId.toString())
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 },
            totalFolders = readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM arrange_folders WHERE plan_id=?",
                arrayOf(planId.toString())
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        )
    }

    fun arrangeFolders(planId: Long): List<ArrangeFolder> = readableDatabase.rawQuery(
        "SELECT name, file_count FROM arrange_folders WHERE plan_id=? ORDER BY position",
        arrayOf(planId.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(ArrangeFolder(cursor.getString(0), cursor.getInt(1)))
        }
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
        private const val MEDIA_COLUMNS = """m.uri, m.name, m.mime_type, m.date_taken, m.duration_ms, m.size_bytes,
            m.width, m.height, m.source, m.face_count, m.analyzed, m.analysis_error,
            '', m.faces_indexed"""
        private const val FACE_MATCH_IOU = 0.18f
        private const val CANDIDATE_LIMIT = 12
        private const val EXEMPLAR_LIMIT = 64
        private const val SIMILARITY_HAMMING_THRESHOLD = 7
        private const val SIMILARITY_BAND_COUNT = 16
        private const val GEOMETRY_DIMENSIONS = 6
    }
}
