package com.smartarchive.tv.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.SlideshowPage
import com.smartarchive.tv.data.SlideshowSource
import com.smartarchive.tv.data.SlideshowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException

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
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            sourceLabel(source),
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (totalCount > 0) "${currentPosition + 1} از $totalCount" else "${sourceLabel(source)} · بدون رسانه",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("بستن") }
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        loading && currentEntry == null -> Text("در حال آماده‌سازی نمایش…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        currentEntry == null -> Text(errorMessage.ifBlank { "در این بخش رسانه‌ای برای نمایش نیست." }, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        modifier = Modifier.height(58.dp)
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
                        modifier = Modifier.height(58.dp).focusRequester(startFocus)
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
                        modifier = Modifier.height(58.dp)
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
                        modifier = Modifier.height(52.dp)
                    ) { Text("فاصله −") }
                    Text("${intervalSeconds} ثانیه", color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp)
                    OutlinedButton(
                        onClick = {
                            intervalSeconds = (intervalSeconds + 1).coerceAtMost(30)
                            currentEntry?.let { saveState(source.key, currentPosition, it.uri, intervalSeconds, randomOrder) }
                        },
                        enabled = intervalSeconds < 30,
                        modifier = Modifier.height(52.dp)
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
                        modifier = Modifier.height(52.dp)
                    ) { Text(if (randomOrder) "ترتیب: تصادفی" else "ترتیب: تاریخی") }
                    OutlinedButton(
                        onClick = { fadeEnabled = !fadeEnabled },
                        modifier = Modifier.height(52.dp)
                    ) { Text(if (fadeEnabled) "محو: روشن" else "محو: خاموش") }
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
        ExoPlayer.Builder(context).build().apply {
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
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                useController = false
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
    val bitmap by produceState<Bitmap?>(initialValue = null, entry.uri) {
        value = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.loadThumbnail(
                    Uri.parse(entry.uri),
                    Size(1920, 1080),
                    null
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                null
            }
        }
    }
    DisposableEffect(bitmap) {
        onDispose { bitmap?.takeIf { !it.isRecycled }?.recycle() }
    }
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = entry.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("عکس", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val FADE_MS = 500

private fun sourceLabel(source: SlideshowSource): String = when (source.kind) {
    "collection" -> "مجموعه"
    "search" -> "نتایج جست‌وجو"
    "favorites" -> "علاقه‌مندی‌ها"
    else -> "کل گالری"
}
