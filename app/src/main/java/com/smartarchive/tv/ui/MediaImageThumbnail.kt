package com.smartarchive.tv.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.size.Scale

/** Shared, high-quality Coil-backed thumbnail used by grids outside the main timeline. */
@Composable
internal fun MediaImageThumbnail(
    uri: String?,
    modifier: Modifier = Modifier,
    isVideo: Boolean = false,
    placeholderText: String = if (isVideo) "ویدیو" else "عکس",
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val model = remember(uri, isVideo) {
        uri?.let { value ->
            ImageRequest.Builder(context)
                .data(Uri.parse(value))
                .size(480, 480)
                .scale(Scale.FILL)
                .crossfade(true)
                .apply {
                    if (isVideo) decoderFactory(VideoFrameDecoder.Factory())
                }
                .build()
        }
    }
    Box(
        modifier = modifier.background(Color(0xFFE5E5EA)),
        contentAlignment = Alignment.Center
    ) {
        Text(placeholderText, color = Color(0xFF8E8E93), fontSize = 14.sp)
        if (uri != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
