package com.theftalert.app

import android.app.Notification
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.theftalert.core.Level
import com.theftalert.core.LinkExtractor
import com.theftalert.core.UrlNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android hands every notification to this service. For each one from a watched app:
 *   - no link in it  -> dropped immediately, nothing stored or sent
 *   - has a link     -> only the link is kept and checked; the rest of the message is dropped
 * Works the same for messages from saved contacts and strangers.
 */
class LinkGuardService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var checker: LinkChecker
    private val recentlyChecked = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 300
    }

    override fun onCreate() {
        super.onCreate()
        checker = LinkChecker(this)
        Alerts.ensureChannel(this)
    }

    override fun onListenerConnected() {
        scope.launch { CommunityReports.sync(this@LinkGuardService) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg !in WATCHED_APPS) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val links = LinkExtractor.extract(visibleText(n.extras)) // text goes out of scope right here
        if (links.isEmpty()) return

        val appName = WATCHED_APPS.getValue(pkg)
        for (link in links) {
            if (!firstTimeRecently(UrlNormalizer.normalize(link))) continue
            scope.launch {
                val verdict = checker.check(link)
                if (verdict.level != Level.SAFE) Alerts.showWarning(this@LinkGuardService, verdict, appName)
            }
        }
    }

    private fun firstTimeRecently(key: String): Boolean = synchronized(recentlyChecked) {
        val now = System.currentTimeMillis()
        val last = recentlyChecked[key]
        if (last != null && now - last < 10 * 60_000) return false
        recentlyChecked[key] = now
        true
    }

    /** Joins the message text Android exposes (preview, expanded text, inbox lines, chat bubbles). */
    private fun visibleText(extras: Bundle): String {
        val parts = mutableListOf<CharSequence?>()
        parts += extras.getCharSequence(Notification.EXTRA_TEXT)
        parts += extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.let { parts.addAll(it) }
        @Suppress("DEPRECATION")
        extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.forEach { p: Parcelable? ->
            (p as? Bundle)?.getCharSequence("text")?.let { parts += it }
        }
        return parts.filterNotNull().joinToString("\n")
    }

    companion object {
        val WATCHED_APPS = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "com.google.android.apps.messaging" to "Messages",
            "com.samsung.android.messaging" to "Messages",
            "com.android.mms" to "Messages",
            "com.google.android.gm" to "Gmail",
            "com.microsoft.office.outlook" to "Outlook",
            "com.samsung.android.email.provider" to "Email",
            "com.yahoo.mobile.client.android.mail" to "Yahoo Mail",
            "org.telegram.messenger" to "Telegram",
        )
    }
}
