package com.theftalert.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Google Safe Browsing Lookup API v4. Only the link itself is sent, never the message.
 * Note: Safe Browsing v4 is for non-commercial use; for a paid/commercial app, switch the
 * endpoint to Google's Web Risk API (same idea, different URL and pricing).
 */
object SafeBrowsingClient {

    /** true = known bad, false = not listed, null = couldn't check (no key / offline). */
    fun isListed(url: String): Boolean? {
        val key = BuildConfig.SAFE_BROWSING_API_KEY
        if (key.isBlank()) return null
        return try {
            val body = JSONObject()
                .put("client", JSONObject().put("clientId", "theftalert").put("clientVersion", BuildConfig.VERSION_NAME))
                .put("threatInfo", JSONObject()
                    .put("threatTypes", JSONArray(listOf("MALWARE", "SOCIAL_ENGINEERING", "UNWANTED_SOFTWARE", "POTENTIALLY_HARMFUL_APPLICATION")))
                    .put("platformTypes", JSONArray(listOf("ANY_PLATFORM")))
                    .put("threatEntryTypes", JSONArray(listOf("URL")))
                    .put("threatEntries", JSONArray().put(JSONObject().put("url", url))))
            val conn = (URL("https://safebrowsing.googleapis.com/v4/threatMatches:find?key=$key").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true
                connectTimeout = 5000; readTimeout = 5000
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            if (conn.responseCode != 200) return null
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(resp).optJSONArray("matches")?.let { it.length() > 0 } ?: false
        } catch (_: Exception) {
            null
        }
    }
}
