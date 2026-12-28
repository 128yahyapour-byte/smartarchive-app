package com.smartarchive.tv.processing

import android.content.Context
import android.location.Geocoder
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartarchive.tv.data.ArchiveDatabase
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class PlacesWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val database = ArchiveDatabase(applicationContext)
        try {
            if (database.pendingPlacesWork()) {
                step(database)
            }
            if (database.pendingPlacesWork()) {
                PlacesScheduler.enqueueNextBatch(applicationContext)
            }
        } catch (error: Exception) {
            // Retry later; checkpoints survive in the database.
            PlacesScheduler.enqueueNextBatch(applicationContext, retry = true)
        } finally {
            database.close()
        }
        return Result.success()
    }

    private fun step(database: ArchiveDatabase) {
        when {
            database.nextPlaceExifBatch(1).isNotEmpty() -> scanExifBatch(database)
            database.nextPlaceClusterBatch(1).isNotEmpty() -> clusterBatch(database)
            database.nextPlaceSuggestBatch(1).isNotEmpty() -> suggestBatch(database)
        }
    }

    private fun scanExifBatch(database: ArchiveDatabase) {
        val resolver = applicationContext.contentResolver
        database.nextPlaceExifBatch(EXIF_BATCH).forEach { uri ->
            val latLong = runCatching {
                resolver.openInputStream(Uri.parse(uri))?.use { stream ->
                    ExifInterface(stream).latLong
                }
            }.getOrNull()
            database.markPlaceScanned(uri, latLong?.getOrNull(0)?.toDouble(), latLong?.getOrNull(1)?.toDouble())
        }
    }

    private fun clusterBatch(database: ArchiveDatabase) {
        database.nextPlaceClusterBatch(CLUSTER_BATCH).forEach { (mediaUri, location) ->
            val existing = database.allPlaces()
                .map { it to haversineKm(it.latitude, it.longitude, location.first, location.second) }
                .filter { it.second <= CLUSTER_RADIUS_KM }
                .minByOrNull { it.second }
            val placeId = existing?.first?.id
                ?: database.createPlace(placeName(database, location), location.first, location.second)
            database.assignPlace(mediaUri, placeId)
        }
    }

    private fun placeName(database: ArchiveDatabase, location: Pair<Double, Double>): String {
        val reverseName = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(applicationContext, Locale.forLanguageTag("fa"))
                .getFromLocation(location.first, location.second, 1)
                ?.firstOrNull()
                ?.let { address ->
                    address.locality?.takeIf { it.isNotBlank() }
                        ?: address.subLocality?.takeIf { it.isNotBlank() }
                        ?: address.adminArea?.takeIf { it.isNotBlank() }
                }
        }.getOrNull()
        return reverseName ?: "مکان ${(database.placeCount()) + 1}"
    }

    private fun suggestBatch(database: ArchiveDatabase) {
        val windows = database.placeTimeWindows()
        if (windows.isEmpty()) return
        database.nextPlaceSuggestBatch(SUGGEST_BATCH).forEach { (mediaUri, dateTaken) ->
            val nearest = windows
                .map { window ->
                    val distance = when {
                        dateTaken < window.earliestMs -> window.earliestMs - dateTaken
                        dateTaken > window.latestMs -> dateTaken - window.latestMs
                        else -> 0L
                    }
                    window.placeId to distance
                }
                .filter { it.second <= SUGGEST_WINDOW_MS }
                .minByOrNull { it.second }
            if (nearest != null) {
                database.addPlaceSuggestion(mediaUri, nearest.first)
            } else {
                // Beyond the window: record an empty decision so it is not retried.
                database.recordEmptySuggestion(mediaUri)
            }
        }
    }

    companion object {
        const val CLUSTER_RADIUS_KM = 25.0
        private const val SUGGEST_WINDOW_MS = 24L * 60L * 60L * 1_000L
        private const val EXIF_BATCH = 16
        private const val CLUSTER_BATCH = 6
        private const val SUGGEST_BATCH = 16

        fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val radius = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            return radius * 2 * atan2(sqrt(a), sqrt(1 - a))
        }
    }
}

object PlacesScheduler {
    const val UNIQUE_WORK_NAME = "smart-photo-archive-places"

    fun schedule(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<PlacesWorker>()
            .setInitialDelay(2, java.util.concurrent.TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        androidx.work.WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun enqueueNextBatch(context: Context, retry: Boolean = false) {
        val request = androidx.work.OneTimeWorkRequestBuilder<PlacesWorker>()
            .setInitialDelay(if (retry) 30L else 2L, java.util.concurrent.TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        androidx.work.WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
