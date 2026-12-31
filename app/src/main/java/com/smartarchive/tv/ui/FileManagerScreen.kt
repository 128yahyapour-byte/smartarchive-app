package com.smartarchive.tv.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.smartarchive.tv.processing.BrowserEntry
import com.smartarchive.tv.processing.BrowserListing
import com.smartarchive.tv.processing.BrowserRoot
import com.smartarchive.tv.processing.FileBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Panel = Color(0xFFFFFFFF)
private val Raised = Color(0xFFE5E5EA)
private val Mint = Color(0xFF007AFF)
private val Gold = Color(0xFFFF9500)
private val Paper = Color(0xFF1C1C1E)
private val Muted = Color(0xFF8E8E93)
private val Line = Color(0xFFD1D1D6)

private enum class FileSort { NAME, DATE, SIZE }

private data class PathStep(val label: String, val key: String)

/**
 * فایل منیجر تلویزیونی: مرور فقط‌خواندنی حافظهٔ دستگاه، درایوهای USB و پوشه‌های ثبت‌شده؛
 * ورود به پوشه‌ها، مرتب‌سازی، جزئیات و پیش‌نمایش هر فایل. هیچ فایلی تغییر نمی‌کند.
 */
@Composable
fun FileManagerView(treeSources: List<Pair<String, String>>) {
    val context = LocalContext.current
    val roots = remember(treeSources) { FileBrowser.roots(context, treeSources) }
    var selectedRoot by remember(treeSources) { mutableStateOf(roots.firstOrNull()) }
    var steps by remember { mutableStateOf(listOf<PathStep>()) }
    var listing by remember { mutableStateOf(BrowserListing()) }
    var loading by remember { mutableStateOf(true) }
    var sortMode by remember { mutableStateOf(FileSort.NAME) }
    var preview by remember { mutableStateOf<BrowserEntry?>(null) }
    var reloadToken by remember { mutableStateOf(0) }

    LaunchedEffect(selectedRoot?.id, steps, reloadToken) {
        val root = selectedRoot
        if (root == null) {
            listing = BrowserListing(error = "منبعی برای مرور پیدا نشد")
            loading = false
            return@LaunchedEffect
        }
        loading = true
        val key = steps.lastOrNull()?.key ?: ""
        listing = withContext(Dispatchers.IO) { FileBrowser.list(context, root, key) }
        loading = false
    }

    val sorted = remember(listing, sortMode) {
        val directories = listing.entries.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
        val files = listing.entries.filter { !it.isDirectory }
        val comparator: Comparator<BrowserEntry> = when (sortMode) {
            FileSort.NAME -> compareBy { it.name.lowercase() }
            FileSort.DATE -> compareByDescending { it.modifiedMs }
            FileSort.SIZE -> compareByDescending { it.sizeBytes }
        }
        directories + files.sortedWith(comparator)
    }

    val summary = when {
        loading -> "در حال خواندن…"
        listing.error.isNotBlank() -> "خطا در خواندن پوشه"
        else -> "${listing.dirCount} پوشه · ${listing.fileCount} فایل · ${formatSize(listing.totalBytes)}"
    }
    val pathText = buildString {
        append(selectedRoot?.label ?: "بدون منبع")
        steps.forEach { append(" / ").append(it.label) }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("فایل منیجر", color = Paper, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(summary, color = Muted, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        sortMode = when (sortMode) {
                            FileSort.NAME -> FileSort.DATE
                            FileSort.DATE -> FileSort.SIZE
                            FileSort.SIZE -> FileSort.NAME
                        }
                    },
                    modifier = Modifier.height(46.dp)
                ) {
                    Text(
                        when (sortMode) {
                            FileSort.NAME -> "ترتیب: نام"
                            FileSort.DATE -> "ترتیب: تاریخ"
                            FileSort.SIZE -> "ترتیب: اندازه"
                        }
                    )
                }
                OutlinedButton(onClick = { reloadToken++ }, modifier = Modifier.height(46.dp)) { Text("تازه‌سازی") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            roots.forEach { root ->
                val active = root.id == selectedRoot?.id
                Surface(
                    color = if (active) Mint else Panel,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .border(1.dp, if (active) Mint else Line, RoundedCornerShape(10.dp))
                        .clickable {
                            if (root.id != selectedRoot?.id) {
                                selectedRoot = root
                                steps = emptyList()
                            }
                        }
                ) {
                    Text(
                        root.label,
                        color = if (active) Color.White else Paper,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { steps = steps.dropLast(1) },
                enabled = steps.isNotEmpty(),
                modifier = Modifier.height(46.dp)
            ) { Text("بالاتر") }
            Text(
                pathText,
                color = Paper,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        when {
            loading -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) { Text("در حال خواندن پوشه…", color = Muted, fontSize = 16.sp) }
            listing.error.isNotBlank() -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) { Text(listing.error, color = Gold, fontSize = 16.sp) }
            sorted.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) { Text("این پوشه خالی است", color = Muted, fontSize = 16.sp) }
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sorted, key = { it.key + "|" + it.name }) { entry ->
                    FileRow(
                        entry = entry,
                        onClick = {
                            if (entry.isDirectory) {
                                steps = steps + PathStep(entry.name, entry.key)
                            } else {
                                preview = entry
                            }
                        }
                    )
                }
            }
        }

        if (listing.truncated) {
            Text(
                "این پوشه بزرگ‌تر از آن بود که کامل فهرست شود؛ بخشی از فایل‌ها نمایش داده شده است.",
                color = Gold,
                fontSize = 12.sp
            )
        }
    }

    preview?.let { entry -> FilePreviewDialog(entry = entry, onDismiss = { preview = null }) }
}

