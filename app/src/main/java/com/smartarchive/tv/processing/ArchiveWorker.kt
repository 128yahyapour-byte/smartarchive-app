package com.smartarchive.tv.processing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.VISUAL_LABEL_MODEL_VERSION
import java.io.IOException
import java.util.concurrent.CancellationException

class ArchiveWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        val startedAt = System.nanoTime()
        val overallDeadline = startedAt + WORK_BUDGET_NS
        var analysisStep = false
        var deferForThermal = false
        var analyzer: MediaAnalyzer? = null

        fun currentAnalyzer(): MediaAnalyzer {
            analyzer?.let { return it }
            return MediaAnalyzer(applicationContext).also { analyzer = it }
        }

        return try {
            if (!database.heavyProcessingEnabled()) return Result.success()
            // بیشترین سهم پردازنده برای رشتهٔ تحلیل (اگر سیستم اجازه دهد).
            DeviceBooster.boostCurrentProcess()
            // ۱) تحلیل چهره/برچسب «قبل از» فهرست‌سازی اجرا می‌شود تا فهرست‌سازی یک پوشهٔ
            // بزرگ USB هرگز مانع ظاهرشدن تدریجی افراد در بخش «افراد» نشود.
            // رسانه‌هایی که هنوز فهرست نشده‌اند در همین حلقه بلافاصله رد می‌شوند.
            val analysisDeadline = startedAt + WORK_BUDGET_NS - SCAN_SLICE_NS
            var consecutiveIoFailures = 0
            var analyzerInitFailed = false
            while (!isStopped && database.heavyProcessingEnabled() && System.nanoTime() < analysisDeadline) {
                val item = database.nextUnanalyzed() ?: break
                val activeAnalyzer = try {
                    currentAnalyzer()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: OutOfMemoryError) {
                    analyzer = null
                    System.gc()
                    null
                } catch (_: Throwable) {
                    analyzer = null
                    null
                }
                if (activeAnalyzer == null) {
                    // اگر موتور تحلیل اصلاً ساخته نشود، فایل‌ها نباید «تحلیل ناموفق» ثبت شوند.
                    analyzerInitFailed = true
                    break
                }
                try {
                    if (analyzeItem(database, activeAnalyzer, item)) analysisStep = true
                    consecutiveIoFailures = 0
                } catch (error: CancellationException) {
                    throw error
                } catch (error: OutOfMemoryError) {
                    runCatching { analyzer?.close() }
                    analyzer = null
                    System.gc()
                    runCatching { database.markAnalysisFailed(item.uri, "حافظهٔ کافی برای تحلیل نبود") }
                    analysisStep = true
                } catch (error: SecurityException) {
                    // احتمالاً دسترسی منبع برداشته شده؛ این فایل را رد و کارگر را برای تلاش بعدی متوقف می‌کنیم.
                    runCatching { database.markAnalysisFailed(item.uri, error.message ?: "دسترسی به فایل ممکن نشد") }
                    throw error
                } catch (error: IOException) {
                    // یک فایل خراب یا حذف‌شده نباید صف کل آرشیو را متوقف کند.
                    consecutiveIoFailures++
                    runCatching { database.markAnalysisFailed(item.uri, error.message ?: "خواندن فایل ممکن نشد") }
                    analysisStep = true
                    if (consecutiveIoFailures >= MAX_CONSECUTIVE_IO_FAILURES) throw error
                } catch (error: Throwable) {
                    consecutiveIoFailures++
                    runCatching {
                        database.markAnalysisFailed(item.uri, error.message ?: "تحلیل این فایل انجام نشد")
                    }
                    analysisStep = true
                    if (consecutiveIoFailures >= MAX_CONSECUTIVE_IO_FAILURES) throw error
                }
            }
            if (analyzerInitFailed) {
                // با عقب‌نشینی نمایی دوباره تلاش می‌شود؛ صف و پرچم‌ها دست‌نخورده می‌مانند.
                return Result.retry()
            }

            // ۲) فهرست‌سازی در زمان باقی‌مانده (حدود یک دقیقه): پوشه‌های SAF قابل‌ادامه‌اند و
            // دسته‌های MediaStore هم ادامه‌پذیر؛ پوشهٔ نیمه‌کاره در گردش بعدی از همان‌جا ادامه می‌یابد.
            var scanning = true
            while (scanning && !isStopped && database.heavyProcessingEnabled() && System.nanoTime() < overallDeadline) {
                scanning = false
                val directory = database.nextUnscannedDirectory()
                if (directory != null) {
                    scanning = true
                    try {
                        MediaStoreIndexer.scanFolderDirectory(
                            applicationContext,
                            database,
                            directory.first,
                            directory.second,
                            overallDeadline
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        // پوشه در دسترس نیست (درایو جدا شده یا پوشه حذف شده)؛ آن را رد می‌کنیم تا
                        // صف تحلیل رسانه‌های محلی به‌خاطر یک پوشهٔ ناموجود متوقف نماند.
                        database.markDirectoryScanned(directory.first, directory.second)
                    }
                } else {
                    val key = database.nextPendingStoreKey()
                    if (key != null) {
                        scanning = true
                        MediaStoreIndexer.scanNextBatch(applicationContext, database, key)
                    }
                }
            }

            // ۳) صحنه‌های ویدیو و مشابه‌ها در زمان باقی‌مانده.
            val sceneDeadline = minOf(overallDeadline, System.nanoTime() + SCENE_SLICE_NS)
            while (!isStopped && database.heavyProcessingEnabled() &&
                System.nanoTime() < sceneDeadline && !database.isVideoSceneProcessingPaused()
            ) {
                if (VideoSceneIndexer.isThermallySevere(applicationContext)) {
                    deferForThermal = true
                    break
                }
                val task = database.nextVideoSceneTask() ?: break
                analysisStep = true
                try {
                    VideoSceneIndexer(applicationContext, database).processBatch(task)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: SecurityException) {
                    runCatching { database.markVideoScenesFailed(task.videoUri, error.message ?: "دسترسی به ویدیو ممکن نشد") }
                }
                if (VideoSceneIndexer.isThermallySevere(applicationContext)) {
                    deferForThermal = true
                    break
                }
            }
            val similarityIndexer = SimilarityIndexer(applicationContext, database)
            while (!isStopped && database.heavyProcessingEnabled() && System.nanoTime() < overallDeadline) {
                val task = database.nextSimilarityMediaTask() ?: break
                analysisStep = true
                try {
                    similarityIndexer.processMedia(task)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: SecurityException) {
                    runCatching {
                        database.markSimilarityMediaFailed(task.mediaUri, error.message ?: "دسترسی به فایل ممکن نشد")
                    }
                }
            }
            while (!isStopped && database.heavyProcessingEnabled() && System.nanoTime() < overallDeadline) {
                val task = database.nextSimilaritySceneTask() ?: break
                analysisStep = true
                try {
                    similarityIndexer.processScene(task)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: SecurityException) {
                    runCatching {
                        database.markVideoSceneSimilarityFailed(task.sceneId, error.message ?: "دسترسی به تصویر صحنه ممکن نشد")
                    }
                }
            }

            if (!isStopped && database.heavyProcessingEnabled() && database.hasPendingWork()) {
                ArchiveScheduler.enqueueNextBatch(applicationContext, analysisStep, deferForThermal)
            }
            if (!isStopped && database.heavyProcessingEnabled()) {
                if (database.pendingPlacesWork()) PlacesScheduler.schedule(applicationContext)
                if (database.camerasPendingCount() > 0) CameraScheduler.schedule(applicationContext)
                if (database.memoriesPendingCount() > 0) MemoriesScheduler.schedule(applicationContext)
            }
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: SecurityException) {
            Result.retry()
        } catch (error: IOException) {
            Result.retry()
        } catch (error: Throwable) {
            Result.retry()
        } finally {
            runCatching { analyzer?.close() }
            database.close()
        }
    }

    private fun analyzeItem(database: ArchiveDatabase, analyzer: MediaAnalyzer, item: MediaEntry): Boolean {
        val needsLabels = database.mediaLabelModel(item.uri) < VISUAL_LABEL_MODEL_VERSION
        if (item.analyzed && item.facesIndexed && needsLabels) {
            return try {
                val labels = analyzer.analyzeLabels(
                    item.uri,
                    item.isVideo,
                    item.faceCount.coerceAtLeast(0)
                )
                database.markLabelsIndexed(item.uri, labels)
                true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                database.markLabelsFailed(item.uri, error.message ?: "تشخیص برچسب‌ها انجام نشد")
                true
            }
        }
        if (item.analyzed) {
            // دور دوم فقط چهره‌ها (مدل امبدینگ عوض شده یا چهره‌ها ناقص‌اند).
            val result = analyzer.analyze(item.uri, item.isVideo, includeLabels = false)
            database.markFacesIndexed(item.uri, result.faces)
            return true
        }
        // دور اول: فقط چهره و بردار هویت — برچسب‌ها به دور دوم موکول می‌شود تا
        // بخش «افراد» بدون انتظار برای برچسب‌گذاری کل آرشیو، زود پر شود.
        val result = analyzer.analyze(item.uri, item.isVideo, includeLabels = false)
        database.markAnalyzed(item.uri, result.faces, emptyList(), labelsDeferred = true)
        return true
    }

    companion object {
        /** سقف زمان هر گردش کارگر؛ کمتر از محدودیت ۱۰ دقیقه‌ای WorkManager. */
        private const val WORK_BUDGET_NS = 5L * 60L * 1_000_000_000L
        private const val SCAN_SLICE_NS = 60L * 1_000_000_000L
        private const val SCENE_SLICE_NS = 90L * 1_000_000_000L
        private const val MAX_CONSECUTIVE_IO_FAILURES = 30
    }
}
