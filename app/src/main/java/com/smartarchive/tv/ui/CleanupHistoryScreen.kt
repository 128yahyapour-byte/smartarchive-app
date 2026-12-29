package com.smartarchive.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartarchive.tv.data.CleanupFileStatusPage
import com.smartarchive.tv.data.CleanupFileStatusRow
import com.smartarchive.tv.data.CleanupRunRow
import com.smartarchive.tv.data.CleanupRunsPage
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Panel = Color(0xFFFFFFFF)
private val Raised = Color(0xFFE5E5EA)
private val Mint = Color(0xFF007AFF)
private val Gold = Color(0xFFFF9500)
private val Paper = Color(0xFF1C1C1E)
private val Muted = Color(0xFF8E8E93)

@Composable
fun CleanupHistoryView(
    loadRuns: suspend (Int) -> CleanupRunsPage,
    loadRunFiles: suspend (Long, Int) -> CleanupFileStatusPage,
    onOpened: () -> Unit
) {
    var runs by remember { mutableStateOf<List<CleanupRunRow>>(emptyList()) }
    var runsHasMore by remember { mutableStateOf(false) }
    var runsLoading by remember { mutableStateOf(false) }
    var selectedRun by remember { mutableStateOf<CleanupRunRow?>(null) }
    var files by remember { mutableStateOf<List<CleanupFileStatusRow>>(emptyList()) }
    var filesHasMore by remember { mutableStateOf(false) }
    var filesLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        onOpened()
        val page = loadRuns(0)
        runs = page.runs
        runsHasMore = page.hasMore
    }
    LaunchedEffect(selectedRun?.id) {
        val runId = selectedRun?.id
        if (runId == null) {
            files = emptyList()
            filesHasMore = false
        } else {
            filesLoading = true
            try {
                val page = loadRunFiles(runId, 0)
                files = page.rows
                filesHasMore = page.hasMore
            } finally {
                filesLoading = false
            }
        }
    }

    fun loadMoreRuns() {
        if (runsLoading || !runsHasMore) return
        runsLoading = true
        scope.launch {
            try {
                val page = loadRuns(runs.size)
                runs = runs + page.runs
                runsHasMore = page.hasMore
            } finally {
                runsLoading = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "تاریخچهٔ آزادسازی فضا",
            color = Paper,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (runs.isEmpty()) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "هنوز اجرای پاک‌سازی‌ای ثبت نشده است؛ پس از هر پاک‌سازی امن تکراری‌ها، نتیجهٔ آن اینجا می‌ماند.",
                    color = Muted,
                    fontSize = 19.sp
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                // فهرست اجراها: کارت‌های پهن، جدیدترها بالا
                val listState = rememberLazyListState()
                LaunchedEffect(listState, runs.size, runsHasMore) {
                    if (!runsHasMore) return@LaunchedEffect
                    snapshotFlow {
                        val layout = listState.layoutInfo
                        (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                    }.filter { (lastVisible, totalItems) ->
                        totalItems > 0 && lastVisible >= totalItems - 3
                    }.collect { loadMoreRuns() }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(0.55f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(runs, key = { it.id }) { run ->
                        Surface(
                            color = if (selectedRun?.id == run.id) Raised else Panel,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            border = if (selectedRun?.id == run.id) BorderStroke(2.dp, Mint) else null
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        formatRunTime(run.finishedMs.takeIf { it > 0 } ?: run.startedMs),
                                        color = Paper,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        when (run.status) {
                                            "running" -> "در حال اجرا…"
                                            "failed" -> "نیمه‌کاره"
                                            else -> "کامل"
                                        },
                                        color = when (run.status) {
                                            "running", "failed" -> Gold
                                            else -> Mint
                                        },
                                        fontSize = 14.sp
                                    )
                                }
                                Text(
                                    "${run.deletedCount} فایل حذف شد · ${formatBytes(run.freedBytes)} آزاد شد" +
                                        if (run.failedCount > 0) " · ${run.failedCount} ناموفق" else "",
                                    color = if (run.failedCount > 0) Gold else Mint,
                                    fontSize = 15.sp
                                )
                                Text(
                                    run.folderName,
                                    color = Muted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                OutlinedButton(onClick = { selectedRun = run }, modifier = Modifier.fillMaxWidth()) {
                                    Text("جزئیات و وضعیت فایل‌ها")
                                }
                            }
                        }
                    }
                }

                // پنل کناری: جزئیات اجرای انتخاب‌شده
                Column(
                    modifier = Modifier.weight(0.45f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val run = selectedRun
                    if (run == null) {
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("یک اجرا را از فهرست انتخاب کن", color = Muted, fontSize = 17.sp)
                        }
                    } else {
                        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "جزئیات اجرا",
                                    color = Paper,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text("${run.totalFiles} فایل در این اجرا", color = Paper, fontSize = 15.sp)
                                Text(
                                    "${run.deletedCount} حذف‌شده · ${run.failedCount} ناموفق · ${formatBytes(run.freedBytes)} آزادشده",
                                    color = if (run.failedCount > 0) Gold else Mint,
                                    fontSize = 15.sp
                                )
                                Text(
                                    "پوشهٔ پشتیبان: ${run.folderName}",
                                    color = Muted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            "وضعیت فایل‌ها:",
                            color = Gold,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (filesLoading && files.isEmpty()) {
                            Text("در حال بارگذاری…", color = Muted, fontSize = 14.sp)
                        } else if (files.isEmpty()) {
                            Text("فایلی برای این اجرا ثبت نشده است", color = Muted, fontSize = 14.sp)
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 16.dp)
                            ) {
                                items(files, key = { it.fileName + it.status }) { row ->
                                    Surface(color = Panel, shape = RoundedCornerShape(10.dp)) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    row.fileName,
                                                    color = Paper,
                                                    fontSize = 14.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    if (row.status == "failed") "ناموفق" else "حذف شد",
                                                    color = if (row.status == "failed") Gold else Mint,
                                                    fontSize = 13.sp
                                                )
                                            }
                                            Text(
                                                when {
                                                    row.error.isNotBlank() -> row.error
                                                    else -> formatBytes(row.sizeBytes)
                                                },
                                                color = if (row.status == "failed") Gold else Muted,
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (filesHasMore) {
                                    item(key = "more-cleanup-files") {
                                        OutlinedButton(
                                            onClick = {
                                                val runId = selectedRun?.id ?: return@OutlinedButton
                                                if (!filesLoading) {
                                                    filesLoading = true
                                                    scope.launch {
                                                        try {
                                                            val page = loadRunFiles(runId, files.size)
                                                            files = files + page.rows
                                                            filesHasMore = page.hasMore
                                                        } finally {
                                                            filesLoading = false
                                                        }
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth().height(56.dp)
                                        ) {
                                            Text(if (filesLoading) "در حال بارگذاری…" else "فایل‌های بیشتر")
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

private fun formatRunTime(time: Long): String =
    SimpleDateFormat("yyyy/MM/dd · HH:mm", Locale.forLanguageTag("fa-IR")).format(Date(time))

private fun formatBytes(size: Long): String = when {
    size >= 1_000_000_000L -> "%.1f گیگابایت".format(Locale.ROOT, size / 1_000_000_000.0)
    size >= 1_000_000L -> "%.1f مگابایت".format(Locale.ROOT, size / 1_000_000.0)
    size >= 1_000L -> "%.0f کیلوبایت".format(Locale.ROOT, size / 1_000.0)
    else -> "$size بایت"
}
