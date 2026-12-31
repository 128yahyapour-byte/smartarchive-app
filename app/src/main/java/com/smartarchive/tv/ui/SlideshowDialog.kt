package com.smartarchive.tv.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.SlideshowPage
import com.smartarchive.tv.data.SlideshowSource
import com.smartarchive.tv.data.SlideshowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException
import kotlin.math.roundToInt

@Composable
internal fun SlideshowDialog(
    source: SlideshowSource,
    loadPage: suspend (SlideshowSource, Int, Int, Boolean) -> SlideshowPage,
    loadState: suspend (String) -> SlideshowState?,
    findPosition: suspend (SlideshowSource, String, Boolean) -> Int?,
    saveState: (String, Int, String, Int, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val startFocus = remember(source.key) { FocusRequester() }
    var currentEntry by remember(source.key) { mutableStateOf<MediaEntry?>(null) }
    var currentPosition by remember(source.key) { mutableStateOf(0) }
    var totalCount by remember(source.key) { mutableStateOf(0) }
    var intervalSeconds by remember(source.key) { mutableStateOf(10) }
    var randomOrder by remember(source.key) { mutableStateOf(false) }
    var isPlaying by remember(source.key) { mutableStateOf(false) }
    var fadeEnabled by remember(source.key) { mutableStateOf(true) }
    var loading by remember(source.key) { mutableStateOf(true) }
    var resumeAvailable by remember(source.key) { mutableStateOf(false) }
    var initialized by remember(source.key) { mutableStateOf(false) }
    var errorMessage by remember(source.key) { mutableStateOf("") }
    var playbackKey by remember(source.key) { mutableStateOf(0) }

    suspend fun loadAt(position: Int, orderIsRandom: Boolean = randomOrder) {
        val count = totalCount
        if (count <= 0) return
        val target = ((position % count) + count) % count
        loading = true
        errorMessage = ""
        try {
            val page = loadPage(source, target, 1, orderIsRandom)
            totalCount = page.totalCount
            val nextEntry = page.entries.firstOrNull()
            if (nextEntry == null) {
                currentEntry = null
                isPlaying = false
                errorMessage = "رسانه‌ای برای نمایش در این جایگاه پیدا نشد."
            } else {
                currentPosition = target
                currentEntry = nextEntry
                playbackKey++
                resumeAvailable = true
                saveState(source.key, target, nextEntry.uri, intervalSeconds, orderIsRandom)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            isPlaying = false
            errorMessage = exception.message ?: "بارگذاری رسانه انجام نشد."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(source.key) {
        loading = true
        try {
            val saved = loadState(source.key)
            intervalSeconds = saved?.intervalSeconds?.coerceIn(5, 30) ?: 10
            randomOrder = saved?.randomOrder ?: false
            val firstPage = loadPage(source, 0, 1, randomOrder)
            totalCount = firstPage.totalCount
            val savedPosition = saved?.mediaUri?.takeIf { it.isNotBlank() }?.let {
                findPosition(source, it, randomOrder)
            }
            resumeAvailable = savedPosition != null
            val target = savedPosition?.coerceIn(0, (totalCount - 1).coerceAtLeast(0)) ?: 0
            val page = if (target == 0) firstPage else loadPage(source, target, 1, randomOrder)
            totalCount = page.totalCount
            currentPosition = target
            currentEntry = page.entries.firstOrNull()
            if (currentEntry != null) {
                saveState(source.key, target, currentEntry!!.uri, intervalSeconds, randomOrder)
            }
            initialized = true
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            errorMessage = exception.message ?: "بارگذاری نمایش اسلایدی انجام نشد."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(initialized) {
        if (initialized) runCatching { startFocus.requestFocus() }
    }

    LaunchedEffect(isPlaying, currentEntry?.uri, currentPosition, intervalSeconds, loading) {
        val entry = currentEntry
        if (isPlaying && !loading && entry != null && !entry.isVideo && totalCount > 0) {
            delay(intervalSeconds * 1_000L)
            loadAt(currentPosition + 1)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        FullscreenWindowEffect()
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                when {
                    loading && currentEntry == null -> Text(
                        "در حال آماده‌سازی نمایش…",
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    currentEntry == null -> Text(
                        errorMessage.ifBlank { "در این بخش رسانه‌ای برای نمایش نیست." },
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    currentEntry!!.isVideo -> SlideshowVideoPlayer(
                        entry = currentEntry!!,
                        playbackKey = playbackKey,
                        play = isPlaying,
                        onEnded = { scope.launch { loadAt(currentPosition + 1) } }
                    )
                    else -> Crossfade(
                        targetState = currentEntry!!,
                        animationSpec = if (fadeEnabled) tween(durationMillis = FADE_MS) else snap(),
                        label = "slideshow-fade"
                    ) { slideEntry ->
                        SlideshowImage(slideEntry)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        sourceLabel(source),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (totalCount > 0) "${currentPosition + 1} از $totalCount" else "${sourceLabel(source)} · بدون رسانه",
                        color = Color.White.copy(alpha = 0.76f),
                        fontSize = 15.sp
                    )
                }
                OutlinedButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.46f),
                        contentColor = Color.White
                    ),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.42f))
                ) { Text("بستن") }
            }

            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (errorMessage.isNotBlank() && currentEntry != null) {
                        Text(errorMessage, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { scope.launch { loadAt(currentPosition - 1) } },
                            enabled = initialized && totalCount > 1 && !loading,
                            modifier = Modifier.height(54.dp)
                        ) { Text("قبلی") }
                        Button(
                            onClick = {
                                if (!isPlaying) resumeAvailable = true
                                isPlaying = !isPlaying
                                currentEntry?.let {
                                    saveState(source.key, currentPosition, it.uri, intervalSeconds, randomOrder)
                                }
                            },
                            enabled = initialized && currentEntry != null,
                            modifier = Modifier.height(54.dp).focusRequester(startFocus)
                        ) {
                            Text(
                                when {
                                    isPlaying -> "توقف"
                                    resumeAvailable -> "ادامهٔ نمایش"
                                    else -> "شروع نمایش"
                                }
                            )
                        }
                        OutlinedButton(
                            onClick = { scope.launch { loadAt(currentPosition + 1) } },
                            enabled = initialized && totalCount > 1 && !loading,
                            modifier = Modifier.height(54.dp)
                        ) { Text("بعدی") }
                        if (resumeAvailable && currentPosition > 0) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        loadAt(0)
                                        isPlaying = true
                                    }
                                },
                                enabled = !loading
                            ) { Text("شروع از ابتدا") }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                intervalSeconds = (intervalSeconds - 1).coerceAtLeast(5)
                                currentEntry?.let { saveState(source.key, currentPosition, it.uri, intervalSeconds, randomOrder) }
                            },
                            enabled = intervalSeconds > 5,
                            modifier = Modifier.height(48.dp)
                        ) { Text("فاصله −") }
                        Text("${intervalSeconds} ثانیه", color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp)
                        OutlinedButton(
                            onClick = {
                                intervalSeconds = (intervalSeconds + 1).coerceAtMost(30)
                                currentEntry?.let { saveState(source.key, currentPosition, it.uri, intervalSeconds, randomOrder) }
                            },
                            enabled = intervalSeconds < 30,
                            modifier = Modifier.height(48.dp)
                        ) { Text("فاصله +") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val nextOrder = !randomOrder
                                    try {
                                        val first = loadPage(source, 0, 1, nextOrder)
                                        totalCount = first.totalCount
                                        val position = currentEntry?.let { findPosition(source, it.uri, nextOrder) } ?: 0
                                        randomOrder = nextOrder
                                        loadAt(position, nextOrder)
                                    } catch (exception: CancellationException) {
                                        throw exception
                                    } catch (exception: Exception) {
                                        errorMessage = exception.message ?: "تغییر ترتیب نمایش انجام نشد."
                                    }
                                }
                            },
                            enabled = initialized && !loading,
                            modifier = Modifier.height(48.dp)
                        ) { Text(if (randomOrder) "ترتیب: تصادفی" else "ترتیب: تاریخی") }
                        OutlinedButton(
                            onClick = { fadeEnabled = !fadeEnabled },
                            modifier = Modifier.height(48.dp)
                        ) { Text(if (fadeEnabled) "محو: روشن" else "محو: خاموش") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideshowVideoPlayer(
    entry: MediaEntry,
    playbackKey: Int,
    play: Boolean,
    onEnded: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(entry.uri, playbackKey) {
        ExoPlayer.Builder(context)
            .setRenderersFactory(
                DefaultRenderersFactory(context).setEnableDecoderFallback(true)
            )
            .build().apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(entry.uri)))
                prepare()
            }
    }
    val latestOnEnded by rememberUpdatedState(onEnded)
    LaunchedEffect(player, play) {
        player.playWhenReady = play
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) latestOnEnded()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                this.player = player
                isFocusable = false
            }
        },
        update = { it.player = player }
    )
}

@Composable
private fun SlideshowImage(entry: MediaEntry) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val decodeSize = remember(configuration.screenWidthDp, configuration.screenHeightDp, density) {
        val width = (configuration.screenWidthDp * density).roundToInt().coerceAtLeast(640)
        val height = (configuration.screenHeightDp * density).roundToInt().coerceAtLeast(360)
        val maxSide = maxOf(width, height)
        val factor = minOf(1.25f, 2560f / maxSide.toFloat())
        Size(
            (width * factor).roundToInt().coerceAtLeast(640),
            (height * factor).roundToInt().coerceAtLeast(360)
        )
    }
    AsyncImage(
        model = remember(entry.uri, decodeSize) {
            ImageRequest.Builder(context)
                .data(Uri.parse(entry.uri))
                .size(decodeSize.width, decodeSize.height)
                .crossfade(false)
                .build()
        },
        contentDescription = entry.name,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize().background(Color.Black)
    )
}

private const val FADE_MS = 500

private fun sourceLabel(source: SlideshowSource): String = when (source.kind) {
    "collection" -> "مجموعه"
    "search" -> "نتایج جست‌وجو"
    "favorites" -> "علاقه‌مندی‌ها"
    else -> "کل گالری"
}
