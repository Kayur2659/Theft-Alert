package com.theftalert.core

import java.net.URI

object UrlNormalizer {

    /** Hosts where many unrelated people share one domain: never block the whole host. */
    val SHARED_HOSTS = setOf(
        "docs.google.com", "drive.google.com", "sites.google.com", "forms.gle", "goo.gl",
        "dropbox.com", "www.dropbox.com", "onedrive.live.com", "1drv.ms",
        "bit.ly", "tinyurl.com", "t.co", "is.gd", "cutt.ly", "rb.gy", "ow.ly", "shorturl.at", "tiny.cc",
        "wa.me", "t.me", "linktr.ee", "github.com", "medium.com"
    )

    /** Lowercase scheme-less form without query or fragment, used for matching. */
    fun normalize(url: String): String {
        val host = hostOf(url) ?: return url.lowercase().trim()
        val path = try {
            (URI(withScheme(url)).rawPath ?: "").trimEnd('/')
        } catch (_: Exception) { "" }
        return host + path.lowercase()
    }

    fun hostOf(url: String): String? = try {
        URI(withScheme(url.trim())).host?.lowercase()?.removePrefix("www.")?.trimEnd('.')
    } catch (_: Exception) {
        // Fall back for URLs with characters URI rejects
        Regex("""(?i)^(?:https?://)?(?:[^@/]*@)?([^/:?#]+)""").find(url.trim())
            ?.groupValues?.get(1)?.lowercase()?.removePrefix("www.")
    }

    /** "login.paypal.co.uk" -> "paypal.co.uk", "a.b.example.com" -> "example.com" */
    fun registrableDomain(host: String): String {
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 2) return host
        val sld = labels[labels.size - 2]
        val tld = labels.last()
        val twoPart = tld.length == 2 && sld in setOf("co", "com", "net", "org", "gov", "ac", "edu", "gen", "firm", "ind")
        return labels.takeLast(if (twoPart) 3 else 2).joinToString(".")
    }

    private fun withScheme(url: String) =
        if (url.startsWith("http://", true) || url.startsWith("https://", true)) url else "http://$url"
}
