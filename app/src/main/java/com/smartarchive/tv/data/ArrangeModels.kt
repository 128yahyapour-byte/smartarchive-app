package com.smartarchive.tv.data

data class ArrangeRules(
    val scopeSourceUri: String? = null,
    val suffixTag: Boolean = true,
    val suffixPlace: Boolean = false
)

data class ArrangeCandidate(
    val uri: String,
    val sourceTreeUri: String,
    val dateTaken: Long,
    val mimeType: String,
    val dominantTag: String,
    val placeName: String
) {
    val isTreeFile: Boolean
        get() = sourceTreeUri.isNotBlank() && !sourceTreeUri.startsWith(ArchiveDatabase.MEDIA_STORE_SOURCE)
}

data class ArrangePlanRow(
    val id: Long,
    val createdMs: Long,
    val status: String,
    val scopeLabel: String,
    val fileCount: Int,
    val folderCount: Int,
    val movedCount: Int = 0,
    val failedCount: Int = 0,
    val foldersCreated: Int = 0,
    val error: String = ""
)

data class ArrangeItemRow(
    val mediaUri: String,
    val sourceTree: String,
    val originDir: String,
    val folderPosition: Int,
    val targetFolder: String
)

data class ArrangeMoveItem(
    val mediaUri: String,
    val sourceTree: String,
    val targetFolder: String
)

data class ArrangeMoveErrorRow(
    val mediaName: String,
    val error: String
)

data class ArrangeMoveErrorsPage(
    val rows: List<ArrangeMoveErrorRow>,
    val hasMore: Boolean
)

data class ArrangeFolder(
    val name: String,
    val fileCount: Int
)

data class ArrangePreviewRow(
    val originDir: String,
    val targetFolder: String,
    val fileCount: Int
)

data class ArrangePreviewPage(
    val rows: List<ArrangePreviewRow>,
    val hasMore: Boolean,
    val totalFiles: Int,
    val totalFolders: Int
)

data class ArrangeUiState(
    val building: Boolean = false,
    val buildDone: Int = 0,
    val buildTotal: Int = 0,
    val buildError: String = "",
    val plans: List<ArrangePlanRow> = emptyList(),
    val revision: Int = 0
)
