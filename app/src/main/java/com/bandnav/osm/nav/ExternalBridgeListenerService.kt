package com.bandnav.osm.nav

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.bandnav.osm.BandNavApp

/**
 * Optional bridge service:
 * 1) Forwards live turn notifications from Google Maps / Waze / OsmAnd formatted cleanly for Huawei Band 6.
 * 2) Forwards incoming VoIP/chat calls (WhatsApp, Telegram, Messenger, Zalo, Viber, Line, Signal) to Huawei Band 6.
 * Runs 100% locally on-device with zero telemetry or accounts.
 */
class ExternalBridgeListenerService : NotificationListenerService() {
    private lateinit var notifier: Band6NotificationSender

    override fun onCreate() {
        super.onCreate()
        notifier = Band6NotificationSender(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notif = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val app = application as? BandNavApp ?: return
        val settings = app.bandSettings.value
        if (!settings.bridgeExternalNav && !settings.bridgeIncomingCalls) return

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString().orEmpty()

        // 1. Optional External Turn-by-Turn Navigation Bridge (Google Maps / Waze / OsmAnd)
        if (settings.bridgeExternalNav && pkg in EXTERNAL_NAV_PACKAGES) {
            if (title.isBlank() && text.isBlank()) return
            val label = EXTERNAL_NAV_PACKAGES[pkg] ?: "Maps"
            val payload = Band6Formatter.formatExternalNavBridge(label, title, text, settings)
            notifier.pushToBand6(payload, settings.repostCancelDelayMs)
            NavigationController.recordTestPayload(payload)
            return
        }

        // 2. Optional Incoming VoIP Call Bridge (WhatsApp / Telegram / Messenger / Zalo / Viber / Line / Signal)
        if (settings.bridgeIncomingCalls && pkg in CALL_PACKAGES) {
            val isCallCategory = notif.category == Notification.CATEGORY_CALL
            val lower = "$title $text".lowercase()
            val looksLikeCall = isCallCategory ||
                lower.contains("panggilan masuk") ||
                lower.contains("incoming call") ||
                lower.contains("calling") ||
                lower.contains("menelepon") ||
                lower.contains("video call")
            if (looksLikeCall) {
                val appLabel = CALL_PACKAGES[pkg] ?: "Panggilan"
                val payload = Band6Formatter.formatIncomingCallBridge(appLabel, title)
                notifier.pushToBand6(payload, settings.repostCancelDelayMs, forceRepost = true)
                NavigationController.recordTestPayload(payload)
            }
        }
    }

    companion object {
        private val EXTERNAL_NAV_PACKAGES = mapOf(
            "com.google.android.apps.maps" to "GMaps",
            "com.waze" to "Waze",
            "net.osmand" to "OsmAnd",
            "net.osmand.plus" to "OsmAnd+",
            "com.petal.maps" to "Petal",
        )

        private val CALL_PACKAGES = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WA Biz",
            "org.telegram.messenger" to "Telegram",
            "com.facebook.orca" to "Messenger",
            "com.zing.zalo" to "Zalo",
            "com.viber.voip" to "Viber",
            "jp.naver.line.android" to "LINE",
            "org.thoughtcrime.securesms" to "Signal",
        )
    }
}
