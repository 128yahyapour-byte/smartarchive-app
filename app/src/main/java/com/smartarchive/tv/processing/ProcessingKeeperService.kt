package com.smartarchive.tv.processing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.smartarchive.tv.R
import com.smartarchive.tv.data.ArchiveDatabase
import androidx.core.content.ContextCompat

/**
 * خدمت پیش‌زمینهٔ حالت پردازش سنگین.
 *
 * توقف برنامه‌های دیگر توسط یک برنامهٔ عادی روی اندرویدهای جدید ممکن نیست؛ در عوض این
 * خدمت پردازش همین برنامه را در «اولویت پیش‌زمینه» نزد سیستم‌عامل ثبت می‌کند تا:
 * ۱) زمان‌بند پردازنده بیشترین سهم CPU را به رشته‌های تحلیل بدهد؛
 * ۲) مدیریت حافظه، برنامه‌های بیکار و کش‌شدهٔ دیگر را «اول» از رم بیرون ببرد و رم آزاد
 *    در اختیار تحلیل چهره و اسکن قرار گیرد؛
 * ۳) کارگرهای پس‌زمینه هنگام بسته‌شدن رابط، کم‌رنگ یا متوقف نشوند.
 */
class ProcessingKeeperService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // اگر پس از بسته‌شدن ناخواستهٔ برنامه، سیستم این خدمت را دوباره راه انداخت و
        // حالت پردازش از قبل خاموش است، بی‌معنا ادامه ندهد.
        val database = ArchiveDatabase(applicationContext)
        val enabled = runCatching { database.heavyProcessingEnabled() }.getOrDefault(false)
        database.close()
        if (!enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        return START_STICKY
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "پردازش آرشیو", NotificationManager.IMPORTANCE_LOW)
                    .apply { setShowBadge(false) }
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_archive)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("در حال پردازش؛ تمام توان دستگاه در اختیار آرشیو است")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "heavy_processing"
        private const val NOTIFICATION_ID = 41

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ProcessingKeeperService::class.java))
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ProcessingKeeperService::class.java)) }
        }
    }
}
