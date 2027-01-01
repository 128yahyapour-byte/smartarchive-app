package com.smartarchive.tv.processing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.ArrangeMoveItem
import java.io.IOException
import java.util.concurrent.CancellationException

/**
 * اجرای پایدار جابه‌جایی فایل‌های یک طرح چینش تأییدشده: هر بار دستهٔ کوچکی از صف
 * پایدار (جدول طرح) را برمی‌دارد، فایل را با moveDocument در همان درایو جابه‌جا
 * می‌کند و پس از موفقیت، URI جدید را در کل آرشیو به‌روزرسانی می‌کند.
 */
class ArrangeMoveWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        val deadline = System.nanoTime() + WORK_BUDGET_NS
        try {
            while (!isStopped && System.nanoTime() < deadline) {
                val plan = database.arrangeConfirmedPlan() ?: break
                val items = database.nextArrangeMoves(plan.id, MOVE_BATCH)
                if (items.isEmpty()) {
                    database.finishArrangePlanExecution(plan.id)
                    continue
                }
                processBatch(database, plan.id, items)
                if (database.pendingArrangeMoveCount(plan.id) == 0) {
                    database.finishArrangePlanExecution(plan.id)
                }
            }
            val stillRunning = database.arrangeConfirmedPlan()
            if (stillRunning != null && database.pendingArrangeMoveCount(stillRunning.id) > 0) {
                ArrangeScheduler.enqueueNextBatch(applicationContext)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            database.arrangeConfirmedPlan()?.let { plan ->
                database.setArrangePlanError(plan.id, error.message ?: "اجرای جابه‌جایی متوقف شد")
            }
        } finally {
            database.close()
        }
        return Result.success()
    }

    private fun processBatch(database: ArchiveDatabase, planId: Long, items: List<ArrangeMoveItem>) {
        val resolver = applicationContext.contentResolver
        items.forEach { item ->
            try {
                if (item.sourceTree.isBlank()) {
                    throw IOException("درخت منبع این فایل ثبت نشده است")
                }
                val treeUri = Uri.parse(item.sourceTree)
                val root = rootTreeFolder(resolver, treeUri)
                val targetName = item.targetFolder.substringAfterLast('/')
                val existing = root.child(targetName)
                val target = if (existing != null && existing.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    TreeFolder(resolver, treeUri, existing.uri)
                } else {
                    database.incrementArrangeFoldersCreated(planId)
                    root.createFolder(targetName)
                }

                val sourceUri = Uri.parse(item.mediaUri)
                val documentId = DocumentsContract.getDocumentId(sourceUri)
                val treeId = DocumentsContract.getTreeDocumentId(treeUri)
                val volumePrefix = treeId.substringBefore(':', "")
                val path = documentId.substringAfter(':', "")
                val parentPath = path.substringBeforeLast('/', "")
                val parentDocId = when {
                    parentPath.isBlank() -> treeId
                    volumePrefix.isNotBlank() -> "$volumePrefix:$parentPath"
                    else -> parentPath
                }
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val movedUri = DocumentsContract.moveDocument(resolver, sourceUri, parentUri, target.documentUri)
                    ?: throw IOException("جابه‌جایی این فایل انجام نشد")
                val newUri = movedUri.toString()
                database.markArrangeMoveDone(planId, item.mediaUri, newUri)
                database.renameMediaUri(item.mediaUri, newUri)
            } catch (error: Exception) {
                database.markArrangeMoveFailed(planId, item.mediaUri, error.message ?: "جابه‌جایی این فایل انجام نشد")
            }
        }
    }

    companion object {
        private const val MOVE_BATCH = 8
        private const val WORK_BUDGET_NS = 240L * 1_000_000_000L
    }
}

object ArrangeScheduler {
    const val UNIQUE_WORK_NAME = "smart-photo-archive-arrange"

    fun schedule(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<ArrangeMoveWorker>()
            .setInitialDelay(2, java.util.concurrent.TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        androidx.work.WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueNextBatch(context: Context, retry: Boolean = false) {
        val request = androidx.work.OneTimeWorkRequestBuilder<ArrangeMoveWorker>()
            .setInitialDelay(if (retry) 30L else 2L, java.util.concurrent.TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        androidx.work.WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
