package com.smartarchive.tv.data

data class DuplicateCleanupFile(
    val mediaUri: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val backupUri: String,
    val backupPath: String,
    val sha256: String
)

data class DuplicateCleanupPlan(
    val backupFolderName: String,
    val backupFolderUri: String,
    val files: List<DuplicateCleanupFile>
)

data class DuplicateCleanupResult(
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long,
    val errors: List<String>
)

data class CleanupRunRow(
    val id: Long,
    val startedMs: Long,
    val finishedMs: Long,
    val folderName: String,
    val folderUri: String,
    val totalFiles: Int,
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long,
    val status: String
)

data class CleanupRunsPage(
    val runs: List<CleanupRunRow>,
    val hasMore: Boolean
)

data class CleanupFileStatusRow(
    val fileName: String,
    val sizeBytes: Long,
    val status: String,
    val error: String
)

data class CleanupFileStatusPage(
    val rows: List<CleanupFileStatusRow>,
    val hasMore: Boolean
)

data class DuplicateCleanupState(
    val phase: String = "idle",
    val done: Int = 0,
    val total: Int = 0,
    val currentFile: String = "",
    val message: String = "",
    val plan: DuplicateCleanupPlan? = null,
    val result: DuplicateCleanupResult? = null
) {
    val isBusy: Boolean
        get() = phase == "backing_up" || phase == "deleting"
}


data class DuplicateCleanupEligibility(
    val canDelete: Boolean?,
    val reason: String = ""
)
