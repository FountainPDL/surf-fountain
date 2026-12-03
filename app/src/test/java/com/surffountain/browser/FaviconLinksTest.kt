package com.surffountain.browser

import com.surffountain.browser.data.cache.FaviconLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaviconLinksTest {

    @Test
    fun hostIsLowerCaseWithoutPortWwwOrUserInfo() {
        assertEquals("example.com", FaviconLinks.hostOf("https://www.Example.com:8443/a?b#c"))
        assertEquals("example.com", FaviconLinks.hostOf("http://user:pw@example.com/x"))
        assertEquals("", FaviconLinks.hostOf("not a url"))
    }

    @Test
    fun refusesLocalAndPrivateHosts() {
        assertFalse(FaviconLinks.isPublicHost("localhost"))
        assertFalse(FaviconLinks.isPublicHost("printer.local"))
        assertFalse(FaviconLinks.isPublicHost("192.168.1.5"))
        assertFalse(FaviconLinks.isPublicHost("10.0.0.1"))
        assertFalse(FaviconLinks.isPublicHost("172.20.0.9"))
        assertFalse(FaviconLinks.isPublicHost("127.0.0.1"))
        assertFalse(FaviconLinks.isPublicHost("[::1]"))
        assertFalse(FaviconLinks.isPublicHost("singlelabel"))
        assertTrue(FaviconLinks.isPublicHost("example.com"))
        assertTrue(FaviconLinks.isPublicHost("172.15.0.1"))
        assertTrue(FaviconLinks.isPublicHost("8.8.8.8"))
    }

    @Test
    fun resolvesRelativeLinks() {
        val base = "https://example.com/a/b/page.html?x=1"
        assertEquals("https://cdn.test/i.png", FaviconLinks.resolve(base, "https://cdn.test/i.png"))
        assertEquals("https://cdn.test/i.png", FaviconLinks.resolve(base, "//cdn.test/i.png"))
        assertEquals("https://example.com/icon.png", FaviconLinks.resolve(base, "/icon.png"))
        assertEquals("https://example.com/a/b/icon.png", FaviconLinks.resolve(base, "icon.png"))
        assertEquals(null, FaviconLinks.resolve(base, "data:image/png;base64,AAAA"))
        assertEquals(null, FaviconLinks.resolve(base, "  "))
    }

    @Test
    fun findsIconsAndSkipsSvgAndMaskIcons() {
        val html = """
            <html><head>
            <link rel="stylesheet" href="/s.css">
            <link rel="icon" href="/favicon-32.png" sizes="32x32">
            <LINK REL='shortcut icon' HREF=/favicon.ico>
            <link rel="apple-touch-icon" sizes="180x180" href="/apple.png">
            <link rel="icon" type="image/svg+xml" href="/icon.svg">
            <link rel="mask-icon" href="/mask.svg">
            </head></html>
        """.trimIndent()
        val found = FaviconLinks.parse(html, "https://example.com/")
        assertEquals(
            listOf("https://example.com/favicon-32.png", "https://example.com/favicon.ico", "https://example.com/apple.png"),
            found.map { it.url }
        )
        assertEquals(180, found.last().size)
        assertEquals(FaviconLinks.Kind.APPLE_TOUCH, found.last().kind)
    }

    @Test
    fun ranksAppleTouchFirstThenClosestTo128() {
        val ranked = FaviconLinks.ranked(
            listOf(
                FaviconLinks.Candidate("a16", 16, FaviconLinks.Kind.ICON),
                FaviconLinks.Candidate("a96", 96, FaviconLinks.Kind.ICON),
                FaviconLinks.Candidate("a512", 512, FaviconLinks.Kind.ICON),
                FaviconLinks.Candidate("apple", 180, FaviconLinks.Kind.APPLE_TOUCH),
                FaviconLinks.Candidate("a96", 96, FaviconLinks.Kind.ICON)
            )
        )
        assertEquals(listOf("apple", "a96", "a16", "a512"), ranked.map { it.url })
    }

    @Test
    fun fallbackColourIsStablePerHost() {
        assertEquals(FaviconLinks.colorFor("example.com"), FaviconLinks.colorFor("example.com"))
        assertNotEquals(FaviconLinks.colorFor("example.com"), FaviconLinks.colorFor("wikipedia.org"))
        // Always fully opaque.
        assertEquals(0xFF, (FaviconLinks.colorFor("anything.dev") ushr 24) and 0xFF)
    }
}
