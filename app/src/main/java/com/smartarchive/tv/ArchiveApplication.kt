package com.smartarchive.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.memory.MemoryCache
import com.smartarchive.tv.image.ThumbnailFetcherFactory
import com.smartarchive.tv.image.ThumbnailKeyer
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

/**
 * Application-wide image loader tuned for very large archives on TV boxes: few parallel
 * decoders, bounded memory cache, and a persistent thumbnail cache for grid browsing.
 */
class ArchiveApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val fetcherDispatcher = Executors.newFixedThreadPool(3) { runnable ->
            Thread(runnable, "archive-image-fetch")
        }.asCoroutineDispatcher()
        val decoderDispatcher = Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "archive-image-decode")
        }.asCoroutineDispatcher()
        return ImageLoader.Builder(this)
            .components {
                add(ThumbnailKeyer())
                add(ThumbnailFetcherFactory())
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .fetcherDispatcher(fetcherDispatcher)
            .decoderDispatcher(decoderDispatcher)
            .bitmapFactoryMaxParallelism(2)
            .crossfade(false)
            .build()
    }
}
