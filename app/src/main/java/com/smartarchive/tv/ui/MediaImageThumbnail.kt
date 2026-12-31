package com.smartarchive.tv.ui

import android.content.Context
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
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.smartarchive.tv.image.THUMBNAIL_SIZE_PX
import com.smartarchive.tv.image.ThumbnailRequest

internal fun thumbnailModel(context: Context, uri: String, isVideo: Boolean): ImageRequest =
    ImageRequest.Builder(context)
        .data(ThumbnailRequest(uri, isVideo))
        .size(THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX)
        .scale(Scale.FIT)
        .precision(Precision.INEXACT)
        .crossfade(false)
        .build()

/** Shared fast, disk-cached grid thumbnail used by every gallery outside the main timeline. */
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
        uri?.let { value -> thumbnailModel(context, value, isVideo) }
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
