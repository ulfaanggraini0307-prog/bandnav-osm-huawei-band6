package com.bandnav.osm.nav

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.bandnav.osm.MainActivity
import com.bandnav.osm.R
import com.bandnav.osm.data.model.BandNotificationPayload

/**
 * Dual-channel notification sender tuned for Huawei Health -> Huawei Band 6:
 * - Channel 1 (FOREGROUND_SERVICE): silent ongoing notification so Android keeps GPS alive with screen off.
 * - Channel 2 (BAND_ALERT): high-importance, NON-ongoing notification reposted via cancel() + short delay
 *   so Huawei Health consistently wakes the Huawei Band 6 screen and vibrates on every turn checkpoint.
 */
class Band6NotificationSender(private val context: Context) {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastPostedKey: String? = null
    private var lastPostedAtMs: Long = 0L

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val fgChannel = NotificationChannel(
                CHANNEL_NAV_SERVICE,
                context.getString(R.string.channel_nav_service),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.channel_nav_service_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }

            val bandChannel = NotificationChannel(
                CHANNEL_BAND_ALERT,
                context.getString(R.string.channel_band_alert),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_band_alert_desc)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 180, 90, 180)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            manager.createNotificationChannel(fgChannel)
            manager.createNotificationChannel(bandChannel)
        }
    }

    fun buildForegroundNotification(title: String, body: String): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_NAV_SERVICE)
            .setSmallIcon(R.drawable.ic_nav_arrow)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    fun updateForegroundNotification(title: String, body: String) {
        manager.notify(FG_NOTIFICATION_ID, buildForegroundNotification(title, body))
    }

    fun pushToBand6(
        payload: BandNotificationPayload,
        cancelDelayMs: Int = 220,
        forceRepost: Boolean = false,
    ): Boolean {
        val now = System.currentTimeMillis()
        if (!forceRepost && payload.deduplicationKey == lastPostedKey && (now - lastPostedAtMs) < 3_500L) {
            return false
        }
        lastPostedKey = payload.deduplicationKey
        lastPostedAtMs = now

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_BAND_ALERT)
            .setSmallIcon(R.drawable.ic_nav_arrow)
            .setContentTitle(payload.title)
            .setContentText(payload.body.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(payload.body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE) // Huawei Health prioritizes MESSAGE reliably!
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .setOngoing(false)
            .setWhen(now)
            .setShowWhen(true)
            .setContentIntent(pi)
            .build()

        // Cancel previous alert and repost after short gap so Huawei Health treats it as a fresh push to Band 6.
        manager.cancel(BAND_ALERT_NOTIFICATION_ID)
        val safeDelay = cancelDelayMs.coerceIn(0, 600).toLong()
        if (safeDelay == 0L) {
            manager.notify(BAND_ALERT_NOTIFICATION_ID, notification)
        } else {
            mainHandler.postDelayed({
                try {
                    manager.notify(BAND_ALERT_NOTIFICATION_ID, notification)
                } catch (_: SecurityException) {
                    // POST_NOTIFICATIONS not granted yet
                }
            }, safeDelay)
        }
        return true
    }

    fun clearBandAlert() {
        manager.cancel(BAND_ALERT_NOTIFICATION_ID)
    }

    companion object {
        const val CHANNEL_NAV_SERVICE = "nav_foreground_channel"
        const val CHANNEL_BAND_ALERT = "band6_alert_channel"
        const val FG_NOTIFICATION_ID = 4101
        const val BAND_ALERT_NOTIFICATION_ID = 4102
    }
}
