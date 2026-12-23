package com.theftalert.app

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Talks to the shared report server in /server.
 *  - submit(): sends ONLY the reported link plus a random install ID (no phone number, no message).
 *  - sync():   downloads links/sites that enough different users confirmed, into the local DB.
 * If COMMUNITY_API_URL is empty, reports simply stay on this phone.
 */
object CommunityReports {

    private val base get() = BuildConfig.COMMUNITY_API_URL.trimEnd('/')
    val enabled get() = base.isNotBlank()

    fun submit(ctx: Context, url: String, verdict: String = "phish"): Boolean {
        if (!enabled) return false
        return try {
            val body = JSONObject().put("url", url).put("verdict", verdict).put("device", installId(ctx))
            val conn = (URL("$base/report").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true
                connectTimeout = 5000; readTimeout = 5000
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            conn.responseCode in 200..299
        } catch (_: Exception) { false }
    }

    /** Returns number of new entries, or -1 on failure. */
    fun sync(ctx: Context): Int {
        if (!enabled) return 0
        val db = BlocklistDb.get(ctx)
        val since = db.getMeta("community_since") ?: "0"
        return try {
            val conn = (URL("$base/blocklist?since=$since").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 10000
            }
            if (conn.responseCode != 200) return -1
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val entries = json.getJSONArray("entries")
            for (i in 0 until entries.length()) {
                val e = entries.getJSONObject(i)
                db.addCommunityEntry(e.getString("key"), e.getString("kind"))
            }
            db.setMeta("community_since", json.get("now").toString())
            entries.length()
        } catch (_: Exception) { -1 }
    }

    private fun installId(ctx: Context): String {
        val db = BlocklistDb.get(ctx)
        return db.getMeta("install_id") ?: UUID.randomUUID().toString().also { db.setMeta("install_id", it) }
    }
}
