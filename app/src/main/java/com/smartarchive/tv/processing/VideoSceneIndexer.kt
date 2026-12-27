package com.smartarchive.tv.processing

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.PowerManager
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.VideoScene
import com.smartarchive.tv.data.VideoSceneTask
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

class VideoSceneIndexer(
    private val context: Context,
    private val database: ArchiveDatabase
) {
    fun processBatch(task: VideoSceneTask, maxSamples: Int = MAX_SAMPLES_PER_BATCH) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(task.videoUri))
            val durationMs = task.durationMs.takeIf { it > 0L }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: 0L
            if (durationMs <= 0L) {
                database.markVideoScenesFailed(task.videoUri, "مدت ویدیو قابل شناسایی نیست")
                return
            }
            database.updateVideoDuration(task.videoUri, durationMs)

            var nextSampleMs = task.nextSampleMs.coerceAtLeast(0L)
            var lastSceneMs = task.lastSceneMs
            var previousSignature = task.previousSignature
            var samplesProcessed = 0

            while (
                samplesProcessed < maxSamples &&
                nextSampleMs < durationMs &&
                !database.isVideoSceneProcessingPaused() &&
                !isThermallySevere(context)
            ) {
                val timestampMs = nextSampleMs
                val frame = retriever.getScaledFrameAtTime(
                    timestampMs * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    FRAME_WIDTH,
                    FRAME_HEIGHT
                )
                var nextSignature: ByteArray? = null
                var scenePath: String? = null
                try {
                    if (frame != null) {
                        nextSignature = frameSignature(frame)
                        val isSceneStart = previousSignature == null ||
                            (timestampMs - lastSceneMs >= MIN_SCENE_GAP_MS &&
                                visualDifference(previousSignature, nextSignature) >= CHANGE_THRESHOLD)
                        if (isSceneStart) {
                            scenePath = saveThumbnail(task.videoUri, timestampMs, frame)
                            lastSceneMs = timestampMs
                        }
                    }

                    nextSampleMs = (timestampMs + SAMPLE_INTERVAL_MS).coerceAtMost(durationMs)
                    database.checkpointVideoScene(
                        videoUri = task.videoUri,
                        durationMs = durationMs,
                        nextSampleMs = nextSampleMs,
                        lastSceneMs = lastSceneMs,
                        previousSignature = nextSignature ?: previousSignature,
                        complete = nextSampleMs >= durationMs,
                        scene = scenePath?.let {
                            VideoScene(
                                id = 0L,
                                videoUri = task.videoUri,
                                timestampMs = timestampMs,
                                thumbnailPath = it
                            )
                        }
                    )
                    previousSignature = nextSignature ?: previousSignature
                } finally {
                    frame?.recycle()
                }
                samplesProcessed++
            }
        } catch (error: SecurityException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            database.markVideoScenesFailed(task.videoUri, error.message ?: "تحلیل صحنه‌های ویدیو ناموفق بود")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun frameSignature(bitmap: Bitmap): ByteArray {
        val signature = ByteArray(SIGNATURE_WIDTH * SIGNATURE_HEIGHT)
        var index = 0
        for (y in 0 until SIGNATURE_HEIGHT) {
            val sourceY = ((y + 0.5f) * bitmap.height / SIGNATURE_HEIGHT).toInt().coerceIn(0, bitmap.height - 1)
            for (x in 0 until SIGNATURE_WIDTH) {
                val sourceX = ((x + 0.5f) * bitmap.width / SIGNATURE_WIDTH).toInt().coerceIn(0, bitmap.width - 1)
                val pixel = bitmap.getPixel(sourceX, sourceY)
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                signature[index++] = ((red * 299 + green * 587 + blue * 114) / 1_000).toByte()
            }
        }
        return signature
    }

    private fun visualDifference(first: ByteArray, second: ByteArray): Int {
        if (first.size != second.size) return 255
        val total = first.indices.sumOf { index ->
            kotlin.math.abs((first[index].toInt() and 0xFF) - (second[index].toInt() and 0xFF))
        }
        return total / first.size
    }

    private fun saveThumbnail(videoUri: String, timestampMs: Long, bitmap: Bitmap): String {
        val directory = File(context.filesDir, THUMBNAIL_DIRECTORY)
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create scene thumbnail directory")
        val videoHash = MessageDigest.getInstance("SHA-256")
            .digest(videoUri.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        val fileName = "$videoHash-$timestampMs.jpg"
        val destination = File(directory, fileName)
        val temporary = File(directory, "$fileName.tmp")
        FileOutputStream(temporary).use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                throw IOException("Could not encode scene thumbnail")
            }
            output.fd.sync()
        }
        if (destination.exists() && !destination.delete()) throw IOException("Could not replace scene thumbnail")
        if (!temporary.renameTo(destination)) throw IOException("Could not store scene thumbnail")
        return "$THUMBNAIL_DIRECTORY/$fileName"
    }

    companion object {
        const val MAX_SAMPLES_PER_BATCH = 8
        private const val SAMPLE_INTERVAL_MS = 3_000L
        private const val MIN_SCENE_GAP_MS = 6_000L
        private const val CHANGE_THRESHOLD = 42
        private const val FRAME_WIDTH = 256
        private const val FRAME_HEIGHT = 144
        private const val SIGNATURE_WIDTH = 24
        private const val SIGNATURE_HEIGHT = 14
        private const val JPEG_QUALITY = 74
        private const val THUMBNAIL_DIRECTORY = "video-scenes"

        fun isThermallySevere(context: Context): Boolean {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            return powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        }
    }
}
