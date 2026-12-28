package com.smartarchive.tv.processing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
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
                    MediaStoreIndexer.scanFolderDirectory(applicationContext, database, directory.first, directory.second)
                }
                database.nextPendingStoreKey() != null -> {
                    MediaStoreIndexer.scanNextBatch(
                        applicationContext,
                        database,
                        database.nextPendingStoreKey()!!
                    )
                }
                database.nextUnanalyzed() != null -> {
                    for (index in 0 until 4) {
                        val item = database.nextUnanalyzed() ?: break
                        analysisStep = true
                        try {
                            val result = MediaAnalyzer(applicationContext).analyze(
                                item.uri,
                                item.isVideo,
                                includeLabels = !item.analyzed
                            )
                            if (item.analyzed) {
                                database.markFacesIndexed(item.uri, result.faces)
                            } else {
                                database.markAnalyzed(item.uri, result.faces, result.labels)
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: SecurityException) {
                            throw error
                        } catch (error: IOException) {
                            throw error
                        } catch (error: Exception) {
                            database.markAnalysisFailed(item.uri, error.message ?: "تحلیل این فایل انجام نشد")
                        }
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
