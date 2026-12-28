package com.smartarchive.tv.processing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.SimilarityMediaTask
import com.smartarchive.tv.data.SimilaritySceneTask
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class SimilarityIndexer(
    private val context: Context,
    private val database: ArchiveDatabase
) {
    fun processMedia(task: SimilarityMediaTask) {
        try {
            val uri = Uri.parse(task.mediaUri)
            val isImage = task.mimeType.startsWith("image/")
            val originalUri = mediaStoreOriginalUri(uri)
            val exactHash = if (isImage) optionalRead { hashMedia(originalUri) } else null
            val location = if (isImage) imageLocation(originalUri) else videoLocation(originalUri)
            val visualHash = if (isImage) {
                val bitmap = optionalRead { loadSmallBitmap(uri) }
                if (bitmap == null) {
                    null
                } else {
                    try {
                        differenceHash(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                }
            } else {
                null
            }
            if (isImage && exactHash == null && visualHash == null) {
                database.markSimilarityMediaFailed(task.mediaUri, "خواندن تصویر برای تشخیص شباهت ممکن نشد")
                return
            }
            database.recordSimilarityMedia(
                mediaUri = task.mediaUri,
                exactHash = exactHash,
                visualHash = visualHash,
                latitude = location?.first,
                longitude = location?.second
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: SecurityException) {
            throw error
        } catch (error: Exception) {
            database.markSimilarityMediaFailed(task.mediaUri, error.message ?: "تحلیل شباهت رسانه ناموفق بود")
        }
    }

    fun processScene(task: SimilaritySceneTask) {
        try {
            val bitmap = BitmapFactory.decodeFile(File(context.filesDir, task.thumbnailPath).absolutePath)
                ?: throw IOException("Could not decode scene thumbnail")
            val visualHash = try {
                differenceHash(bitmap)
            } finally {
                bitmap.recycle()
            }
            database.recordSimilarVideoScene(task.sceneId, visualHash)
        } catch (error: CancellationException) {
            throw error
        } catch (error: SecurityException) {
            throw error
        } catch (error: Exception) {
            database.markVideoSceneSimilarityFailed(task.sceneId, error.message ?: "تحلیل شباهت فریم ناموفق بود")
        }
    }

    private fun hashMedia(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Could not open image")
        input.use { stream ->
            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private inline fun <T> optionalRead(block: () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: SecurityException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private fun imageLocation(uri: Uri): Pair<Double, Double>? = optionalRead {
        val input = context.contentResolver.openInputStream(uri) ?: return@optionalRead null
        input.use { ExifInterface(it).getLatLong()?.let { coordinates -> coordinates[0] to coordinates[1] } }
    }

    private fun mediaStoreOriginalUri(uri: Uri): Uri {
        if (uri.authority != "media" ||
            context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return uri
        return try {
            MediaStore.setRequireOriginal(uri)
        } catch (error: CancellationException) {
            throw error
        } catch (error: SecurityException) {
            throw error
        } catch (_: Exception) {
            uri
        }
    }

    private fun videoLocation(uri: Uri): Pair<Double, Double>? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val value = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION) ?: return null
            val match = ISO_6709_LOCATION.find(value) ?: return null
            val latitude = match.groupValues[1].toDoubleOrNull() ?: return null
            val longitude = match.groupValues[2].toDoubleOrNull() ?: return null
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) null else latitude to longitude
        } catch (error: CancellationException) {
            throw error
        } catch (error: SecurityException) {
            throw error
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun loadSmallBitmap(uri: Uri): Bitmap? {
        val thumbnail = optionalRead {
            context.contentResolver.loadThumbnail(uri, Size(HASH_IMAGE_SIZE, HASH_IMAGE_SIZE), null)
        }
        if (thumbnail != null) return thumbnail

        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: return null
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > HASH_IMAGE_SIZE || bounds.outHeight / sampleSize > HASH_IMAGE_SIZE) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val imageStream = resolver.openInputStream(uri) ?: return null
        return imageStream.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun differenceHash(bitmap: Bitmap): String {
        var hash = 0L
        for (y in 0 until HASH_HEIGHT) {
            var previous = grayscale(bitmap.getPixel(sampleX(0, bitmap.width), sampleY(y, bitmap.height)))
            for (x in 1 until HASH_WIDTH) {
                val current = grayscale(bitmap.getPixel(sampleX(x, bitmap.width), sampleY(y, bitmap.height)))
                hash = hash shl 1
                if (previous > current) hash = hash or 1L
                previous = current
            }
        }
        return java.lang.Long.toHexString(hash).padStart(16, '0')
    }

    private fun sampleX(index: Int, width: Int): Int =
        ((index + 0.5f) * width / HASH_WIDTH).toInt().coerceIn(0, width - 1)

    private fun sampleY(index: Int, height: Int): Int =
        ((index + 0.5f) * height / HASH_HEIGHT).toInt().coerceIn(0, height - 1)

    private fun grayscale(pixel: Int): Int {
        val red = pixel shr 16 and 0xFF
        val green = pixel shr 8 and 0xFF
        val blue = pixel and 0xFF
        return (red * 299 + green * 587 + blue * 114) / 1_000
    }

    companion object {
        const val MAX_HAMMING_DISTANCE = 7
        private const val HASH_IMAGE_SIZE = 64
        private const val HASH_WIDTH = 9
        private const val HASH_HEIGHT = 8
        private const val STREAM_BUFFER_SIZE = 32 * 1024
        private val ISO_6709_LOCATION = Regex("([+-]\\d{1,3}(?:\\.\\d+)?)([+-]\\d{1,3}(?:\\.\\d+)?)/")
    }
}
