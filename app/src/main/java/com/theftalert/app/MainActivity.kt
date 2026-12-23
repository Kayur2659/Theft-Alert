package com.theftalert.app

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.theftalert.core.Level
import com.theftalert.core.LinkExtractor
import com.theftalert.core.Verdict

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var enableBtn: Button
    private lateinit var input: EditText
    private lateinit var result: TextView
    private lateinit var reportBtn: Button
    private lateinit var trustBtn: Button
    private lateinit var stats: TextView
    private var lastUrl: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        enableBtn = findViewById(R.id.enable)
        input = findViewById(R.id.input)
        result = findViewById(R.id.result)
        reportBtn = findViewById(R.id.report)
        trustBtn = findViewById(R.id.trust)
        stats = findViewById(R.id.stats)

        enableBtn.setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        findViewById<Button>(R.id.check).setOnClickListener { checkInput() }
        reportBtn.setOnClickListener {
            val url = lastUrl ?: return@setOnClickListener
            background({ ReportReceiver.report(this, url) }) { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                checkUrl(url)
            }
        }
        trustBtn.setOnClickListener {
            val url = lastUrl ?: return@setOnClickListener
            background({ ReportReceiver.trust(this, url) }) {
                Toast.makeText(this, "Marked as safe", Toast.LENGTH_SHORT).show()
                checkUrl(url)
            }
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Alerts.ensureChannel(this)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val on = isListenerEnabled()
        status.text = getString(if (on) R.string.status_on else R.string.status_off)
        status.setTextColor(if (on) Color.parseColor("#1B7F3B") else Color.parseColor("#B3261E"))
        enableBtn.visibility = if (on) View.GONE else View.VISIBLE
        background({ CommunityReports.sync(this) }) { refreshStats() }
    }

    /** Opened from an alert, or a link was shared into the app. */
    private fun handleIntent(i: Intent?) {
        val url = i?.getStringExtra(EXTRA_URL)
            ?: if (i?.action == Intent.ACTION_SEND) LinkExtractor.extract(i.getStringExtra(Intent.EXTRA_TEXT)).firstOrNull() else null
        if (url != null) {
            input.setText(url)
            checkUrl(url)
        }
    }

    private fun checkInput() {
        val url = LinkExtractor.extract(input.text).firstOrNull()
        if (url == null) {
            result.text = getString(R.string.no_link)
            return
        }
        checkUrl(url)
    }

    private fun checkUrl(url: String) {
        lastUrl = url
        result.text = getString(R.string.checking)
        background({ LinkChecker(this).check(url) }) { show(it) }
    }

    private fun show(v: Verdict) {
        val (label, color) = when (v.level) {
            Level.DANGEROUS -> "🚫 DANGEROUS — don't open this link" to "#B3261E"
            Level.SUSPICIOUS -> "⚠️ SUSPICIOUS — be careful" to "#B26A00"
            Level.SAFE -> "✅ No problems found" to "#1B7F3B"
        }
        result.setTextColor(Color.parseColor(color))
        result.text = buildString {
            append(label).append("\n\n").append(v.url)
            v.reasons.forEach { append("\n• ").append(it) }
            append("\n\nChecked by: ").append(v.source)
        }
        reportBtn.visibility = if (v.source == "your reports") View.GONE else View.VISIBLE
        trustBtn.visibility = if (v.level == Level.SAFE) View.GONE else View.VISIBLE
        refreshStats()
    }

    private fun refreshStats() {
        background({ BlocklistDb.get(this).let { it.count("me") to it.count("community") } }) { (mine, community) ->
            stats.text = getString(R.string.stats, mine, community) +
                if (CommunityReports.enabled) "" else "\n" + getString(R.string.community_off)
        }
    }

    private fun isListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, LinkGuardService::class.java).flattenToString()
        return flat.split(':').any { it == me }
    }

    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        Thread {
            val r = work()
            runOnUiThread { if (!isFinishing) done(r) }
        }.start()
    }

    companion object {
        const val EXTRA_URL = "url"
    }
}
