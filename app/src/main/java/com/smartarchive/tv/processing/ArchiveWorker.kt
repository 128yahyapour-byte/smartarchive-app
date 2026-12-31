package com.smartarchive.tv.processing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.VISUAL_LABEL_MODEL_VERSION
import java.io.IOException
import java.util.concurrent.CancellationException

class ArchiveWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        var analysisStep = false
        var deferForThermal = false
        return try {
            val directory = database.nextUnscannedDirectory()
            when {
                directory != null -> {
                    try {
                        MediaStoreIndexer.scanFolderDirectory(applicationContext, database, directory.first, directory.second)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        // پوشه در دسترس نیست (درایو جدا شده یا پوشه حذف شده)؛ آن را رد می‌کنیم تا
                        // صف تحلیل رسانه‌های محلی به‌خاطر یک پوشهٔ ناموجود متوقف نماند. با
                        // «شروع / ادامهٔ آرشیو» نقطه‌های بازیابی صفر می‌شوند و دوباره اسکن می‌شود.
                        database.markDirectoryScanned(directory.first, directory.second)
                    }
                }
                database.nextPendingStoreKey() != null -> {
                    MediaStoreIndexer.scanNextBatch(
                        applicationContext,
                        database,
                        database.nextPendingStoreKey()!!
                    )
                }
                database.nextUnanalyzed() != null -> {
                    val analyzer = MediaAnalyzer(applicationContext)
                    try {
                        for (index in 0 until 4) {
                            val item = database.nextUnanalyzed() ?: break
                            analysisStep = true
                            var labelsOnly = false
                            try {
                                val needsLabels = database.mediaLabelModel(item.uri) < VISUAL_LABEL_MODEL_VERSION
                                if (item.analyzed && item.facesIndexed && needsLabels) {
                                    labelsOnly = true
                                    val labels = analyzer.analyzeLabels(
                                        item.uri,
                                        item.isVideo,
                                        item.faceCount.coerceAtLeast(0)
                                    )
                                    database.markLabelsIndexed(item.uri, labels)
                                } else {
                                    val includeLabels = !item.analyzed || needsLabels
                                    val result = analyzer.analyze(
                                        item.uri,
                                        item.isVideo,
                                        includeLabels = includeLabels
                                    )
                                    if (item.analyzed && !includeLabels) {
                                        database.markFacesIndexed(item.uri, result.faces)
                                    } else {
                                        database.markAnalyzed(item.uri, result.faces, result.labels)
                                    }
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: SecurityException) {
                                throw error
                            } catch (error: IOException) {
                                throw error
                            } catch (error: Exception) {
                                if (labelsOnly) {
                                    database.markLabelsFailed(
                                        item.uri,
                                        error.message ?: "تشخیص برچسب‌ها انجام نشد"
                                    )
                                } else {
                                    database.markAnalysisFailed(
                                        item.uri,
                                        error.message ?: "تحلیل این فایل انجام نشد"
                                    )
                                }
                            }
                        }
                    } finally {
                        analyzer.close()
                    }
                }
                !database.isVideoSceneProcessingPaused() && database.nextVideoSceneTask() != null -> {
                    analysisStep = true
                    if (VideoSceneIndexer.isThermallySevere(applicationContext)) {
                        deferForThermal = true
                    } else {
                        database.nextVideoSceneTask()?.let { task ->
                            VideoSceneIndexer(applicationContext, database).processBatch(task)
                        }
                        deferForThermal = VideoSceneIndexer.isThermallySevere(applicationContext)
                    }
                }
                database.nextSimilarityMediaTask() != null -> {
                    analysisStep = true
                    database.nextSimilarityMediaTask()?.let { task ->
                        SimilarityIndexer(applicationContext, database).processMedia(task)
                    }
                }
                database.nextSimilaritySceneTask() != null -> {
                    analysisStep = true
                    database.nextSimilaritySceneTask()?.let { task ->
                        SimilarityIndexer(applicationContext, database).processScene(task)
                    }
                }
            }

            if (database.hasPendingWork()) {
                ArchiveScheduler.enqueueNextBatch(applicationContext, analysisStep, deferForThermal)
            }
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: SecurityException) {
            Result.retry()
        } catch (error: IOException) {
            Result.retry()
        } catch (error: Exception) {
            Result.retry()
        } finally {
            database.close()
        }
    }
}
