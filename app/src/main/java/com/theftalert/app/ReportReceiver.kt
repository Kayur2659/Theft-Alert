package com.theftalert.app

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** Handles the "Report as phishing" / "It's safe" buttons on an alert. */
class ReportReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        val url = intent.getStringExtra(MainActivity.EXTRA_URL) ?: return
        val id = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        ctx.getSystemService(NotificationManager::class.java).cancel(id)

        val pending = goAsync()
        Thread {
            try {
                val msg = when (intent.action) {
                    ACTION_REPORT -> report(ctx, url)
                    ACTION_TRUST -> { trust(ctx, url); "OK — we won't warn you about this link again" }
                    else -> null
                }
                if (msg != null) Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_REPORT = "com.theftalert.app.REPORT"
        const val ACTION_TRUST = "com.theftalert.app.TRUST"
        const val EXTRA_NOTIF_ID = "notif_id"

        /** Saves to the phone's database first (instant protection), then shares with the community. */
        fun report(ctx: Context, url: String): String {
            BlocklistDb.get(ctx).reportPhish(url)
            val shared = CommunityReports.submit(ctx, url, "phish")
            return if (shared) "Reported. Blocked on your phone and shared to warn other users"
                   else "Reported. This link is now blocked on your phone"
        }

        fun trust(ctx: Context, url: String) {
            BlocklistDb.get(ctx).trust(url)
            CommunityReports.submit(ctx, url, "safe")
        }
    }
}
