package com.smartarchive.tv.data

data class DriveSpaceRow(
    val label: String,
    val sourceUri: String,
    val freeBytes: Long?
)

data class CleanupTotals(
    val runs: Int,
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long
)

data class AutoBackupManifestFile(
    val path: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String
)
