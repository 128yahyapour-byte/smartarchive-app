package com.smartarchive.tv.processing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/**
 * فهرست‌سازی خاطرات: هر رسانه بر پایهٔ تاریخ گرفتنش در جدول خاطرات (سال و ماه-روز)
 * ثبت می‌شود؛ دسته‌های کوچک و قابل‌ادامه، ادامه پس از قطع برق یا بسته‌شدن فرایند.
 */
class MemoriesWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        val deadline = System.nanoTime() + WORK_BUDGET_NS
        try {
            if (!database.heavyProcessingEnabled()) return Result.success()
            while (!isStopped && database.heavyProcessingEnabled() &&
                System.nanoTime() < deadline && database.memoriesPendingCount() > 0
            ) {
                val batch = database.nextMemoriesBatch(BATCH)
                if (batch.isEmpty()) break
                database.markMemoriesScannedBatch(batch)
            }
            if (!isStopped && database.heavyProcessingEnabled() && database.memoriesPendingCount() > 0) {
                MemoriesScheduler.enqueueNextBatch(applicationContext)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (database.heavyProcessingEnabled()) {
                MemoriesScheduler.enqueueNextBatch(applicationContext, retry = true)
            }
        } finally {
            database.close()
        }
        return Result.success()
    }

    companion object {
        private const val BATCH = 500
        private const val WORK_BUDGET_NS = 180L * 1_000_000_000L
    }
}

object MemoriesScheduler {
    const val UNIQUE_WORK_NAME = "smart-photo-archive-memories"

    fun schedule(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<MemoriesWorker>()
            .setInitialDelay(2, TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        androidx.work.WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueNextBatch(context: Context, retry: Boolean = false) {
        val request = androidx.work.OneTimeWorkRequestBuilder<MemoriesWorker>()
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
