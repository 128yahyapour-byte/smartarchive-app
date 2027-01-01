package com.smartarchive.tv.processing

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * حالت پردازش سنگین: منابع دستگاه به پردازش اختصاص داده می‌شود — تلاش برای بستن
 * پردازش‌های بیکار دیگر (کجا که سیستم اجازه بدهد) و بالا بردن اولویت اجرای رشته‌های
 * همین برنامه تا بیشترین سهم CPU و حافظه را بگیرند.
 */
object DeviceBooster {
    /**
     * کوشش برای بستن پردازش‌های بیکار بقیهٔ برنامه‌ها. روی اندرویدهای جدید سیستم اجازهٔ
     * بستن برنامه‌های دیگری را نمی‌دهد؛ کار اصلی را سرویس پیش‌زمینهٔ ProcessingKeeperService
     * انجام می‌دهد که با اولویت پیش‌زمینه، حافظه را برای ما آزاد می‌کند. این تابع بی‌ضرر
     * به‌عنوان لایهٔ اضافی نگه داشته می‌شود.
     */
    fun freeBackgroundApps(context: Context) {
        runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val ownPackage = context.packageName
            val packages = HashSet<String>()

            runCatching {
                manager.runningAppProcesses?.forEach { processInfo ->
                    processInfo.pkgList?.forEach { pkg ->
                        if (pkg != ownPackage) packages.add(pkg)
                    }
                }
            }

            // روی نسخه‌های جدید اندروید فهرست پردازش‌ها محدود است؛ برنامه‌های اجراشدنی
            // نصب‌شده هم بررسی می‌شوند تا پردازش‌های پس‌زمینهٔ آن‌ها بسته شود.
            runCatching {
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                context.packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
                    .forEach { info ->
                        val pkg = info.activityInfo?.packageName
                        if (!pkg.isNullOrBlank() && pkg != ownPackage) packages.add(pkg)
                    }
            }

            packages.forEach { pkg ->
                runCatching { manager.killBackgroundProcesses(pkg) }
            }
        }
    }

    /** بالاترین اولویت پردازشی که یک برنامه به رشتهٔ خودش می‌دهد؛ CPU را از بقیه می‌گیرد. */
    fun boostCurrentProcess() {
        val urgent = runCatching {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY)
        }.isSuccess
        if (!urgent) {
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_FOREGROUND) }
        }
        runCatching { System.gc() }
    }
}
