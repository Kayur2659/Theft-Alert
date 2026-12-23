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
    // Messages already checked, keyed by link + the message's own timestamp. WhatsApp re-posts
    // older messages every time a new one arrives in a chat; those keep their timestamp, so they're
    // skipped. A NEW message carrying the same link has a new timestamp, so it is warned about again.
    private val seenMessages = object : LinkedHashMap<String, Boolean>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 1000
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

        val appName = WATCHED_APPS.getValue(pkg)
        for ((text, time) in messagesOf(n)) {
            for (link in LinkExtractor.extract(text)) { // text goes out of scope right after this
                if (!isNewMessage("${UrlNormalizer.normalize(link)}|$time")) continue
                scope.launch {
                    val verdict = checker.check(link)
                    if (verdict.level != Level.SAFE) Alerts.showWarning(this@LinkGuardService, verdict, appName)
                }
            }
        }
    }

    private fun isNewMessage(key: String): Boolean = synchronized(seenMessages) {
        seenMessages.put(key, true) == null
    }

    /**
     * Each message the notification exposes, with its timestamp.
     * Chat apps (WhatsApp, Messages, Telegram) list every message separately with its own time.
     * Other apps (e.g. email) give one block of text, timed by the notification itself.
     */
    private fun messagesOf(n: Notification): List<Pair<CharSequence, Long>> {
        val extras = n.extras
        @Suppress("DEPRECATION")
        val chat = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.mapNotNull { p: Parcelable? ->
            val b = p as? Bundle ?: return@mapNotNull null
            val text = b.getCharSequence("text") ?: return@mapNotNull null
            text to b.getLong("time", n.`when`)
        }
        if (!chat.isNullOrEmpty()) return chat

        val parts = mutableListOf<CharSequence?>()
        parts += extras.getCharSequence(Notification.EXTRA_TEXT)
        parts += extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.let { parts.addAll(it) }
        val text = parts.filterNotNull().joinToString("\n")
        return if (text.isBlank()) emptyList() else listOf(text to n.`when`)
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
