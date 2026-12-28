package com.smartarchive.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartarchive.tv.data.DuplicateCleanupState
import java.util.Locale

@Composable
internal fun DuplicateCleanupDialog(
    state: DuplicateCleanupState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (state.phase == "idle") return

    val canDismiss = !state.isBusy
    val plan = state.plan
    val result = state.result
    AlertDialog(
        onDismissRequest = { if (canDismiss) onDismiss() },
        title = {
            Text(
                when (state.phase) {
                    "backing_up" -> "پشتیبان‌گیری روی USB"
                    "confirm" -> "تأیید نهایی حذف"
                    "deleting" -> "حذف فایل‌های تأییدشده"
                    "complete" -> "گزارش آزادسازی فضا"
                    else -> "حذف امن انجام نشد"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state.phase) {
                    "backing_up" -> {
                        Text("پیش از حذف، همهٔ فایل‌های انتخاب‌شده کپی و بررسی می‌شوند. هیچ فایل اصلی هنوز حذف نشده است.")
                        CleanupProgress(state.done, state.total, state.currentFile)
                    }
                    "confirm" -> {
                        val backedUpBytes = plan?.files?.sumOf { it.sizeBytes } ?: 0L
                        Text("${plan?.files?.size ?: 0} فایل با اندازهٔ ${formatCleanupSize(backedUpBytes)} روی USB پشتیبان‌گیری و بررسی شد.")
                        Text("پوشهٔ پشتیبان: ${plan?.backupFolderName.orEmpty()}")
                        Text("با تأیید، فایل‌های اصلی از منبع خودشان برای همیشه حذف می‌شوند. نسخه‌های روی USB باقی می‌مانند.", color = MaterialTheme.colorScheme.error)
                    }
                    "deleting" -> {
                        Text("نسخهٔ پشتیبان پیش از شروع حذف بررسی می‌شود؛ هر فایل اصلی هم درست پیش از حذف با آن تطبیق داده می‌شود.")
                        CleanupProgress(state.done, state.total, state.currentFile)
                    }
                    "complete" -> {
                        Text("حذف‌شده: ${result?.deletedCount ?: 0} فایل · آزادشده: ${formatCleanupSize(result?.freedBytes ?: 0L)}")
                        if ((result?.failedCount ?: 0) > 0) {
                            Text("ناموفق: ${result?.failedCount} فایل. فایل‌های ناموفق حذف نشدند.", color = MaterialTheme.colorScheme.error)
                            result?.errors?.take(3)?.forEach { Text(it, fontSize = 13.sp) }
                        }
                        plan?.let { Text("نسخهٔ پشتیبان در پوشهٔ ${it.backupFolderName} روی USB باقی مانده است.") }
                    }
                    else -> Text(state.message.ifBlank { "پشتیبان‌گیری کامل نشد؛ هیچ فایلی حذف نشده است." }, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when (state.phase) {
                "confirm" -> Button(
                    onClick = onConfirm,
                    enabled = plan != null,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("تأیید و حذف فایل‌های اصلی") }
                "complete", "failed" -> TextButton(onClick = onDismiss) { Text("بستن") }
            }
        },
        dismissButton = {
            if (state.phase == "confirm") {
                TextButton(onClick = onDismiss) { Text("لغو؛ فایل‌های اصلی بمانند") }
            }
        }
    )
}

@Composable
private fun CleanupProgress(done: Int, total: Int, currentFile: String) {
    val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().height(6.dp)
    )
    Text("$done از $total · ${currentFile.ifBlank { "در حال آماده‌سازی…" }}", fontSize = 14.sp)
}

private fun formatCleanupSize(size: Long): String = when {
    size >= 1_000_000_000L -> "%.1f گیگابایت".format(Locale.ROOT, size / 1_000_000_000.0)
    size >= 1_000_000L -> "%.1f مگابایت".format(Locale.ROOT, size / 1_000_000.0)
    size >= 1_000L -> "%.0f کیلوبایت".format(Locale.ROOT, size / 1_000.0)
    else -> "$size بایت"
}
