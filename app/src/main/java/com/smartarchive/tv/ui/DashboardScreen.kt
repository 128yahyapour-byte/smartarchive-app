package com.smartarchive.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartarchive.tv.data.ArchiveCounts
import com.smartarchive.tv.data.ArrangeUiState
import com.smartarchive.tv.data.BackupState
import com.smartarchive.tv.data.CleanupTotals
import com.smartarchive.tv.data.DriveSpaceRow
import com.smartarchive.tv.data.PlaceProgress
import com.smartarchive.tv.data.SimilarityProgress
import com.smartarchive.tv.data.VideoSceneProgress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFFF2F2F7)
private val Panel = Color(0xFFFFFFFF)
private val Raised = Color(0xFFE5E5EA)
private val Mint = Color(0xFF007AFF)
private val Gold = Color(0xFFFF9500)
private val Paper = Color(0xFF1C1C1E)
private val Muted = Color(0xFF8E8E93)

data class DashboardCard(
    val title: String,
    val mainValue: String,
    val subValue: String,
    val targetSection: String
)

@Composable
fun DashboardView(
    counts: ArchiveCounts,
    videoSceneProgress: VideoSceneProgress,
    similarityProgress: SimilarityProgress,
    backup: BackupState,
    placeProgress: PlaceProgress,
    arrangeState: ArrangeUiState,
    drives: List<DriveSpaceRow>,
    lastBackupAt: Long,
    lastVerifyAt: Long,
    cleanupTotals: CleanupTotals?,
    onNavigate: (String) -> Unit
) {
    val cards = remember(
        counts, videoSceneProgress, similarityProgress, backup, placeProgress,
        arrangeState, drives, lastBackupAt, lastVerifyAt, cleanupTotals
    ) {
        buildList {
            drives.forEach { drive ->
                add(
                    DashboardCard(
                        title = "فضای آزاد · ${drive.label}",
                        mainValue = if (drive.freeBytes != null) formatSize(drive.freeBytes) else "نامشخص",
                        subValue = if (drive.freeBytes != null) "روی این درایو آزاد است" else "ارائه‌دهندهٔ درایو مقدار نمی‌دهد",
                        targetSection = "backup"
                    )
                )
            }
            add(
                DashboardCard(
                    title = "فهرست‌سازی رسانه‌ها",
                    mainValue = if (counts.pendingScan > 0) "${counts.pendingScan} منبع" else "کامل شد",
                    subValue = if (counts.pendingScan > 0) "در صف پس‌زمینه" else "همهٔ منابع فهرست شده‌اند",
                    targetSection = "gallery"
                )
            )
            add(
                DashboardCard(
                    title = "تحلیل چهره و برچسب",
                    mainValue = if (counts.pendingAnalysis > 0) "${counts.pendingAnalysis} فایل" else "کامل شد",
                    subValue = if (counts.pendingAnalysis > 0) "در صف پس‌زمینه" else "هیچ فایلی در صف نیست",
                    targetSection = "gallery"
                )
            )
            add(
                DashboardCard(
                    title = "صحنه‌های ویدیو",
                    mainValue = if (videoSceneProgress.totalVideos == 0) "ویدیویی نیست"
                    else "${videoSceneProgress.completedVideos} از ${videoSceneProgress.totalVideos}",
                    subValue = if (videoSceneProgress.paused) "پردازش متوقف است" else "پردازش پس‌زمینه فعال",
                    targetSection = "scenes"
                )
            )
            add(
                DashboardCard(
                    title = "تکراری و مشابه",
                    mainValue = if (similarityProgress.totalMedia == 0) "رسانه‌ای نیست"
                    else "${similarityProgress.indexedMedia} از ${similarityProgress.totalMedia}",
                    subValue = if (similarityProgress.totalScenes > similarityProgress.indexedScenes) {
                        "${similarityProgress.totalScenes - similarityProgress.indexedScenes} صحنه در صف"
                    } else {
                        "صحنه‌ها فهرست شده‌اند"
                    },
                    targetSection = "similar"
                )
            )
            val runningArrange = arrangeState.plans.firstOrNull { it.status == "confirmed" }
            add(
                DashboardCard(
                    title = "چینش فایل‌ها",
                    mainValue = when {
                        arrangeState.building -> "در حال ساخت پیش‌نمایش"
                        runningArrange != null ->
                            "${runningArrange.fileCount - runningArrange.movedCount - runningArrange.failedCount} مانده"
                        else -> "اجرایی نیست"
                    },
                    subValue = when {
                        arrangeState.building -> "پیش‌نمایش در حال آماده‌سازی"
                        runningArrange != null -> "جابه‌جایی در پس‌زمینه ادامه دارد"
                        else -> "پیش‌نمایشی در اجرا نیست"
                    },
                    targetSection = "arrange"
                )
            )
            add(
                DashboardCard(
                    title = "آخرین پشتیبان",
                    mainValue = if (backup.isActive) "در حال پشتیبان‌گیری" else if (lastBackupAt > 0) formatTime(lastBackupAt) else "هنوز نیست",
                    subValue = if (backup.isActive) "اجرای پس‌زمینه فعال است" else if (lastBackupAt > 0) "روی درایو خارجی" else "از بخش پشتیبان شروع کن",
                    targetSection = "backup"
                )
            )
            add(
                DashboardCard(
                    title = "آخرین بررسی سلامت",
                    mainValue = if (lastVerifyAt > 0) formatTime(lastVerifyAt) else "هرگز",
                    subValue = if (lastVerifyAt > 0) "بررسی SHA-256 نسخهٔ پشتیبان" else "از بخش پشتیبان بررسی کن",
                    targetSection = "backup"
                )
            )
            val totals = cleanupTotals
            add(
                DashboardCard(
                    title = "تاریخچهٔ پاک‌سازی",
                    mainValue = if (totals == null || totals.runs == 0) "اجرایی نیست"
                    else formatSize(totals.freedBytes),
                    subValue = if (totals != null && totals.runs > 0) {
                        "${totals.runs} اجرا · ${totals.deletedCount} فایل حذف" +
                            if (totals.failedCount > 0) " · ${totals.failedCount} ناموفق" else ""
                    } else {
                        "پاک‌سازی‌ای انجام نشده است"
                    },
                    targetSection = "history"
                )
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "داشبورد سلامت آرشیو",
            color = Paper,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "برای رفتن به بخش مربوط، کارت را انتخاب کن.",
            color = Muted,
            fontSize = 14.sp
        )
        val gridState = rememberLazyGridState()
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(cards, key = { it.title + it.targetSection }) { card ->
                var focused by remember { mutableStateOf(false) }
                androidx.compose.material3.Card(
                    onClick = { onNavigate(card.targetSection) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(118.dp)
                        .onFocusChanged { focused = it.isFocused },
                    shape = RoundedCornerShape(12.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = if (focused) Raised else Panel
                    ),
                    border = if (focused) BorderStroke(2.dp, Mint) else null
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            card.title,
                            color = Gold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            card.mainValue,
                            color = Paper,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            card.subValue,
                            color = Muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            item(key = "dashboard-shortcuts", span = { GridItemSpan(2) }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "میان‌برها",
                        color = Gold,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.Button(onClick = { onNavigate("gallery") }) {
                            Text("گالری و آرشیو", color = Ink)
                        }
                        androidx.compose.material3.Button(
                            onClick = { onNavigate("scenes") },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Raised, contentColor = Paper)
                        ) {
                            Text("صحنه‌های ویدیو")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.Button(onClick = { onNavigate("backup") }) {
                            Text("پشتیبان و بازیابی", color = Ink)
                        }
                        androidx.compose.material3.Button(
                            onClick = { onNavigate("similar") },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Raised, contentColor = Paper)
                        ) {
                            Text("تکراری و مشابه")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.Button(onClick = { onNavigate("arrange") }) {
                            Text("چینش", color = Ink)
                        }
                        androidx.compose.material3.Button(
                            onClick = { onNavigate("history") },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Raised, contentColor = Paper)
                        ) {
                            Text("تاریخچهٔ پاک‌سازی")
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(time: Long): String =
    SimpleDateFormat("yyyy/MM/dd · HH:mm", Locale.forLanguageTag("fa-IR")).format(Date(time))

private fun formatSize(size: Long): String = when {
    size >= 1_000_000_000L -> "%.1f گیگابایت".format(Locale.ROOT, size / 1_000_000_000.0)
    size >= 1_000_000L -> "%.1f مگابایت".format(Locale.ROOT, size / 1_000_000.0)
    size >= 1_000L -> "%.0f کیلوبایت".format(Locale.ROOT, size / 1_000.0)
    else -> "$size بایت"
}
