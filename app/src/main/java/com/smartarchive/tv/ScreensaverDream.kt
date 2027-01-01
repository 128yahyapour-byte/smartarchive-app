package com.smartarchive.tv

import android.graphics.ImageDecoder
import android.service.dreams.DreamService
import android.widget.ImageView
import com.smartarchive.tv.data.ArchiveDatabase
import java.util.concurrent.Executors

/**
 * محافظ نمایشگر تلویزیون: آرشیو یا مجموعهٔ انتخاب‌شده را به‌صورت اسلایدی کم‌نور و
 * بی‌صدا نشان می‌دهد؛ فایل‌های حساس نشان داده نمی‌شوند و فقط خواندن سادهٔ تصویر
 * انجام می‌شود، بدون پردازش سنگین.
 */
class ScreensaverDream : DreamService() {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val loader = Executors.newSingleThreadExecutor()
    private var database: ArchiveDatabase? = null
    private var image: ImageView? = null
    private var playlist: List<String> = emptyList()
    private var index = 0
    private var currentBitmap: android.graphics.Bitmap? = null
    private val advance = Runnable { showNext() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        setFullscreen(true)
        setContentView(R.layout.dream_slideshow)
        image = findViewById(R.id.dream_image)
        database = ArchiveDatabase(this)
        if (!database!!.screensaverEnabled()) {
            // خاموش از تنظیمات برنامه: محافظ صفحه بسته می‌شود تا صفحه سیاه نماند.
            finish()
            return
        }
        playlist = database!!.screensaverPlaylist()
        if (playlist.isEmpty()) {
            finish()
            return
        }
        showNext()
    }

    override fun onDetachedFromWindow() {
        mainHandler.removeCallbacks(advance)
        loader.shutdownNow()
        database?.close()
        database = null
        image?.setImageDrawable(null)
        image = null
        currentBitmap?.let { bitmap -> runCatching { bitmap.recycle() } }
        currentBitmap = null
        super.onDetachedFromWindow()
    }

    private fun showNext() {
        val db = database ?: return
        val currentImage = image ?: return
        if (playlist.isEmpty()) {
            finish()
            return
        }
        val uri = playlist[index % playlist.size]
        index = (index + 1) % playlist.size
        runCatching {
            loader.execute {
                val bitmap = decodeDreamImage(uri)
                mainHandler.post {
                    if (image !== currentImage || database !== db) return@post
                    if (bitmap == null) {
                        // این فایل قابل خواندن نیست؛ از فهرست حذف و فایل بعدی را نشان بده.
                        playlist = playlist - uri
                        if (playlist.isEmpty()) finish() else showNext()
                    } else {
                        currentImage.setImageBitmap(bitmap)
                        currentImage.imageAlpha = IMAGE_ALPHA
                        currentBitmap = bitmap
                        mainHandler.removeCallbacks(advance)
                        mainHandler.postDelayed(advance, INTERVAL_MS)
                    }
                }
            }
        }
    }

    private fun decodeDreamImage(uri: String): android.graphics.Bitmap? {
        return try {
            val source = ImageDecoder.createSource(
                contentResolver,
                android.net.Uri.parse(uri)
            )
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width
                val height = info.size.height
                val maxSide = maxOf(width, height)
                if (maxSide > MAX_DECODE_SIDE) {
                    val scale = MAX_DECODE_SIDE.toFloat() / maxSide
                    decoder.setTargetSize(
                        (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val INTERVAL_MS = 12_000L
        private const val IMAGE_ALPHA = 150
        private const val MAX_DECODE_SIDE = 1920
    }
}
