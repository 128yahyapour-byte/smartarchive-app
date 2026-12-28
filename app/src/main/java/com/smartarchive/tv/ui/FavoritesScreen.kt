package com.smartarchive.tv.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Panel = Color(0xFF14262F)
private val Raised = Color(0xFF1B333D)
private val Mint = Color(0xFF68D8C5)
private val Gold = Color(0xFFF1B66A)
private val Paper = Color(0xFFE7F0ED)
private val Muted = Color(0xFFA5B8B8)

@Composable
fun FavoritesView(
    loadFavorites: suspend (Int) -> MediaPage,
    favoriteCount: Int,
    onOpen: (MediaEntry) -> Unit,
    onStartSlideshow: () -> Unit
) {
    var entries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(favoriteCount) {
        val page = loadFavorites(0)
        entries = page.entries
        hasMore = page.hasMore
    }
    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            try {
                val page = loadFavorites(entries.size)
                entries = entries + page.entries
                hasMore = page.hasMore
            } finally {
                loadingMore = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "علاقه‌مندی‌ها",
                color = Paper,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold
            )
            Button(
                onClick = onStartSlideshow,
                enabled = entries.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Paper)
            ) {
                Text("نمایش اسلایدی علاقه‌مندی‌ها")
            }
        }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "هنوز رسانه‌ای به علاقه‌مندی‌ها اضافه نشده؛ از دیالوگ جزئیات هر عکس یا ویدیو علامت بزن.",
                    color = Muted,
                    fontSize = 19.sp
                )
            }
        } else {
            val gridState = rememberLazyGridState()
            LaunchedEffect(gridState, entries.size, hasMore) {
                if (!hasMore) return@LaunchedEffect
                snapshotFlow {
                    val layout = gridState.layoutInfo
                    (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                }.collect { (lastVisible, totalItems) ->
                    if (totalItems > 0 && lastVisible >= totalItems - 6) loadMore()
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
                items(entries, key = { it.uri }) { entry ->
                    FavoriteCard(entry = entry, onClick = { onOpen(entry) })
                }
                if (hasMore) {
                    item(key = "more-favorites") {
                        OutlinedButton(
                            onClick = ::loadMore,
                            enabled = !loadingMore,
                            modifier = Modifier.fillMaxWidth().height(72.dp)
                        ) {
                            Text(if (loadingMore) "در حال بارگذاری…" else "بیشتر")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteCard(entry: MediaEntry, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(184.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Color(0xFF29434D)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
    ) {
        Column {
            FavoriteThumbnail(entry = entry, modifier = Modifier.fillMaxWidth().height(112.dp))
            Text(
                entry.name,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                color = Paper,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FavoriteThumbnail(entry: MediaEntry, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, entry.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(
                    Uri.parse(entry.uri),
                    Size(360, 360),
                    null
                )
            }.getOrNull()
        }
    }
    Box(modifier = modifier.background(Raised), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(if (entry.isVideo) "ویدیو" else "عکس", color = Muted, fontSize = 14.sp)
        }
    }
}
