package com.smartarchive.tv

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
            // خاموش از تنظیمات برنامه: نمایش چیزی انجام نمی‌شود.
            return
        }
        playlist = database!!.screensaverPlaylist()
        showNext()
    }

    override fun onDetachedFromWindow() {
        mainHandler.removeCallbacks(advance)
        loader.shutdownNow()
        database?.close()
        database = null
        currentBitmap?.takeIf { !it.isRecycled }?.recycle()
        currentBitmap = null
        super.onDetachedFromWindow()
    }

    private fun showNext() {
        val db = database ?: return
        val currentImage = image ?: return
        if (playlist.isEmpty()) {
            playlist = db.screensaverPlaylist()
            if (playlist.isEmpty()) {
                mainHandler.postDelayed(advance, RETRY_MS)
                return
            }
            index = 0
        }
        val uri = playlist[index % playlist.size]
        index = (index + 1) % playlist.size
        loader.execute {
            val bitmap = try {
                contentResolver.loadThumbnail(
                    android.net.Uri.parse(uri),
                    android.util.Size(1920, 1080),
                    null
                )
            } catch (_: Exception) {
                null
            }
            mainHandler.post {
                if (bitmap == null) {
                    // این فایل قابل خواندن نیست؛ از فهرست حذف و فایل بعدی را نشان بده.
                    playlist = playlist - uri
                    showNext()
                } else {
                    currentImage.setImageBitmap(bitmap)
                    currentImage.imageAlpha = IMAGE_ALPHA
                    val previous = currentBitmap
                    currentBitmap = bitmap
                    previous?.takeIf { !it.isRecycled }?.recycle()
                    mainHandler.removeCallbacks(advance)
                    mainHandler.postDelayed(advance, INTERVAL_MS)
                }
            }
        }
    }

    companion object {
        private const val INTERVAL_MS = 12_000L
        private const val RETRY_MS = 60_000L
        private const val IMAGE_ALPHA = 150
    }
}
