package com.smartarchive.tv.processing

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object ArchiveScheduler {
    const val UNIQUE_WORK_NAME = "smart-photo-archive-index"

    fun schedule(context: Context) {
        val request = OneTimeWorkRequestBuilder<ArchiveWorker>()
            .setInitialDelay(5, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueNextBatch(context: Context, analysisStep: Boolean, deferForThermal: Boolean = false) {
        val delaySeconds = when {
            deferForThermal -> 15L * 60L
            analysisStep -> 3L
            else -> 1L
        }
        val request = OneTimeWorkRequestBuilder<ArchiveWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
