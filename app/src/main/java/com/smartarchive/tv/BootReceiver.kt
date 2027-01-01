package com.smartarchive.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.processing.ArchiveScheduler
import com.smartarchive.tv.processing.ArrangeScheduler
import com.smartarchive.tv.processing.CameraScheduler
import com.smartarchive.tv.processing.MemoriesScheduler
import com.smartarchive.tv.processing.PlacesScheduler
import com.smartarchive.tv.processing.ProcessingKeeperService

/**
 * ادامهٔ خودکار پردازش پس از روشن‌شدن دستگاه (مثلاً بعد از قطع و وصل شدن برق).
 *
 * دستگاه در این حالت خودش روشن می‌شود؛ این گیرنده فقط مطمئن می‌شود اگر حالت پردازش
 * سنگین روشن بوده و کار باقی مانده است، همهٔ صف‌ها و اولویت پردازش «بدون هیچ دخالت
 * کاربر» از سر گرفته شوند. اگر کاربر پردازش را از قبل متوقف کرده باشد، کاری انجام
 * نمی‌شود و دستگاه برای استفادهٔ عادی آزاد می‌ماند.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != ACTION_QUICK_BOOT) return

        val database = ArchiveDatabase(context)
        val enabled = runCatching { database.heavyProcessingEnabled() }.getOrDefault(false)
        val hasWork = runCatching { database.hasSources() || database.counts().media > 0 }.getOrDefault(false)
        if (!enabled || !hasWork) {
            database.close()
            return
        }
        runCatching {
            val canReadMedia = if (Build.VERSION.SDK_INT >= 33) {
                context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }
            if (canReadMedia && database.hasMediaStoreSource()) {
                // اسکن افزایشی از آخرین نقطهٔ ثبت‌شده ادامه می‌یابد، نه از صفر.
                database.resumeMediaStoreScan()
            }
            // اولویت پیش‌زمینه (CPU/حافظه) تا پایان پردازش برقرار بماند.
            ProcessingKeeperService.start(context)
            ArchiveScheduler.schedule(context)
            if (database.pendingPlacesWork()) PlacesScheduler.schedule(context)
            if (database.camerasPendingCount() > 0) CameraScheduler.schedule(context)
            if (database.memoriesPendingCount() > 0) MemoriesScheduler.schedule(context)
            if (database.arrangeConfirmedPlan() != null) ArrangeScheduler.schedule(context)
        }
        database.close()
    }

    private companion object {
        /** برخی دستگاه‌های اندروید TV پس از برق‌قطعی به‌جای BOOT_COMPLETED این را می‌فرستند. */
        const val ACTION_QUICK_BOOT = "android.intent.action.QUICKBOOT_POWERON"
    }
}
