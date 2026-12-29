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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import com.smartarchive.tv.data.CameraGroup
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.MediaPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Panel = Color(0xFF14262F)
private val Raised = Color(0xFF1B333D)
private val Mint = Color(0xFF68D8C5)
private val Gold = Color(0xFFF1B66A)
private val Paper = Color(0xFFE7F0ED)
private val Muted = Color(0xFFA5B8B8)

@Composable
fun CameraView(
    pendingCount: Int,
    loadGroups: suspend () -> List<CameraGroup>,
    loadCameraMedia: suspend (String, Int) -> MediaPage,
    onOpen: (MediaEntry) -> Unit,
    onStarted: () -> Unit,
    onRefresh: () -> Unit
) {
    var groups by remember { mutableStateOf<List<CameraGroup>>(emptyList()) }
    var selectedCamera by remember { mutableStateOf<CameraGroup?>(null) }
    var entries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        onStarted()
        while (true) {
            delay(2_000)
            onRefresh()
        }
    }
    LaunchedEffect(pendingCount) {
        groups = loadGroups()
    }
    LaunchedEffect(selectedCamera?.name, pendingCount) {
        val camera = selectedCamera?.name
        if (camera == null) {
            entries = emptyList()
            hasMore = false
        } else {
            val page = loadCameraMedia(camera, 0)
            entries = page.entries
            hasMore = page.hasMore
        }
    }

    fun loadMore() {
        val camera = selectedCamera?.name ?: return
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            try {
                val page = loadCameraMedia(camera, entries.size)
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
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("مرور بر پایهٔ دوربین", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        pendingCount > 0 -> "خواندن مدل دوربین عکس‌ها: $pendingCount فایل باقی مانده"
                        groups.isEmpty() -> "هنوز رسانه‌ای با اطلاعات دوربین نیست"
                        else -> "${groups.size} دوربین · رسانه‌های هر دستگاه"
                    },
                    color = Muted,
                    fontSize = 15.sp
                )
            }
            if (selectedCamera != null) {
                OutlinedButton(onClick = { selectedCamera = null }) { Text("بازگشت به دوربین‌ها") }
            }
        }
        if (pendingCount > 0) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = Mint,
                trackColor = Raised
            )
        }

        when {
            selectedCamera == null && groups.isEmpty() ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (pendingCount > 0) "با ادامهٔ خواندن EXIF، دوربین‌ها اینجا ظاهر می‌شوند."
                        else "اطلاعات دوربین در رسانه‌ها پیدا نشد.",
                        color = Muted,
                        fontSize = 19.sp
                    )
                }
            selectedCamera == null -> {
                val gridState = rememberLazyGridState()
                LaunchedEffect(gridState, groups.size) {
                    snapshotFlow {
                        val layout = gridState.layoutInfo
                        (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                    }.collect { (lastVisible, totalItems) ->
                        if (totalItems > 0 && lastVisible >= totalItems - 4 && pendingCount == 0) onRefresh()
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(groups, key = { it.name }) { group ->
                        CameraGroupCard(
                            group = group,
                            onClick = { selectedCamera = group }
                        )
                    }
                }
            }
            else -> {
                val camera = selectedCamera!!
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
                    columns = GridCells.Fixed(5),
                    state = gridState,
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "camera-header", span = { GridItemSpan(5) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(camera.name, color = Gold, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${camera.count} رسانه", color = Muted, fontSize = 14.sp)
                        }
                    }
                    items(entries, key = { it.uri }) { entry ->
                        CameraMediaCard(entry = entry, onClick = { onOpen(entry) })
                    }
                    if (hasMore) {
                        item(key = "more-camera-media", span = { GridItemSpan(5) }) {
                            OutlinedButton(
                                onClick = ::loadMore,
                                enabled = !loadingMore,
                                modifier = Modifier.fillMaxWidth().height(64.dp)
                            ) {
                                Text(if (loadingMore) "در حال بارگذاری…" else "رسانه‌های بیشتر")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraGroupCard(group: CameraGroup, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Color(0xFF29434D)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
    ) {
        Column {
            CameraPreview(uri = group.previewUri, modifier = Modifier.fillMaxWidth().height(112.dp))
            Text(
                group.name,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                color = Paper,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${group.count} رسانه",
                modifier = Modifier.padding(horizontal = 12.dp),
                color = Muted,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun CameraMediaCard(entry: MediaEntry, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(116.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Color(0xFF29434D)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
    ) {
        CameraPreview(uri = entry.uri, modifier = Modifier.fillMaxWidth().height(104.dp))
    }
}

@Composable
private fun CameraPreview(uri: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
        value = if (uri == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.loadThumbnail(Uri.parse(uri), Size(420, 420), null)
                }.getOrNull()
            }
        }
    }
    Box(modifier = modifier.background(Raised), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("دوربین", color = Muted, fontSize = 13.sp)
        }
    }
}
