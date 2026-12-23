package com.theftalert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {

    @Test fun extractsOnlyLinks() {
        val links = LinkExtractor.extract(
            "Hi Kayur, your KYC is pending. Update now: https://sbi-kyc-update.top/login?id=9. " +
            "Or mail support@gmail.com. Also see www.example.com/page."
        )
        assertEquals(listOf("https://sbi-kyc-update.top/login?id=9", "http://www.example.com/page"), links)
    }

    @Test fun findsBareDomains() {
        assertEquals(listOf("http://paytm-reward.xyz/claim"), LinkExtractor.extract("claim at paytm-reward.xyz/claim now"))
    }

    @Test fun noLinksMeansNothing() {
        assertTrue(LinkExtractor.extract("See you at 5. Bring the cake!").isEmpty())
    }

    @Test fun flagsFakeBank() {
        assertEquals(Level.SUSPICIOUS, Heuristics.assess("https://sbi-kyc-update.top/login").level)
    }

    @Test fun flagsIpAndPunycode() {
        assertEquals(Level.SUSPICIOUS, Heuristics.assess("http://192.168.4.20/paypal").level)
        assertEquals(Level.SUSPICIOUS, Heuristics.assess("https://xn--pypal-4ve.com/signin").level)
    }

    @Test fun realSitesPass() {
        listOf(
            "https://www.onlinesbi.sbi/", "https://accounts.google.com/signin", "https://www.amazon.in/dp/B0C",
            "https://web.whatsapp.com", "https://en.wikipedia.org/wiki/Phishing"
        ).forEach { assertEquals(it, Level.SAFE, Heuristics.assess(it).level) }
    }

    @Test fun normalizes() {
        assertEquals("example.com/a/b", UrlNormalizer.normalize("HTTPS://www.Example.com/A/b/?x=1#y"))
        assertEquals("paypal.co.uk", UrlNormalizer.registrableDomain("login.paypal.co.uk"))
    }
}
