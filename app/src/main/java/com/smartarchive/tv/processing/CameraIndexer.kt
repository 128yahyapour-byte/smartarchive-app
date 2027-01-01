package com.smartarchive.tv.processing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.exifinterface.media.ExifInterface
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/**
 * فهرست‌سازی دوربین‌ها: مدل و سازندهٔ دستگاه عکاسی از EXIF هر عکس خوانده و در
 * جدول گروه‌های دوربین ثبت می‌شود؛ دسته‌های کوچک و قابل‌ادامه در پس‌زمینه.
 */
class CameraIndexer(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        val deadline = System.nanoTime() + WORK_BUDGET_NS
        try {
            if (!database.heavyProcessingEnabled()) return Result.success()
            while (!isStopped && database.heavyProcessingEnabled() &&
                System.nanoTime() < deadline && database.camerasPendingCount() > 0
            ) {
                val batch = database.nextCameraBatch(BATCH)
                if (batch.isEmpty()) break
                batch.forEach { uri ->
                    val camera = runCatching {
                        applicationContext.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                            val exif = ExifInterface(stream)
                            val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                            when {
                                make.isNotBlank() && model.isNotBlank() && model.startsWith(make) -> model
                                make.isNotBlank() && model.isNotBlank() -> "$make $model"
                                model.isNotBlank() -> model
                                make.isNotBlank() -> make
                                else -> null
                            }
                        }
                    }.getOrNull()
                    database.markCameraScanned(uri, camera)
                }
            }
            if (!isStopped && database.heavyProcessingEnabled() && database.camerasPendingCount() > 0) {
                CameraScheduler.enqueueNextBatch(applicationContext)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (database.heavyProcessingEnabled()) {
                CameraScheduler.enqueueNextBatch(applicationContext, retry = true)
            }
        } finally {
            database.close()
        }
        return Result.success()
    }

    companion object {
        private const val BATCH = 300
        private const val WORK_BUDGET_NS = 180L * 1_000_000_000L
    }
}

object CameraScheduler {
    const val UNIQUE_WORK_NAME = "smart-photo-archive-cameras"

    fun schedule(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<CameraIndexer>()
            .setInitialDelay(2, TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        androidx.work.WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueNextBatch(context: Context, retry: Boolean = false) {
        val request = androidx.work.OneTimeWorkRequestBuilder<CameraIndexer>()
            .setInitialDelay(if (retry) 30L else 2L, TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        androidx.work.WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun cancel(context: Context) {
        runCatching {
            androidx.work.WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
