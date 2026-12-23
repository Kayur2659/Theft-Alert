package com.theftalert.app

import android.content.Context
import com.theftalert.core.Heuristics
import com.theftalert.core.Level
import com.theftalert.core.Verdict

/**
 * Order of checks:
 *  1. Our own database (links you or the community reported)  -> instant, offline
 *  2. Google Safe Browsing                                   -> known phishing/malware
 *  3. Links you marked as safe                               -> skip the guesswork below
 *  4. On-device red flags (fake brand names, IP addresses, look-alike letters...)
 */
class LinkChecker(private val ctx: Context) {

    private val db = BlocklistDb.get(ctx)

    fun check(url: String): Verdict {
        when (db.phishOrigin(url)) {
            "me" -> return Verdict(url, Level.DANGEROUS, listOf("You reported this link or website as phishing"), "your reports")
            "community" -> return Verdict(url, Level.DANGEROUS, listOf("Several Theft Alert users reported this as phishing"), "community reports")
        }
        if (SafeBrowsingClient.isListed(url) == true) {
            return Verdict(url, Level.DANGEROUS, listOf("Google lists this as a phishing or malware site"), "Google Safe Browsing")
        }
        if (db.isTrusted(url)) return Verdict(url, Level.SAFE, emptyList(), "you marked it safe")
        return Heuristics.assess(url)
    }
}
