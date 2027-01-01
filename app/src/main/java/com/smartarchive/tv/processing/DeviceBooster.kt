package com.smartarchive.tv.processing

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * حالت پردازش سنگین: برنامه‌های پس‌زمینهٔ دیگر بسته می‌شوند و اولویت اجرا به همین برنامه
 * داده می‌شود تا اسکن و تحلیل چهره با بیشترین سرعت ممکن انجام شود.
 */
object DeviceBooster {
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

    /** آزادسازی حافظهٔ برنامه‌های بسته‌شده و بالا بردن اولویت رشتهٔ جاری برای پردازش. */
    fun boostCurrentProcess() {
        runCatching {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_FOREGROUND)
        }
        runCatching { System.gc() }
    }
}
