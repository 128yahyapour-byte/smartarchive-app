package com.smartarchive.tv.clip

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.ClipConfig
import com.smartarchive.tv.data.ClipItem
import com.smartarchive.tv.data.ClipSource
import com.smartarchive.tv.data.SearchCriteria
import com.smartarchive.tv.data.SlideshowSource
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object ClipRenderScheduler {
    const val UNIQUE_WORK_NAME = "smart-archive-clip-render"

    fun enqueue(context: Context, jobId: Long) {
        val request = OneTimeWorkRequestBuilder<ClipRenderWorker>()
            .setInputData(androidx.work.Data.Builder().putLong("jobId", jobId).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

/**
 * کار ساخت کلیپ در پس‌زمینه: منبع را می‌خواند (فایل‌های حساس وارد نمی‌شوند)،
 * ضربان آهنگ را تحلیل می‌کند (با کش)، نقشهٔ برش را می‌سازد و رندر را اجرا می‌کند؛
 * پیشرفت در پایگاه داده ثبت می‌شود تا پس از بسته‌شدن رابط ادامه یابد.
 */
class ClipRenderWorker(
    context: Context,
    parameters: WorkerParameters
) : Worker(context, parameters) {

    override fun doWork(): Result {
        val context = applicationContext
        val database = ArchiveDatabase(context)
        val jobId = inputData.getLong("jobId", -1L)
        if (jobId <= 0) return Result.failure()

        val job = database.clipJob(jobId)
            ?: return Result.failure()
        val (configJson, itemsJson, status) = job
        if (status == "cancel_requested") {
            database.finishClipJob(jobId, "canceled", "", "", 0L, 0L, "ساخت کلیپ لغو شد")
            return Result.success()
        }
        if (status != "queued" && status != "running") return Result.success()

        val config = ClipConfig.fromJson(configJson)
        val items = itemsFromJson(itemsJson)
        if (items.isEmpty()) {
            database.finishClipJob(jobId, "failed", "", "", 0L, 0L, "منبع خالی است")
            return Result.success()
        }

        database.updateClipJobProgress(jobId, 1, "تحلیل ضربان")
        var analysis: AudioAnalysis? = null
        if (config.beatSync && config.musicUri.isNotBlank()) {
            analysis = runCatching {
                analyzeMusic(context, database, config)
            }.getOrNull()
        }

        database.updateClipJobProgress(jobId, 2, "ساخت نقشهٔ برش")
        val cuts = if (config.manualCuts.isNotEmpty()) {
            config.manualCuts
        } else {
            CutPlanner.plan(config, items, analysis)
        }

        var outputUri: Uri? = null
        var pendingMediaStore = false
        var descriptor: ParcelFileDescriptor? = null
        try {
            val outputName = "کلیپ-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".mp4"
            if (config.destinationTreeUri.isNotBlank()) {
                val treeUri = Uri.parse(config.destinationTreeUri)
                val documentUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri)
                )
                outputUri = runCatching {
                    DocumentsContract.createDocument(
                        context.contentResolver,
                        documentUri,
                        "video/mp4",
                        outputName
                    )
                }.getOrNull()
                descriptor = outputUri?.let {
                    context.contentResolver.openFileDescriptor(it, "rw")
                }
                if (descriptor == null) throw IllegalStateException("پوشهٔ مقصد در دسترس نیست")
            } else {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, outputName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/SmartArchive Clips")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                outputUri = context.contentResolver.insert(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    values
                )
                descriptor = outputUri?.let {
                    context.contentResolver.openFileDescriptor(it, "rw")
                }
                if (descriptor == null) throw IllegalStateException("ذخیرهٔ فایل روی حافظهٔ دستگاه انجام نشد")
                pendingMediaStore = true
            }

            val renderer = ClipRenderer(
                context = context,
                config = config,
                items = items,
                cuts = cuts,
                analysis = analysis,
                outputFd = descriptor!!.fileDescriptor,
                onProgress = { percent, phase ->
                    runCatching { database.updateClipJobProgress(jobId, percent, phase) }
                },
                isCanceled = {
                    runCatching { database.clipJobCanceled(jobId) }.getOrDefault(false) || isStopped
                }
            )
            val result = renderer.render()
            val size = outputUri?.let { uri ->
                runCatching { querySize(context, uri) }.getOrDefault(0L)
            } ?: 0L
            database.finishClipJob(
                jobId,
                "done",
                outputUri?.toString() ?: "",
                outputName,
                size,
                result.totalDurationMs,
                ""
            )
            if (pendingMediaStore && outputUri != null) {
                val pending = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                runCatching { context.contentResolver.update(outputUri, pending, null, null) }
            }
            return Result.success()
        } catch (canceled: ClipCanceledException) {
            database.finishClipJob(jobId, "canceled", "", "", 0L, 0L, "ساخت کلیپ لغو شد")
            deletePartialOutput(context, outputUri, pendingMediaStore)
            return Result.success()
        } catch (error: Exception) {
            database.finishClipJob(
                jobId,
                "failed",
                "",
                "",
                0L,
                0L,
                error.message ?: "ساخت کلیپ ناموفق بود"
            )
            deletePartialOutput(context, outputUri, pendingMediaStore)
            return Result.success()
        } finally {
            runCatching { descriptor?.close() }
        }
    }

    private fun analyzeMusic(context: Context, database: ArchiveDatabase, config: ClipConfig): AudioAnalysis? {
        val uri = Uri.parse(config.musicUri)
        val key = audioKey(context, uri)
        val cached = database.beatAnalysis(key)
        if (cached != null && cached.sensitivityUsed == config.beatSensitivity) {
            return AudioAnalysis(
                durationMs = cached.durationMs,
                bpm = cached.bpm,
                beats = cached.beats,
                bassHits = cached.bassHits,
                energyCurve = cached.energyCurve,
                frameCount = 0
            )
        }
        val analysis = BeatAnalyzer.analyze(context, uri, config.beatSensitivity)
        if (analysis.bpm > 0) {
            database.saveBeatAnalysis(
                key,
                com.smartarchive.tv.data.BeatAnalysis(
                    durationMs = analysis.durationMs,
                    bpm = analysis.bpm,
                    beats = analysis.beats,
                    bassHits = analysis.bassHits,
                    energyCurve = analysis.energyCurve,
                    sensitivityUsed = config.beatSensitivity
                ).toJson()
            )
        }
        return analysis
    }

    private fun audioKey(context: Context, uri: Uri): String {
        val size = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.getOrDefault(0L)
        return "$uri|$size"
    }

    private fun querySize(context: Context, uri: Uri): Long =
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L

    private fun deletePartialOutput(context: Context, uri: Uri?, mediaStorePending: Boolean) {
        if (uri == null) return
        runCatching {
            if (mediaStorePending) {
                context.contentResolver.delete(uri, null, null)
            } else {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            }
        }
    }

    companion object {
        fun itemsToJson(items: List<ClipItem>): String {
            val array = JSONArray()
            items.forEach { item ->
                array.put(
                    org.json.JSONObject().apply {
                        put("uri", item.mediaUri)
                        put("name", item.name)
                        put("mimeType", item.mimeType)
                        put("dateTaken", item.dateTaken)
                        put("durationMs", item.durationMs)
                        put("width", item.width)
                        put("height", item.height)
                        put("trimStartMs", item.trimStartMs)
                        put("trimEndMs", item.trimEndMs)
                        put("labels", JSONArray(item.labels))
                    }
                )
            }
            return array.toString()
        }

        fun itemsFromJson(text: String): List<ClipItem> = runCatching {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { index ->
                val root = array.optJSONObject(index) ?: return@mapNotNull null
                ClipItem(
                    mediaUri = root.optString("uri"),
                    name = root.optString("name"),
                    mimeType = root.optString("mimeType"),
                    dateTaken = root.optLong("dateTaken"),
                    durationMs = root.optLong("durationMs"),
                    width = root.optInt("width"),
                    height = root.optInt("height"),
                    trimStartMs = root.optLong("trimStartMs"),
                    trimEndMs = root.optLong("trimEndMs"),
                    labels = root.optJSONArray("labels")?.let { labels ->
                        (0 until labels.length()).mapNotNull { labels.optString(it).takeIf { l -> l.isNotBlank() } }
                    } ?: emptyList()
                )
            }
        }.getOrDefault(emptyList())
    }
}
