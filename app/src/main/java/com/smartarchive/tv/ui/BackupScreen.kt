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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartarchive.tv.data.BackupSelectionPage
import com.smartarchive.tv.data.BackupState
import com.smartarchive.tv.data.BackupVerificationProgress
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.RestoreItem
import com.smartarchive.tv.data.RestoreManifest
import com.smartarchive.tv.data.RestoreProgress
import com.smartarchive.tv.data.RestoreSessionSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF0D1920)
private val Panel = Color(0xFF14262F)
private val Raised = Color(0xFF1B333D)
private val Mint = Color(0xFF68D8C5)
private val Gold = Color(0xFFF1B66A)
private val Paper = Color(0xFFE7F0ED)
private val Muted = Color(0xFFA5B8B8)

@Composable
fun BackupView(
    backup: BackupState,
    restoreManifest: RestoreManifest?,
    restoreSessions: List<RestoreSessionSummary>?,
    restoreProgress: RestoreProgress?,
    restoreMessage: String,
    backupVerification: BackupVerificationProgress?,
    onPickDestination: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleSelection: (String) -> Unit,
    loadSelectionPage: suspend (Int) -> BackupSelectionPage,
    onPickRestoreSource: () -> Unit,
    onPickRestoreSession: (RestoreSessionSummary) -> Unit,
    onDismissRestoreSessions: () -> Unit,
    onPickRestoreDestination: ((Uri) -> Unit) -> Unit,
    onRestore: (String, Uri, List<RestoreItem>) -> Unit,
    onVerifyBackup: (String) -> Unit,
    onRefresh: () -> Unit
) {
    var entries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var showRestoreItems by remember { mutableStateOf(false) }
    var restoreChosen by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            onRefresh()
        }
    }
    LaunchedEffect(Unit) {
        val page = loadSelectionPage(0)
        entries = page.entries
        selectedUris = page.selectedUris
        hasMore = page.hasMore
    }
    LaunchedEffect(restoreManifest?.dirUri) {
        showRestoreItems = false
        restoreChosen = emptySet()
    }

    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            try {
                val page = loadSelectionPage(entries.size)
                entries = entries + page.entries
                selectedUris = selectedUris + page.selectedUris
                hasMore = page.hasMore
            } finally {
                loadingMore = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("نسخهٔ پشتیبان روی درایو خارجی", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "مقصد: ${destinationLabel(backup.destTreeUri)}",
                    color = Muted,
                    fontSize = 15.sp
                )
            }
            if (backup.isActive) {
                OutlinedButton(onClick = onCancel) { Text("لغو پشتیبان‌گیری") }
            }
        }

        BackupStatusCard(backup = backup)

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onPickDestination, enabled = !backup.isActive) {
                Text("انتخاب مقصد روی USB")
            }
            Button(
                onClick = onStart,
                enabled = !backup.isActive && backup.destTreeUri.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
            ) {
                Text(if (backup.phase == "failed") "شروع دوبارهٔ پشتیبان‌گیری" else "شروع پشتیبان‌گیری")
            }
            TextButton(
                onClick = {
                    onClearSelection()
                    selectedUris = emptySet()
                },
                enabled = selectedUris.isNotEmpty()
            ) {
                Text("پاک‌کردن انتخاب")
            }
            Text("${selectedUris.size} رسانه برای پشتیبان", color = Mint, fontSize = 16.sp)
        }

        Text("انتخاب رسانه برای پشتیبان‌گیری (برای انتخاب، روی هر کادر بروید):", color = Gold, fontSize = 16.sp)

        if (entries.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("رسانه‌ای در آرشیو نیست", color = Muted, fontSize = 20.sp)
            }
        } else {
            val gridState = rememberLazyGridState()
            LaunchedEffect(gridState, entries.size, hasMore) {
                if (!hasMore) return@LaunchedEffect
                androidx.compose.runtime.snapshotFlow {
                    val layout = gridState.layoutInfo
                    (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                }.collect { (lastVisible, totalItems) ->
                    if (totalItems > 0 && lastVisible >= totalItems - 5) loadMore()
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                state = gridState,
                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(entries, key = { it.uri }) { entry ->
                    BackupSelectionCard(
                        entry = entry,
                        selected = entry.uri in selectedUris,
                        onClick = {
                            selectedUris = if (entry.uri in selectedUris) {
                                selectedUris - entry.uri
                            } else {
                                selectedUris + entry.uri
                            }
                            onToggleSelection(entry.uri)
                        }
                    )
                }
                if (hasMore) {
                    item(key = "more-backup-selection") {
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

        RestoreSection(
            restoreManifest = restoreManifest,
            restoreSessions = restoreSessions,
            restoreProgress = restoreProgress,
            restoreMessage = restoreMessage,
            verification = backupVerification,
            onPickSource = onPickRestoreSource,
            onVerify = { restoreManifest?.let { onVerifyBackup(it.dirUri) } },
            showItems = showRestoreItems,
            setShowItems = { showRestoreItems = it }
        )
    }

    if (restoreSessions != null) {
        RestoreSessionPickerDialog(
            sessions = restoreSessions,
            onDismiss = onDismissRestoreSessions,
            onSelect = onPickRestoreSession
        )
    }

    if (showRestoreItems && restoreManifest != null) {
        RestoreItemsDialog(
            manifest = restoreManifest,
            chosen = restoreChosen,
            onDismiss = { showRestoreItems = false },
            onToggle = { path ->
                restoreChosen = if (path in restoreChosen) restoreChosen - path else restoreChosen + path
            },
            onChooseAll = { restoreChosen = restoreManifest.items.map { it.path }.toSet() },
            onConfirm = {
                showRestoreItems = false
                val items = restoreManifest.items.filter { it.path in restoreChosen }
                if (items.isNotEmpty()) {
                    onPickRestoreDestination { destinationUri ->
                        onRestore(restoreManifest.dirUri, destinationUri, items)
                    }
                }
            }
        )
    }
}

@Composable
private fun BackupStatusCard(backup: BackupState) {
    Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val phaseText = when (backup.phase) {
                "idle" -> "آماده"
                "preparing" -> "آماده‌سازی پوشهٔ پشتیبان"
                "catalog" -> "خروجی فهرست آرشیو و برچسب‌ها"
                "thumbnails" -> "خروجی تصویرهای بندانگشتی"
                "media" -> "رونویسی رسانه‌های انتخاب‌شده"
                "verify" -> "بررسی صحت نسخهٔ پشتیبان"
                "failed" -> "پشتیبان‌گیری متوقف شد"
                else -> backup.phase
            }
            Text(
                text = buildString {
                    append(phaseText)
                    if (backup.isActive) append(" · ${backup.doneItems} از ${backup.totalItems}")
                    if (backup.cancelled) append(" · لغو شد")
                },
                color = if (backup.phase == "failed") Gold else Paper,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium
            )
            if (backup.isActive || backup.doneItems > 0) {
                val fraction = if (backup.totalItems > 0) {
                    (backup.doneItems.toFloat() / backup.totalItems).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = Mint,
                    trackColor = Raised
                )
            }
            Text(
                text = "فهرست و برچسب‌ها: همیشه خروجی گرفته می‌شود · " +
                    "بندانگشتی‌ها: ${backup.thumbDone} از ${backup.thumbTotal}" +
                    if (backup.thumbFailed > 0) " (${backup.thumbFailed} ناموفق)" else "",
                color = Muted,
                fontSize = 14.sp
            )
            Text(
                text = "رسانه‌های انتخاب‌شده: ${backup.mediaDone} از ${backup.mediaTotal}" +
                    if (backup.mediaFailed > 0) " (${backup.mediaFailed} ناموفق)" else "",
                color = Muted,
                fontSize = 14.sp
            )
            if (backup.verifyTotal > 0) {
                Text(
                    text = "بررسی صحت: ${backup.verifiedFiles} فایل سالم" +
                        if (backup.failedFiles > 0) " · ${backup.failedFiles} فایل ناسازگار" else "",
                    color = if (backup.failedFiles > 0) Gold else Mint,
                    fontSize = 14.sp
                )
            }
            if (backup.currentLabel.isNotBlank() && backup.isActive) {
                Text("فایل کنونی: ${backup.currentLabel}", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (backup.error.isNotBlank()) {
                Text(backup.error, color = Gold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun BackupSelectionCard(
    entry: MediaEntry,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (selected || focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Color(0xFF29434D)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
    ) {
        Column {
            BackupThumbnail(entry = entry, modifier = Modifier.fillMaxWidth().height(104.dp))
            Text(
                entry.name,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                color = Paper,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (selected) "انتخاب‌شده" else "برای پشتیبان",
                modifier = Modifier.padding(horizontal = 8.dp),
                color = if (selected) Mint else Muted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun BackupThumbnail(entry: MediaEntry, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, entry.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(
                    Uri.parse(entry.uri),
                    Size(320, 320),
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
            Text(if (entry.isVideo) "ویدیو" else "عکس", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun RestoreSessionPickerDialog(
    sessions: List<RestoreSessionSummary>,
    onDismiss: () -> Unit,
    onSelect: (RestoreSessionSummary) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("انتخاب جلسهٔ بازیابی") },
        text = {
            if (sessions.isEmpty()) {
                Text("در این درایو جلسه‌ای با manifest معتبر پیدا نشد.")
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(sessions.size, key = { sessions[it].dirUri }) { index ->
                        val session = sessions[index]
                        OutlinedButton(
                            onClick = { onSelect(session) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.Start
                            ) {
                                Text(session.folderName, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${session.fileCount} فایل · ${formatSize(session.totalBytes)}" +
                                        if (session.createdMs > 0) " · ${formatSessionTime(session.createdMs)}" else "",
                                    color = Muted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}

@Composable
private fun RestoreSection(
    restoreManifest: RestoreManifest?,
    restoreSessions: List<RestoreSessionSummary>?,
    restoreProgress: RestoreProgress?,
    restoreMessage: String,
    verification: BackupVerificationProgress?,
    onPickSource: () -> Unit,
    onVerify: () -> Unit,
    showItems: Boolean,
    setShowItems: (Boolean) -> Unit
) {
    Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("بازیابی از نسخهٔ پشتیبان", color = Paper, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "ریشهٔ درایو USB (یا پوشهٔ جلسه) را انتخاب کن؛ جلسه‌های پشتیبان و پاک‌سازی که manifest معتبر دارند فهرست می‌شوند. فایل‌هایی که در مقصد هم‌نام دارند بدون بازنویسی رد می‌شوند و هش هر فایل پس از بازیابی بررسی می‌شود.",
                color = Muted,
                fontSize = 14.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onPickSource,
                    enabled = (restoreProgress == null || restoreProgress.done >= restoreProgress.total) &&
                        verification?.isRunning != true
                ) {
                    Text(if (restoreManifest == null) "انتخاب پوشهٔ پشتیبان" else "پوشهٔ دیگری…")
                }
                if (restoreManifest != null) {
                    Button(onClick = { setShowItems(true) }, enabled = restoreManifest.items.isNotEmpty()) {
                        Text("انتخاب فایل برای بازیابی")
                    }
                    OutlinedButton(
                        onClick = onVerify,
                        enabled = verification?.isRunning != true
                    ) {
                        Text(if (verification?.isRunning == true) "در حال بررسی…" else "بررسی دوبارهٔ سلامت")
                    }
                    Text("${restoreManifest.items.size} فایل برای بازیابی", color = Mint, fontSize = 15.sp)
                }
            }
            restoreProgress?.let { progress ->
                if (progress.total > 0 && progress.done < progress.total) {
                    val fraction = (progress.done.toFloat() / progress.total).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = Gold,
                        trackColor = Raised
                    )
                    Text(
                        "بازیابی: ${progress.done} از ${progress.total} · ${progress.currentLabel}",
                        color = Muted,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            verification?.let { result ->
                if (result.isRunning || result.total > 0) {
                    val fraction = if (result.total > 0) {
                        (result.checked.toFloat() / result.total).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(5.dp),
                        color = Gold,
                        trackColor = Raised
                    )
                }
                when {
                    result.error.isNotBlank() -> Text(result.error, color = Gold, fontSize = 14.sp)
                    result.total == 0 && !result.isRunning ->
                        Text("در manifest فایلی برای بررسی وجود ندارد", color = Muted, fontSize = 14.sp)
                    else -> Text(
                        "بررسی ${result.checked} از ${result.total} · ${result.healthy} سالم · ${result.corrupted} خراب",
                        color = if (result.corrupted > 0) Gold else Mint,
                        fontSize = 14.sp
                    )
                }
                if (result.isRunning && result.currentPath.isNotBlank()) {
                    Text(
                        "فایل کنونی: ${result.currentPath}",
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (result.issues.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 132.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(result.issues.size, key = { index -> "$index:${result.issues[index].path}" }) { index ->
                            val issue = result.issues[index]
                            Text(
                                "${issue.path}: ${issue.reason}",
                                color = Gold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
            if (restoreMessage.isNotBlank()) {
                Text(restoreMessage, color = Mint, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun RestoreItemsDialog(
    manifest: RestoreManifest,
    chosen: Set<String>,
    onDismiss: () -> Unit,
    onToggle: (String) -> Unit,
    onChooseAll: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("بازیابی کدام فایل‌ها؟") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${chosen.size} فایل انتخاب شده · در مقصد هم‌نامِ فایل‌های موجود بازیابی نمی‌شود", color = Muted, fontSize = 14.sp)
                TextButton(onClick = onChooseAll) { Text("انتخاب همه") }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(manifest.items.size, key = { manifest.items[it].path }) { index ->
                        val item = manifest.items[index]
                        OutlinedButton(
                            onClick = { onToggle(item.path) },
                            modifier = Modifier.fillMaxWidth(),
                            border = if (item.path in chosen) BorderStroke(2.dp, Mint) else null
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.Start
                            ) {
                                Text(item.fileName, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${item.path} · ${formatSize(item.sizeBytes)}",
                                    color = Muted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = chosen.isNotEmpty()) { Text("انتخاب مقصد و بازیابی") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("لغو") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}

private fun destinationLabel(treeUri: String): String =
    if (treeUri.isBlank()) "هنوز انتخاب نشده"
    else treeUri.substringAfterLast(':').ifBlank { "درایو انتخاب‌شده" }

private fun formatSize(size: Long): String = when {
    size >= 1_000_000_000L -> "%.1f گیگابایت".format(Locale.ROOT, size / 1_000_000_000.0)
    size >= 1_000_000L -> "%.1f مگابایت".format(Locale.ROOT, size / 1_000_000.0)
    size >= 1_000L -> "%.0f کیلوبایت".format(Locale.ROOT, size / 1_000.0)
    else -> "$size بایت"
}

private fun formatSessionTime(time: Long): String =
    SimpleDateFormat("yyyy/MM/dd · HH:mm", Locale.forLanguageTag("fa-IR")).format(Date(time))