@Composable
private fun FileRow(entry: BrowserEntry, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Mint.copy(alpha = 0.10f) else Panel, RoundedCornerShape(12.dp))
            .border(if (focused) 2.dp else 1.dp, if (focused) Mint else Line, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TypeBadge(entry)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                entry.name,
                color = Paper,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(fileMeta(entry), color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (entry.isDirectory) "بازکردن ›" else "جزئیات ›", color = Mint, fontSize = 13.sp)
    }
}

@Composable
private fun TypeBadge(entry: BrowserEntry) {
    val tint = when {
        entry.isDirectory -> Mint
        entry.mimeType.startsWith("image/") -> Color(0xFF34C759)
        entry.mimeType.startsWith("video/") -> Color(0xFFAF52DE)
        entry.mimeType.startsWith("audio/") -> Gold
        else -> Muted
    }
    val label = when {
        entry.isDirectory -> "پوشه"
        else -> entry.name.substringAfterLast('.', "").take(3).uppercase().ifBlank { "فایل" }
    }
    Box(
        modifier = Modifier.size(46.dp).background(tint.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = tint, fontSize = if (label.length <= 3) 11.sp else 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun FilePreviewDialog(entry: BrowserEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.name, color = Paper, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (entry.mimeType.startsWith("image/") || entry.mimeType.startsWith("video/")) {
                    val bitmap by produceState<Bitmap?>(initialValue = null, entry.uri) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.loadThumbnail(Uri.parse(entry.uri), Size(960, 540), null)
                            }.getOrNull()
                        }
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().height(230.dp).background(Raised, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap!!.asImageBitmap(),
                                contentDescription = entry.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("پیش‌نمایش ندارد", color = Muted, fontSize = 14.sp)
                        }
                    }
                }
                Text("نوع: ${fileKind(entry)}", color = Paper, fontSize = 14.sp)
                if (!entry.isDirectory) Text("اندازه: ${formatSize(entry.sizeBytes)}", color = Paper, fontSize = 14.sp)
                if (entry.modifiedMs > 0) Text("تاریخ: ${formatDate(entry.modifiedMs)}", color = Paper, fontSize = 14.sp)
                if (entry.path.isNotBlank()) Text("مسیر: ${entry.path}", color = Muted, fontSize = 13.sp)
                if (entry.uri.startsWith("content://")) Text("شناسه: ${entry.uri}", color = Muted, fontSize = 11.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
    )
}

private fun fileMeta(entry: BrowserEntry): String {
    if (entry.isDirectory) return "پوشه"
    val size = formatSize(entry.sizeBytes)
    return if (entry.modifiedMs > 0) "$size · ${formatDate(entry.modifiedMs)}" else size
}

private fun fileKind(entry: BrowserEntry): String = when {
    entry.isDirectory -> "پوشه"
    entry.mimeType.startsWith("image/") -> "تصویر"
    entry.mimeType.startsWith("video/") -> "ویدیو"
    entry.mimeType.startsWith("audio/") -> "صدا"
    entry.mimeType.isNotBlank() -> entry.mimeType
    else -> "فایل"
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "۰ بایت"
    val units = listOf("بایت", "کیلوبایت", "مگابایت", "گیگابایت", "ترابایت")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    val text = if (unit == 0) value.toLong().toString() else String.format(Locale.US, "%.1f", value)
    return "$text ${units[unit]}"
}

private fun formatDate(millis: Long): String =
    SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(millis))
