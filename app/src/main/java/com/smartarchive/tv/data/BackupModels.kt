package com.smartarchive.tv.data

data class CatalogMedia(
    val entry: MediaEntry,
    val tags: List<Pair<String, Float>>
)

data class BackupState(
    val phase: String = "idle",
    val destTreeUri: String = "",
    val backupDirUri: String = "",
    val mediaTotal: Int = 0,
    val mediaDone: Int = 0,
    val mediaFailed: Int = 0,
    val thumbTotal: Int = 0,
    val thumbDone: Int = 0,
    val thumbFailed: Int = 0,
    val verifiedFiles: Int = 0,
    val failedFiles: Int = 0,
    val verifyTotal: Int = 0,
    val currentLabel: String = "",
    val error: String = "",
    val cancelled: Boolean = false,
    val startedMs: Long = 0,
    val updatedMs: Long = 0
) {
    val totalItems: Int
        get() = mediaTotal + thumbTotal + verifyTotal
    val doneItems: Int
        get() = mediaDone + thumbDone + verifiedFiles

    val isActive: Boolean
        get() = phase in listOf("preparing", "catalog", "thumbnails", "media", "verify")
}

data class BackupHistoryEntry(
    val id: Long,
    val dirUri: String,
    val startedMs: Long,
    val finishedMs: Long,
    val mediaCount: Int,
    val thumbCount: Int,
    val verifiedFiles: Int,
    val failedFiles: Int,
    val cancelled: Boolean
)

data class BackupSelectionPage(
    val entries: List<MediaEntry>,
    val selectedUris: Set<String>,
    val selectedCount: Int,
    val hasMore: Boolean
)

data class BackupManifestItem(
    val path: String,
    val kind: String,
    val mediaUri: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val verified: Boolean
)

data class RestoreItem(
    val fileName: String,
    val mediaUri: String,
    val mimeType: String,
    val path: String,
    val sizeBytes: Long,
    val sha256: String
)

data class RestoreManifest(
    val dirUri: String,
    val createdMs: Long,
    val items: List<RestoreItem>
)

data class RestoreSessionSummary(
    val folderName: String,
    val dirUri: String,
    val createdMs: Long,
    val fileCount: Int,
    val totalBytes: Long
)

data class RestoreProgress(
    val total: Int,
    val done: Int,
    val currentLabel: String,
    val restored: Int,
    val skipped: Int,
    val failed: Int
)

data class RestoreResult(
    val restored: Int,
    val skipped: Int,
    val failed: Int
)

data class BackupVerificationIssue(
    val path: String,
    val reason: String
)

data class BackupVerificationProgress(
    val total: Int = 0,
    val checked: Int = 0,
    val healthy: Int = 0,
    val corrupted: Int = 0,
    val currentPath: String = "",
    val issues: List<BackupVerificationIssue> = emptyList(),
    val isRunning: Boolean = false,
    val error: String = ""
)
