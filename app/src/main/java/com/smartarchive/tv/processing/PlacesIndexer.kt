package com.smartarchive.tv.processing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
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
        val startedAt = System.nanoTime()
        val deadline = startedAt + WORK_BUDGET_NS
        try {
            if (!database.heavyProcessingEnabled()) return Result.success()
            while (!isStopped && database.heavyProcessingEnabled() &&
                System.nanoTime() < deadline && database.pendingPlacesWork()
            ) {
                if (!step(database)) break
            }
            if (!isStopped && database.heavyProcessingEnabled() && database.pendingPlacesWork()) {
                PlacesScheduler.enqueueNextBatch(applicationContext)
            }
        } catch (error: Exception) {
            // Retry later; checkpoints survive in the database.
            if (database.heavyProcessingEnabled()) {
                PlacesScheduler.enqueueNextBatch(applicationContext, retry = true)
            }
        } finally {
            database.close()
        }
        return Result.success()
    }

    private fun step(database: ArchiveDatabase): Boolean {
        return when {
            database.nextPlaceExifBatch(1).isNotEmpty() -> {
                scanExifBatch(database)
                true
            }
            database.nextPlaceClusterBatch(1).isNotEmpty() -> {
                clusterBatch(database)
                true
            }
            database.nextPlaceSuggestBatch(1).isNotEmpty() -> {
                suggestBatch(database)
                true
            }
            database.placesNeedingGeocodeCount() > 0 -> {
                geocodeBatch(database)
                true
            }
            else -> false
        }
    }

    private fun scanExifBatch(database: ArchiveDatabase) {
        database.nextPlaceExifBatch(EXIF_BATCH).forEach { uri ->
            val latLong = readLocationFromExif(uri)
            database.markPlaceScanned(uri, latLong?.first, latLong?.second)
        }
    }

    /**
     * روی اندروید ۱۰ به بعد، برای خواندن مختصات GPS از EXIF عکس‌های MediaStore باید
     * نسخهٔ اصلی فایل درخواست شود؛ در غیر این صورت مختصات حذف‌شده برمی‌گردد.
     */
    private fun readLocationFromExif(uriString: String): Pair<Double, Double>? {
        val parsed = Uri.parse(uriString)
        val resolver = applicationContext.contentResolver
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                parsed.scheme == "content" &&
                parsed.authority == MediaStore.AUTHORITY &&
                applicationContext.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                runCatching { MediaStore.setRequireOriginal(parsed) }.getOrNull()?.let { add(it) }
            }
            add(parsed)
        }.distinct()
        for (candidate in candidates) {
            val latLong = runCatching {
                resolver.openInputStream(candidate)?.use { stream ->
                    ExifInterface(stream).latLong
                }
            }.getOrNull() ?: continue
            if (latLong.size != 2) continue
            val latitude = latLong[0]
            val longitude = latLong[1]
            if (!latitude.isFinite() || !longitude.isFinite()) continue
            if (latitude == 0.0 && longitude == 0.0) continue
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) continue
            return latitude to longitude
        }
        return null
    }

    private fun clusterBatch(database: ArchiveDatabase) {
        val knownPlaces = database.allPlaces().toMutableList()
        database.nextPlaceClusterBatch(CLUSTER_BATCH).forEach { (mediaUri, location) ->
            val existing = knownPlaces
                .map { it to haversineKm(it.latitude, it.longitude, location.first, location.second) }
                .filter { it.second <= CLUSTER_RADIUS_KM }
                .minByOrNull { it.second }
            val placeId = existing?.first?.id
                ?: run {
                    val guess = runCatching {
                        LocationResolver.offlineGuess(applicationContext, location.first, location.second)
                    }.getOrNull()
                    val fallbackName = guess?.name?.takeIf { it.isNotBlank() }
                        ?: "مکان ${database.placeCount() + 1}"
                    val address = guess?.address.orEmpty()
                    val createdId = database.createPlace(
                        name = fallbackName,
                        address = address,
                        latitude = location.first,
                        longitude = location.second
                    )
                    knownPlaces.add(
                        com.smartarchive.tv.data.PlaceSummary(
                            id = createdId,
                            name = fallbackName,
                            address = address,
                            latitude = location.first,
                            longitude = location.second,
                            mediaCount = 0,
                            previewUri = null
                        )
                    )
                    createdId
                }
            database.assignPlace(mediaUri, placeId)
        }
    }

    private fun geocodeBatch(database: ArchiveDatabase) {
        database.nextPlacesNeedingGeocode(GEOCODE_BATCH).forEach { (placeId, latitude, longitude) ->
            val resolved = runCatching {
                LocationResolver.resolve(applicationContext, database, latitude, longitude)
            }.getOrNull()
            if (resolved != null && resolved.name.isNotBlank()) {
                database.updatePlaceDetails(placeId, resolved.name, resolved.address)
            } else {
                database.markPlaceGeocodeAttempted(placeId)
            }
        }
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
        private const val EXIF_BATCH = 120
        private const val CLUSTER_BATCH = 80
        private const val SUGGEST_BATCH = 120
        private const val GEOCODE_BATCH = 8
        private const val WORK_BUDGET_NS = 180L * 1_000_000_000L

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
            .enqueueUniqueWork(UNIQUE_WORK_NAME, androidx.work.ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueNextBatch(context: Context, retry: Boolean = false) {
        val request = androidx.work.OneTimeWorkRequestBuilder<PlacesWorker>()
            .setInitialDelay(if (retry) 30L else 2L, java.util.concurrent.TimeUnit.SECONDS)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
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
