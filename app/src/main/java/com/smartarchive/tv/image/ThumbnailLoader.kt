package com.smartarchive.tv.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.Options
import kotlinx.coroutines.CancellationException
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.source
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Size bucket used by every grid thumbnail so one cached image serves all grids. */
const val THUMBNAIL_SIZE_PX = 512

data class ThumbnailRequest(
    val uri: String,
    val isVideo: Boolean
)

class ThumbnailKeyer : Keyer<ThumbnailRequest> {
    override fun key(data: ThumbnailRequest, options: Options): String =
        "thumb:$THUMBNAIL_SIZE_PX:${data.uri}"
}

class ThumbnailFetcherFactory : Fetcher.Factory<ThumbnailRequest> {
    override fun create(data: ThumbnailRequest, options: Options, imageLoader: ImageLoader): Fetcher =
        ThumbnailFetcher(data, options)
}

/**
 * Loads small grid thumbnails through [android.content.ContentResolver.loadThumbnail] (the
 * system/provider thumbnail cache) and keeps a bounded JPEG copy in the app cache directory.
 * Full-screen requests still use Coil's regular content fetcher so they keep full quality.
 */
private class ThumbnailFetcher(
    private val data: ThumbnailRequest,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val context = options.context
        val key = ThumbnailDiskCache.cacheKey(data.uri)
        ThumbnailDiskCache.cachedFile(context, key)?.let { cached ->
            return SourceResult(
                source = ImageSource(cached.toOkioPath()),
                mimeType = "image/jpeg",
                dataSource = DataSource.DISK
            )
        }

        val uri = Uri.parse(data.uri)
        val thumbnail = try {
            context.contentResolver.loadThumbnail(
                uri,
                Size(THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX),
                null
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

        if (thumbnail != null) {
            val safeBitmap = runCatching {
                if (thumbnail.config == Bitmap.Config.HARDWARE) {
                    thumbnail.copy(Bitmap.Config.ARGB_8888, false) ?: thumbnail
                } else {
                    thumbnail
                }
            }.getOrDefault(thumbnail)
            ThumbnailDiskCache.store(context, key, safeBitmap)
            return DrawableResult(
                drawable = BitmapDrawable(context.resources, safeBitmap),
                isSampled = false,
                dataSource = DataSource.DISK
            )
        }

        // Some document providers do not implement thumbnails; decode the original as a fallback.
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } ?: throw IOException("Unable to open '$uri'.")
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?: if (data.isVideo) "video/*" else "image/*"
        return SourceResult(
            source = ImageSource(input.source().buffer(), context),
            mimeType = type,
            dataSource = DataSource.DISK
        )
    }
}

private object ThumbnailDiskCache {
    private const val MAX_BYTES = 256L * 1024L * 1024L
    private const val MAX_FILES = 20_000
    private const val TRIM_WRITE_INTERVAL = 128L
    private const val TRIM_TIME_INTERVAL_MS = 120_000L
    private const val DIRECTORY_NAME = "media_thumbs_v1"

    private val trimExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "archive-thumb-trim").apply { isDaemon = true }
    }
    private val writesSinceTrim = AtomicLong(0)
    private val lastTrimAt = AtomicLong(0)
    private val trimScheduled = AtomicBoolean(false)

    fun cacheKey(uri: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$THUMBNAIL_SIZE_PX|$uri".toByteArray())
        return buildString(digest.size * 2) {
            digest.forEach { byte ->
                append(((byte.toInt() and 0xFF) shr 4).toString(16))
                append((byte.toInt() and 0x0F).toString(16))
            }
        }
    }

    fun cachedFile(context: Context, key: String): File? {
        val file = File(directory(context), "$key.jpg")
        return if (file.isFile && file.length() > 0L) file else null
    }

    fun store(context: Context, key: String, bitmap: Bitmap) {
        val dir = directory(context)
        if (!dir.isDirectory && !dir.mkdirs()) return
        val target = File(dir, "$key.jpg")
        val temp = File(dir, "$key.${Thread.currentThread().id}.tmp")
        val written = runCatching {
            temp.outputStream().buffered().use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 84, out)) {
                    throw IOException("Could not compress thumbnail.")
                }
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) throw IOException("Could not store thumbnail.")
            true
        }.getOrElse {
            runCatching { temp.delete() }
            false
        }
        if (written) {
            scheduleTrim(dir)
        } else {
            runCatching { target.delete() }
        }
    }

    private fun directory(context: Context): File = File(context.cacheDir, DIRECTORY_NAME)

    private fun scheduleTrim(dir: File) {
        val now = System.currentTimeMillis()
        val writes = writesSinceTrim.incrementAndGet()
        if (writes < TRIM_WRITE_INTERVAL && now - lastTrimAt.get() < TRIM_TIME_INTERVAL_MS) return
        if (!trimScheduled.compareAndSet(false, true)) return
        runCatching {
            trimExecutor.execute {
                try {
                    trim(dir)
                } finally {
                    trimScheduled.set(false)
                }
            }
        }.onFailure {
            trimScheduled.set(false)
        }
    }

    private fun trim(dir: File) {
        lastTrimAt.set(System.currentTimeMillis())
        writesSinceTrim.set(0)
        val files = dir.listFiles() ?: return
        val now = System.currentTimeMillis()
        var totalBytes = 0L
        val images = ArrayList<File>(files.size)
        for (file in files) {
            val name = file.name
            if (name.endsWith(".tmp")) {
                if (now - file.lastModified() > 60_000L) runCatching { file.delete() }
                continue
            }
            if (!name.endsWith(".jpg")) continue
            totalBytes += file.length()
            images.add(file)
        }
        if (totalBytes <= MAX_BYTES && images.size <= MAX_FILES) return
        images.sortBy { it.lastModified() }
        var remainingBytes = totalBytes
        var remainingFiles = images.size
        for (file in images) {
            if (remainingBytes <= MAX_BYTES && remainingFiles <= MAX_FILES) break
            if (now - file.lastModified() < 60_000L) continue
            val size = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                remainingBytes -= size
                remainingFiles--
            }
        }
    }
}
