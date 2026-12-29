package com.smartarchive.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartarchive.tv.data.ArchiveCollection

private val Ink = Color(0xFFF2F2F7)
private val Panel = Color(0xFFFFFFFF)
private val Raised = Color(0xFFE5E5EA)
private val Mint = Color(0xFF007AFF)
private val Gold = Color(0xFFFF9500)
private val Paper = Color(0xFF1C1C1E)
private val Muted = Color(0xFF8E8E93)

@Composable
fun SettingsView(
    enabled: Boolean,
    collectionId: Long?,
    collections: List<ArchiveCollection>,
    onSetEnabled: (Boolean) -> Unit,
    onSetCollection: (Long?) -> Unit,
    autoBackupEnabled: Boolean = false,
    autoBackupIntervalDays: Int = 7,
    backupDestinationSet: Boolean = false,
    onSetAutoBackup: (Boolean) -> Unit = {},
    onSetAutoBackupInterval: (Int) -> Unit = {},
    updatePhase: String = "idle",
    updateProgress: Int = 0,
    updateVersionName: String = "",
    updateMessage: String = "",
    onCheckUpdate: () -> Unit = {},
    onDownloadInstallUpdate: () -> Unit = {}
) {
    var showCollectionPicker by remember { mutableStateOf(false) }
    val selectedCollection = collections.firstOrNull { it.id == collectionId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("تنظیمات", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)

        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("نمایش‌آور بی‌استفاده", color = Paper, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "وقتی دستگاه بی‌استفاده است، آرشیو یا مجموعهٔ انتخابی را کم‌نور و بی‌صدا نشان می‌دهد.",
                            color = Muted,
                            fontSize = 14.sp
                        )
                    }
                    Button(
                        onClick = { onSetEnabled(!enabled) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (enabled) Mint else Raised,
                            contentColor = Ink
                        )
                    ) {
                        Text(if (enabled) "روشن" else "خاموش")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { showCollectionPicker = true }, enabled = enabled) {
                        Text(
                            when {
                                collectionId == null -> "منبع: کل آرشیو"
                                else -> "منبع: ${selectedCollection?.name ?: "مجموعهٔ انتخابی"}"
                            }
                        )
                    }
                    if (collectionId != null) {
                        TextButton(onClick = { onSetCollection(null) }, enabled = enabled) {
                            Text("همهٔ آرشیو")
                        }
                    }
                }

                Text(
                    "برای فعال‌شدن، این نمایش‌آور را در تنظیمات نمایشگر تلویزیون (محافظ صفحه) انتخاب کن. فایل‌های علامت‌خورده به‌عنوان حساس نشان داده نمی‌شوند.",
                    color = Muted,
                    fontSize = 13.sp
                )
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("پشتیبان‌گیری دوره‌ای خودکار", color = Paper, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "در هر دور، فقط رسانه‌های تازه یا تغییرکرده (بر پایهٔ تاریخ و اندازه) روی مقصد پشتیبان ثبت‌شده پشتیبان می‌گیرد؛ فایل‌های حساس کنار گذاشته می‌شوند و نتیجه در تاریخچهٔ پشتیبان ثبت می‌شود.",
                            color = Muted,
                            fontSize = 14.sp
                        )
                    }
                    Button(
                        onClick = { onSetAutoBackup(!autoBackupEnabled) },
                        enabled = backupDestinationSet || !autoBackupEnabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (autoBackupEnabled) Mint else Raised,
                            contentColor = Ink
                        )
                    ) {
                        Text(if (autoBackupEnabled) "روشن" else "خاموش")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("فاصله:", color = Paper, fontSize = 15.sp)
                    OutlinedButton(
                        onClick = { onSetAutoBackupInterval(1) },
                        enabled = autoBackupEnabled && autoBackupIntervalDays != 1
                    ) {
                        Text(if (autoBackupIntervalDays == 1) "۲۴ ساعت ✓" else "۲۴ ساعت")
                    }
                    OutlinedButton(
                        onClick = { onSetAutoBackupInterval(7) },
                        enabled = autoBackupEnabled && autoBackupIntervalDays != 7
                    ) {
                        Text(if (autoBackupIntervalDays == 7) "۷ روز ✓" else "۷ روز")
                    }
                }
                if (!backupDestinationSet) {
                    Text(
                        "اول از بخش پشتیبان، مقصد پشتیبان را روی درایو انتخاب کن.",
                        color = Gold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("به‌روزرسانی نرم‌افزار", color = Paper, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "بررسی نسخهٔ جدید از سرور و نصب مستقیم روی دستگاه — بدون انتقال دستی فایل نصبی.",
                            color = Muted,
                            fontSize = 14.sp
                        )
                    }
                    Button(
                        onClick = {
                            when (updatePhase) {
                                "available", "downloaded" -> onDownloadInstallUpdate()
                                else -> onCheckUpdate()
                            }
                        },
                        enabled = updatePhase !in listOf("checking", "downloading"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (updatePhase == "available" || updatePhase == "downloaded") Mint else Raised,
                            contentColor = Ink
                        )
                    ) {
                        Text(
                            when (updatePhase) {
                                "checking" -> "در حال بررسی…"
                                "downloading" -> "در حال دانلود… $updateProgress٪"
                                "up_to_date" -> "به‌روز است"
                                "available" -> "دانلود نسخهٔ $updateVersionName"
                                "downloaded" -> "نصب نسخهٔ $updateVersionName"
                                else -> "بررسی نسخهٔ جدید"
                            }
                        )
                    }
                }
                if (updatePhase == "downloading") {
                    LinearProgressIndicator(
                        progress = { (updateProgress.toFloat() / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = Mint,
                        trackColor = Raised
                    )
                }
                if (updateMessage.isNotBlank()) {
                    Text(
                        updateMessage,
                        color = if (updatePhase == "error") Gold else Muted,
                        fontSize = 13.sp
                    )
                }
                if (updatePhase == "downloaded") {
                    Text(
                        "نسخهٔ جدید دانلود شد؛ دکمهٔ بالا دوباره نصب را اجرا می‌کند. سیستم‌عامل اجازهٔ نصب از این برنامه را می‌پرسد.",
                        color = Muted,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    if (showCollectionPicker) {        AlertDialog(
            onDismissRequest = { showCollectionPicker = false },
            title = { Text("منبع نمایش‌آور") },
            text = {
                if (collections.isEmpty()) {
                    Text("هنوز مجموعه‌ای ساخته نشده است.")
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            OutlinedButton(
                                onClick = {
                                    onSetCollection(null)
                                    showCollectionPicker = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                border = if (collectionId == null) BorderStroke(2.dp, Mint) else null
                            ) { Text("کل آرشیو") }
                        }
                        items(collections, key = { it.id }) { collection ->
                            OutlinedButton(
                                onClick = {
                                    onSetCollection(collection.id)
                                    showCollectionPicker = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                border = if (collection.id == collectionId) BorderStroke(2.dp, Mint) else null
                            ) {
                                Text(
                                    collection.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCollectionPicker = false }) { Text("بستن") } },
            containerColor = Panel,
            titleContentColor = Paper,
            textContentColor = Paper
        )
    }
}
