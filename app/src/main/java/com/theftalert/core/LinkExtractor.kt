package com.theftalert.core

/**
 * Pulls links out of a piece of message text. Nothing else from the text is kept.
 * Pure Kotlin (no Android imports) so it can be unit-tested on any JVM.
 */
object LinkExtractor {

    private const val COMMON_TLDS =
        "com|net|org|info|biz|io|co|in|me|ly|app|dev|link|click|online|site|shop|store|xyz|top|" +
        "live|support|help|club|vip|work|buzz|icu|ru|cn|tk|ml|ga|cf|gq|uk|us|ca|au|pk|bd|ng|ke"

    // 1) explicit http(s):// or www. links   2) bare domains like "sbi-kyc.top/verify"
    // The look-behind stops "name@gmail.com" (an email address) from being read as a link.
    private val URL_REGEX = Regex(
        """(?i)(?:\bhttps?://[^\s<>"']+|\bwww\.[^\s<>"']+|(?<![@\w.-])(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+(?:$COMMON_TLDS)\b(?:/[^\s<>"']*)?)"""
    )

    private const val TRAILING_JUNK = ".,;:!?)]}>'\"*"

    fun extract(text: CharSequence?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return URL_REGEX.findAll(text)
            .map { it.value.trimEnd { c -> c in TRAILING_JUNK } }
            .filter { it.length >= 4 && it.contains('.') }
            .map { if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "http://$it" }
            .distinctBy { UrlNormalizer.normalize(it) }
            .toList()
    }
}
