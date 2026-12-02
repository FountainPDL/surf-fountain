package com.surffountain.browser

import com.surffountain.browser.home.HomeCodec
import com.surffountain.browser.home.HomePalette
import com.surffountain.browser.home.HomeSection
import com.surffountain.browser.home.HomeShortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSettingsTest {

    @Test
    fun orderSurvivesARoundTrip() {
        val order = listOf(HomeSection.SEARCH, HomeSection.TITLE, HomeSection.PDL_AI) +
            HomeSection.entries.filter { it !in setOf(HomeSection.SEARCH, HomeSection.TITLE, HomeSection.PDL_AI) }
        assertEquals(order, HomeCodec.decodeOrder(HomeCodec.encodeOrder(order)))
    }

    @Test
    fun orderToleratesUnknownMissingAndDuplicateNames() {
        val decoded = HomeCodec.decodeOrder("PDL_AI,NOPE,SEARCH,SEARCH")
        assertEquals(HomeSection.PDL_AI, decoded[0])
        assertEquals(HomeSection.SEARCH, decoded[1])
        // Everything not mentioned is appended once, in default order.
        assertEquals(HomeSection.entries.size, decoded.size)
        assertEquals(decoded.size, decoded.toSet().size)
        assertEquals(HomeSection.entries.toList(), HomeCodec.decodeOrder(null))
    }

    @Test
    fun enabledSectionsDistinguishUnsetFromAllOff() {
        assertEquals(HomeCodec.defaultEnabled, HomeCodec.decodeEnabled(null))
        assertEquals(emptySet<HomeSection>(), HomeCodec.decodeEnabled(""))
        assertEquals(
            setOf(HomeSection.SEARCH),
            HomeCodec.decodeEnabled(HomeCodec.encodeEnabled(setOf(HomeSection.SEARCH)))
        )
    }

    @Test
    fun shortcutsRoundTripAndDropDamagedLines() {
        val list = listOf(
            HomeShortcut("1", "News", "https://news.example.com/a?b=1"),
            HomeShortcut("2", "Tab\tand\nnewline", "https://example.org")
        )
        val decoded = HomeCodec.decodeShortcuts(HomeCodec.encodeShortcuts(list))
        assertEquals(2, decoded.size)
        assertEquals("News", decoded[0].title)
        assertEquals("Tab and newline", decoded[1].title)
        assertEquals(listOf(HomeShortcut("1", "x", "https://x.com")), HomeCodec.decodeShortcuts("1\tx\thttps://x.com\nbroken line\n\t\t"))
        assertEquals(emptyList<HomeShortcut>(), HomeCodec.decodeShortcuts(null))
    }

    @Test
    fun normalizesTypedAddresses() {
        assertEquals("https://example.com", HomeCodec.normalizeUrl("example.com"))
        assertEquals("https://example.com/path?q=1", HomeCodec.normalizeUrl("  example.com/path?q=1 "))
        assertEquals("http://example.com", HomeCodec.normalizeUrl("http://example.com"))
        assertEquals("https://localhost:3000", HomeCodec.normalizeUrl("localhost:3000"))
        assertNull(HomeCodec.normalizeUrl(""))
        assertNull(HomeCodec.normalizeUrl("hello world"))
        assertNull(HomeCodec.normalizeUrl("justaword"))
        assertNull(HomeCodec.normalizeUrl("ftp://example.com"))
        assertNull(HomeCodec.normalizeUrl("https://"))
    }

    @Test
    fun picksDarkTextOnlyOnLightColours() {
        assertTrue(HomePalette.isLight(0xFFFAF9FC.toInt()))
        assertTrue(HomePalette.isLight(0xFFFEF3C7.toInt()))
        assertFalse(HomePalette.isLight(0xFF111827.toInt()))
        assertFalse(HomePalette.isLight(0xFF000000.toInt()))
    }
}
