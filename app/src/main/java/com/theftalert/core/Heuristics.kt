package com.theftalert.core

import java.net.URI

enum class Level { SAFE, SUSPICIOUS, DANGEROUS }

data class Verdict(val url: String, val level: Level, val reasons: List<String>, val source: String)

/**
 * On-device red flags. Works offline and catches brand-new phishing domains that no
 * database knows about yet. Score of 3 or more = suspicious.
 */
object Heuristics {

    const val THRESHOLD = 3

    private val SHORTENERS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "rb.gy", "ow.ly",
        "shorturl.at", "tiny.cc", "s.id", "v.gd", "rebrand.ly", "t.ly"
    )

    private val RISKY_TLDS = setOf(
        "top", "xyz", "tk", "ml", "ga", "cf", "gq", "icu", "buzz", "click", "link", "rest",
        "cfd", "sbs", "monster", "zip", "mov", "work", "support", "live", "vip", "loan", "cam"
    )

    /** Brand word -> domains that really belong to it. */
    private val BRANDS: Map<String, Set<String>> = mapOf(
        "paypal" to setOf("paypal.com", "paypal.me"),
        "amazon" to setOf("amazon.com", "amazon.in", "amazon.co.uk", "amazon.de", "amazon.ca", "amazon.com.au", "amzn.to", "amzn.in"),
        "apple" to setOf("apple.com", "icloud.com"),
        "icloud" to setOf("icloud.com", "apple.com"),
        "microsoft" to setOf("microsoft.com", "live.com", "office.com", "microsoftonline.com"),
        "office365" to setOf("office.com", "microsoft.com"),
        "netflix" to setOf("netflix.com"),
        "whatsapp" to setOf("whatsapp.com", "whatsapp.net", "wa.me"),
        "facebook" to setOf("facebook.com", "fb.com", "fb.me"),
        "instagram" to setOf("instagram.com"),
        "google" to setOf("google.com", "google.co.in", "goo.gl", "g.co", "youtube.com"),
        "gmail" to setOf("google.com", "gmail.com"),
        "flipkart" to setOf("flipkart.com"),
        "paytm" to setOf("paytm.com", "paytm.in"),
        "phonepe" to setOf("phonepe.com"),
        "hdfc" to setOf("hdfcbank.com", "hdfc.com"),
        "icici" to setOf("icicibank.com", "icici.bank.in"),
        "sbi" to setOf("sbi.co.in", "onlinesbi.sbi", "onlinesbi.com", "sbicard.com"),
        "axis" to setOf("axisbank.com"),
        "kotak" to setOf("kotak.com"),
        "dhl" to setOf("dhl.com"),
        "fedex" to setOf("fedex.com"),
        "indiapost" to setOf("indiapost.gov.in"),
        "usps" to setOf("usps.com"),
        "irs" to setOf("irs.gov"),
        "incometax" to setOf("incometax.gov.in"),
    )

    private val LURE_WORDS = listOf(
        "login", "signin", "verify", "verification", "secure", "update", "account", "kyc",
        "wallet", "bank", "refund", "reward", "prize", "gift", "bonus", "unlock", "suspend", "otp"
    )

    fun assess(url: String): Verdict {
        val reasons = mutableListOf<String>()
        var score = 0
        val host = UrlNormalizer.hostOf(url) ?: return Verdict(url, Level.SUSPICIOUS, listOf("The link is malformed"), "on-device")
        val domain = UrlNormalizer.registrableDomain(host)
        val tokens = host.split('.', '-')

        if (Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(host)) {
            score += 3; reasons += "Uses a raw IP address instead of a website name"
        }
        if (host.split('.').any { it.startsWith("xn--") }) {
            score += 3; reasons += "Uses look-alike letters (punycode) to imitate a real site"
        }
        val authority = try { URI(url).rawAuthority ?: "" } catch (_: Exception) { "" }
        if ('@' in authority) {
            score += 3; reasons += "Hides the real destination behind an '@' trick"
        }
        if (host in SHORTENERS) {
            score += 1; reasons += "Shortened link hides where it really goes"
        }
        if (host.substringAfterLast('.') in RISKY_TLDS) {
            score += 2; reasons += "Ends in .${host.substringAfterLast('.')}, a domain type often used for scams"
        }

        for ((brand, official) in BRANDS) {
            val mentions = if (brand.length >= 5) tokens.any { brand in it } else tokens.any { it == brand }
            if (mentions && official.none { host == it || host.endsWith(".$it") }) {
                score += 3; reasons += "Pretends to be ${brand.replaceFirstChar { it.uppercase() }} but isn't their real website"
                break
            }
        }

        val lures = LURE_WORDS.filter { w -> tokens.any { w in it } }
        if (lures.isNotEmpty()) {
            score += minOf(2, lures.size); reasons += "Website name uses bait words: ${lures.take(3).joinToString()}"
        }
        if (host.count { it == '.' } >= 4) {
            score += 1; reasons += "Unusually many sub-domains"
        }
        if (host.count { it == '-' } >= 3) {
            score += 1; reasons += "Unusually many dashes in the website name"
        }
        if (url.length > 150) {
            score += 1; reasons += "Very long, obscured link"
        }

        val level = if (score >= THRESHOLD) Level.SUSPICIOUS else Level.SAFE
        return Verdict(url, level, if (level == Level.SAFE) emptyList() else reasons, "on-device ($domain)")
    }
}
