package com.theftalert.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.theftalert.core.UrlNormalizer

/**
 * The phone's own phishing database.
 *  - kind = "url"  : one exact link (normalized, without query string)
 *  - kind = "host" : a whole website
 *  - origin = "me" (you reported it) or "community" (confirmed by other users)
 *  - verdict = "phish" or "trusted" (you said it's safe)
 * Lookups are a local index hit, so a reported link is caught instantly, even offline.
 */
class BlocklistDb private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx, "theftalert.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE entries(
                 key TEXT NOT NULL, kind TEXT NOT NULL, verdict TEXT NOT NULL,
                 origin TEXT NOT NULL, added_at INTEGER NOT NULL,
                 PRIMARY KEY(key, kind, verdict))"""
        )
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    /** You tapped "Report as phishing". Blocks the link, and the whole site unless it's a shared host. */
    fun reportPhish(url: String, origin: String = "me") {
        val host = UrlNormalizer.hostOf(url) ?: return
        writableDatabase.delete("entries", "verdict='trusted' AND key IN (?, ?)", arrayOf(UrlNormalizer.normalize(url), host))
        put(UrlNormalizer.normalize(url), "url", "phish", origin)
        if (host !in UrlNormalizer.SHARED_HOSTS) put(host, "host", "phish", origin)
    }

    fun addCommunityEntry(key: String, kind: String) = put(key.lowercase(), kind, "phish", "community")

    /** You tapped "It's safe": stop warning about this exact link. */
    fun trust(url: String) {
        val norm = UrlNormalizer.normalize(url)
        writableDatabase.delete("entries", "verdict='phish' AND origin='me' AND key=?", arrayOf(norm))
        put(norm, "url", "trusted", "me")
    }

    /** Returns "me" / "community" if this link or its site is on the phishing list, else null. */
    fun phishOrigin(url: String): String? {
        val host = UrlNormalizer.hostOf(url) ?: return null
        val keys = mutableListOf(UrlNormalizer.normalize(url), host)
        // also match parent domains: evil.example.top blocks login.evil.example.top
        var h = host
        while (h.count { it == '.' } > 1) { h = h.substringAfter('.'); keys += h }
        val placeholders = keys.joinToString(",") { "?" }
        readableDatabase.rawQuery(
            "SELECT origin FROM entries WHERE verdict='phish' AND key IN ($placeholders) " +
                "ORDER BY CASE origin WHEN 'me' THEN 0 ELSE 1 END LIMIT 1",
            keys.toTypedArray()
        ).use { c -> return if (c.moveToFirst()) c.getString(0) else null }
    }

    fun isTrusted(url: String): Boolean =
        readableDatabase.rawQuery(
            "SELECT 1 FROM entries WHERE verdict='trusted' AND key=? LIMIT 1",
            arrayOf(UrlNormalizer.normalize(url))
        ).use { it.moveToFirst() }

    fun count(origin: String): Int =
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM entries WHERE verdict='phish' AND kind='url' AND origin=?", arrayOf(origin)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun getMeta(k: String): String? =
        readableDatabase.rawQuery("SELECT v FROM meta WHERE k=?", arrayOf(k)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun setMeta(k: String, v: String) {
        writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun put(key: String, kind: String, verdict: String, origin: String) {
        writableDatabase.insertWithOnConflict("entries", null, ContentValues().apply {
            put("key", key); put("kind", kind); put("verdict", verdict)
            put("origin", origin); put("added_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        @Volatile private var instance: BlocklistDb? = null
        fun get(ctx: Context) = instance ?: synchronized(this) {
            instance ?: BlocklistDb(ctx.applicationContext).also { instance = it }
        }
    }
}
