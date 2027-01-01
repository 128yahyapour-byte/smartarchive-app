package com.smartarchive.tv.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.MediaPage
import com.smartarchive.tv.data.PlaceProgress
import com.smartarchive.tv.data.PlaceSuggestion
import com.smartarchive.tv.data.PlaceSuggestionsPage
import com.smartarchive.tv.data.PlacesPage
import com.smartarchive.tv.data.PlaceSummary
import com.smartarchive.tv.data.formatPersianLatLng
import com.smartarchive.tv.data.formatPersianPair
import com.smartarchive.tv.data.toPersianDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


@Composable
fun PlacesView(
    progress: PlaceProgress,
    loadPlaces: suspend (Int) -> PlacesPage,
    loadPlaceMedia: suspend (Long, Int) -> MediaPage,
    loadPlaceSuggestions: suspend (Long, Int) -> PlaceSuggestionsPage,
    onAcceptSuggestion: suspend (String) -> Unit,
    onDismissSuggestion: suspend (String) -> Unit,
    onOpen: (MediaEntry) -> Unit,
    onStarted: () -> Unit,
    onRefresh: () -> Unit
) {
    var places by remember { mutableStateOf<List<PlaceSummary>>(emptyList()) }
    var placesHasMore by remember { mutableStateOf(false) }
    var placesLoading by remember { mutableStateOf(false) }
    var placeMediaLoading by remember { mutableStateOf(false) }
    var selectedPlace by remember { mutableStateOf<PlaceSummary?>(null) }
    var placeMedia by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var placeMediaHasMore by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var suggestionsHasMore by remember { mutableStateOf(false) }
    var placeRevision by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = selectedPlace != null) { selectedPlace = null }

    LaunchedEffect(Unit) {
        onStarted()
        while (true) {
            delay(2_000)
            onRefresh()
        }
    }
    LaunchedEffect(progress.imagesScanned, progress.pendingAssign, progress.pendingSuggest, progress.totalPlaces) {
        val page = loadPlaces(0)
        places = page.places
        placesHasMore = page.hasMore
        selectedPlace?.let { current ->
            page.places.firstOrNull { it.id == current.id }?.let { selectedPlace = it }
        }
    }
    LaunchedEffect(selectedPlace?.id, placeRevision) {
        val placeId = selectedPlace?.id
        if (placeId == null) {
            placeMedia = emptyList()
            placeMediaHasMore = false
            suggestions = emptyList()
            suggestionsHasMore = false
        } else {
            val mediaPage = loadPlaceMedia(placeId, 0)
            placeMedia = mediaPage.entries.distinctBy { it.uri }
            placeMediaHasMore = mediaPage.hasMore
            val suggestionPage = loadPlaceSuggestions(placeId, 0)
            suggestions = suggestionPage.suggestions.distinctBy { it.mediaUri }
            suggestionsHasMore = suggestionPage.hasMore
        }
    }

    fun loadMorePlaces() {
        if (placesLoading || !placesHasMore) return
        placesLoading = true
        scope.launch {
            try {
                val page = loadPlaces(places.size)
                places = (places + page.places).distinctBy { it.id }
                placesHasMore = page.hasMore
            } finally {
                placesLoading = false
            }
        }
    }

    fun loadMorePlaceMedia() {
        val placeId = selectedPlace?.id ?: return
        if (placeMediaHasMore && !placeMediaLoading) {
            placeMediaLoading = true
            scope.launch {
                try {
                    val page = loadPlaceMedia(placeId, placeMedia.size)
                    placeMedia = (placeMedia + page.entries).distinctBy { it.uri }
                    placeMediaHasMore = page.hasMore
                } finally {
                    placeMediaLoading = false
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("مرور بر اساس مکان", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = when {
                        progress.imagesScanned < progress.imagesTotal ->
                            "خواندن مکان عکس‌ها: ${progress.imagesScanned} از ${progress.imagesTotal}"
                        progress.pendingAssign > 0 ->
                            "گروه‌بندی مکان‌ها · ${progress.pendingAssign} عکس در صف"
                        progress.pendingSuggest > 0 ->
                            "پیشنهاد مکان برای عکس‌های بی‌مکان"
                        else -> "${progress.totalPlaces} مکان · ${progress.imagesLocated} عکس مکان‌دار"
                    },
                    color = Muted,
                    fontSize = 15.sp
                )
            }
            if (selectedPlace != null) {
                OutlinedButton(onClick = { selectedPlace = null }) { Text("بازگشت به مکان‌ها") }
            }
        }
        if (progress.isWorking) {
            val scanned = progress.imagesScanned
            val total = progress.imagesTotal.coerceAtLeast(1)
            LinearProgressIndicator(
                progress = { (scanned.toFloat() / total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = Mint,
                trackColor = Raised
            )
        }

        when {
            selectedPlace == null && places.isEmpty() && progress.imagesTotal == 0 ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("هنوز رسانه‌ای در آرشیو نیست", color = Muted, fontSize = 21.sp)
                }
            selectedPlace == null && places.isEmpty() ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "هنوز مکانی پیدا نشده؛ عکس‌های مکان‌دار پس از خواندن EXIF اینجا گروه‌بندی می‌شوند.",
                        color = Muted,
                        fontSize = 19.sp
                    )
                }
            selectedPlace == null -> {
                val gridState = rememberLazyGridState()
                LaunchedEffect(gridState, places.size, placesHasMore) {
                    if (!placesHasMore) return@LaunchedEffect
                    snapshotFlow {
                        val layout = gridState.layoutInfo
                        (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                    }.collect { (lastVisible, totalItems) ->
                        if (totalItems > 0 && lastVisible >= totalItems - 4) loadMorePlaces()
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(places, key = { index, place -> "place-$index-${place.id}" }) { _, place ->
                        PlaceCard(place = place, onClick = { selectedPlace = place })
                    }
                    if (placesHasMore) {
                        item(key = "more-places") {
                            OutlinedButton(
                                onClick = ::loadMorePlaces,
                                enabled = !placesLoading,
                                modifier = Modifier.fillMaxWidth().height(72.dp)
                            ) {
                                Text(if (placesLoading) "در حال بارگذاری…" else "مکان‌های بیشتر")
                            }
                        }
                    }
                }
            }
            else -> {
                val place = selectedPlace!!
                val mediaGridState = rememberLazyGridState()
                LaunchedEffect(mediaGridState, placeMedia.size, placeMediaHasMore) {
                    if (!placeMediaHasMore) return@LaunchedEffect
                    snapshotFlow {
                        val layout = mediaGridState.layoutInfo
                        (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                    }.collect { (lastVisible, totalItems) ->
                        if (totalItems > 0 && lastVisible >= totalItems - 6) loadMorePlaceMedia()
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    state = mediaGridState,
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "place-header-${place.id}", span = { GridItemSpan(5) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(place.name, color = Gold, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                            if (place.address.isNotBlank()) {
                                Text(place.address, color = Paper, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                "${toPersianDigits(place.mediaCount.toString())} رسانه · موقعیت دقیق: ${formatPersianPair(place.latitude, place.longitude)}",
                                color = Muted,
                                fontSize = 13.sp
                            )
                        }
                    }
                    itemsIndexed(placeMedia, key = { index, entry -> "place-media-$index-${entry.uri}" }) { _, entry ->
                        PlaceMediaCard(entry = entry, suggested = false, onOpen = { onOpen(entry) })
                    }
                    if (suggestions.isNotEmpty()) {
                        item(key = "suggestions-header-${place.id}", span = { GridItemSpan(5) }) {
                            Text(
                                "پیشنهادشده بر پایهٔ نزدیک‌ترین زمان · پذیرش یا رد کنید",
                                color = Gold,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        itemsIndexed(suggestions, key = { index, suggestion -> "suggestion-$index-${suggestion.mediaUri}" }) { _, suggestion ->
                            PlaceSuggestionCard(
                                suggestion = suggestion,
                                onAccept = {
                                    scope.launch {
                                        try {
                                            onAcceptSuggestion(suggestion.mediaUri)
                                        } catch (error: kotlinx.coroutines.CancellationException) {
                                            throw error
                                        } catch (_: Exception) {
                                        }
                                        placeRevision += 1
                                    }
                                },
                                onDismiss = {
                                    scope.launch {
                                        try {
                                            onDismissSuggestion(suggestion.mediaUri)
                                        } catch (error: kotlinx.coroutines.CancellationException) {
                                            throw error
                                        } catch (_: Exception) {
                                        }
                                        placeRevision += 1
                                    }
                                }
                            )
                        }
                    }
                    if (placeMediaHasMore) {
                        item(key = "more-place-media", span = { GridItemSpan(5) }) {
                            OutlinedButton(
                                onClick = ::loadMorePlaceMedia,
                                modifier = Modifier.fillMaxWidth().height(64.dp)
                            ) {
                                Text("رسانه‌های بیشتر")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceCard(place: PlaceSummary, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(226.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Line),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
    ) {
        Column {
            PlacePreview(uri = place.previewUri, modifier = Modifier.fillMaxWidth().height(122.dp))
            Text(
                place.name,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp),
                color = Paper,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (place.address.isNotBlank()) {
                Text(
                    place.address,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "${toPersianDigits(place.mediaCount.toString())} رسانه · ${formatPersianPair(place.latitude, place.longitude)}",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                color = Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlacePreview(uri: String?, modifier: Modifier = Modifier) {
    MediaImageThumbnail(
        uri = uri,
        modifier = modifier,
        placeholderText = "مکان"
    )
}

@Composable
private fun PlaceMediaCard(entry: MediaEntry, suggested: Boolean, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Line),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
    ) {
        Column {
            PlacePreview(uri = entry.uri, modifier = Modifier.fillMaxWidth().height(104.dp))
            Text(
                when {
                    suggested -> "پیشنهادشده"
                    entry.isVideo -> "ویدیو"
                    else -> "عکس"
                },
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                color = if (suggested) Gold else Muted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun PlaceSuggestionCard(
    suggestion: PlaceSuggestion,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().height(196.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = BorderStroke(1.dp, Gold)
    ) {
        Column {
            PlacePreview(uri = suggestion.mediaUri, modifier = Modifier.fillMaxWidth().height(100.dp))
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = onAccept,
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text("پذیرفتن", fontSize = 12.sp)
                }
                TextButton(onClick = onDismiss) {
                    Text("رد کردن", fontSize = 12.sp, color = Muted)
                }
            }
        }
    }
}

private fun formatCoordinate(value: Double): String = "%.3f".format(value)
