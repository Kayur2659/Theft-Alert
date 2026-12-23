package com.theftalert.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.theftalert.core.Level
import com.theftalert.core.UrlNormalizer
import com.theftalert.core.Verdict

object Alerts {

    private const val CHANNEL = "phishing_alerts"

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, ctx.getString(R.string.channel_name), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = ctx.getString(R.string.channel_desc)
                    enableVibration(true)
                }
            )
        }
    }

    fun notificationId(url: String) = UrlNormalizer.normalize(url).hashCode()

    /** Heads-up warning that pops over the chat, so it's seen before the link is tapped. */
    fun showWarning(ctx: Context, v: Verdict, appName: String) {
        ensureChannel(ctx)
        val site = UrlNormalizer.hostOf(v.url) ?: v.url
        val title = if (v.level == Level.DANGEROUS) "⚠️ Phishing link in $appName — don't open it"
                    else "⚠️ Suspicious link in $appName"
        val details = v.reasons.joinToString("\n• ", prefix = "$site\n• ") + "\n\nChecked by: ${v.source}"
        val id = notificationId(v.url)

        val open = PendingIntent.getActivity(
            ctx, id,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, v.url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(site)
            .setStyle(Notification.BigTextStyle().bigText(details))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open)
            .setAutoCancel(true)

        // Only offer "report" if it isn't already in our database.
        if (v.source != "your reports" && v.source != "community reports") {
            builder.addAction(action(ctx, ReportReceiver.ACTION_REPORT, v.url, id, "Report as phishing"))
        }
        builder.addAction(action(ctx, ReportReceiver.ACTION_TRUST, v.url, id, "It's safe"))

        try {
            ctx.getSystemService(NotificationManager::class.java).notify(id, builder.build())
        } catch (_: SecurityException) { /* notification permission not granted */ }
    }

    private fun action(ctx: Context, act: String, url: String, id: Int, label: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            ctx, (act + url).hashCode(),
            Intent(ctx, ReportReceiver::class.java).setAction(act)
                .putExtra(MainActivity.EXTRA_URL, url).putExtra(ReportReceiver.EXTRA_NOTIF_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Action.Builder(null, label, pi).build()
    }
}
