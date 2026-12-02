package com.surffountain.browser.home

/**
 * Everything the user can change about the New Tab page. Pure Kotlin (no
 * android.* or Compose classes, colours are plain ARGB ints) so the parsing
 * and defaults below are covered by JVM unit tests.
 */
enum class HomeBackgroundType { PRESET, SOLID, IMAGE }

enum class HomeCardStyle { GLASS, SOLID, OUTLINE }

enum class TileShape { CIRCLE, ROUNDED }

/** The blocks the page is built from. Order and visibility are both user-controlled. */
enum class HomeSection { TITLE, GREETING, SHIELDS, SEARCH, PINNED, MOST_VISITED, QUICK_LINKS, PDL_AI }

/** A site the user pinned to the New Tab page. */
data class HomeShortcut(val id: String, val title: String, val url: String)

data class HomeSettings(
    val backgroundType: HomeBackgroundType = HomeBackgroundType.PRESET,
    val presetIndex: Int = 0,
    val solidColor: Int = HomePalette.solids[0],
    /** Bumped every time a new wallpaper is imported, so the page knows to reload it. */
    val wallpaperVersion: Int = 0,
    /** How much black is laid over a wallpaper so text stays readable (0..0.7). */
    val dim: Float = 0.35f,
    val accentIndex: Int = 0,
    val cardStyle: HomeCardStyle = HomeCardStyle.GLASS,
    val sectionOrder: List<HomeSection> = HomeSection.entries.toList(),
    val enabledSections: Set<HomeSection> = HomeCodec.defaultEnabled,
    val columns: Int = 4,
    val tileShape: TileShape = TileShape.CIRCLE,
    val showLabels: Boolean = true,
    val shortcuts: List<HomeShortcut> = emptyList()
)

object HomePalette {
    /** Top and bottom colour of each background preset. Index 0 is the brand gradient, drawn from the theme. */
    class Gradient(val top: Int, val bottom: Int)

    val presets: List<Gradient> = listOf(
        Gradient(0xFF6D28D9.toInt(), 0xFFB91C1C.toInt()), // 0: brand (only used for the swatch)
        Gradient(0xFF0F172A.toInt(), 0xFF1E3A8A.toInt()), // midnight
        Gradient(0xFF0C4A6E.toInt(), 0xFF0891B2.toInt()), // ocean
        Gradient(0xFF052E16.toInt(), 0xFF15803D.toInt()), // forest
        Gradient(0xFF9A3412.toInt(), 0xFFDB2777.toInt()), // sunset
        Gradient(0xFF18181B.toInt(), 0xFF3F3F46.toInt()), // graphite
        Gradient(0xFF4C0519.toInt(), 0xFFBE185D.toInt())  // rose
    )

    val solids: List<Int> = listOf(
        0xFF111827.toInt(), 0xFF1E1B4B.toInt(), 0xFF14532D.toInt(), 0xFF7F1D1D.toInt(),
        0xFF0F766E.toInt(), 0xFFFAF9FC.toInt(), 0xFFFEF3C7.toInt(), 0xFF000000.toInt()
    )

    val accents: List<Int> = listOf(
        0xFF8B5CF6.toInt(), // brand purple
        0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFF3B82F6.toInt(),
        0xFF22C55E.toInt(), 0xFFEC4899.toInt(), 0xFF14B8A6.toInt()
    )

    /** True for a colour light enough that dark text is needed on top of it. */
    fun isLight(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b) / 255.0 > 0.6
    }
}

/** Turning settings into the strings DataStore stores, and back, tolerating anything stored by older versions. */
object HomeCodec {

    val defaultEnabled: Set<HomeSection> = setOf(
        HomeSection.TITLE, HomeSection.SHIELDS, HomeSection.SEARCH,
        HomeSection.PINNED, HomeSection.MOST_VISITED, HomeSection.PDL_AI
    )

    fun encodeOrder(order: List<HomeSection>): String = order.joinToString(",") { it.name }

    /** Unknown names are dropped, duplicates ignored, and sections missing from [csv] (added in a later version) are appended. */
    fun decodeOrder(csv: String?): List<HomeSection> {
        val parsed = csv.orEmpty().split(',')
            .mapNotNull { name -> HomeSection.entries.firstOrNull { it.name == name.trim() } }
            .distinct()
        return parsed + HomeSection.entries.filter { it !in parsed }
    }

    fun encodeEnabled(enabled: Set<HomeSection>): String = enabled.joinToString(",") { it.name }

    /** null means "never set", which gives the defaults; an empty string means the user turned everything off. */
    fun decodeEnabled(csv: String?): Set<HomeSection> {
        if (csv == null) return defaultEnabled
        return csv.split(',').mapNotNull { name -> HomeSection.entries.firstOrNull { it.name == name.trim() } }.toSet()
    }

    // One line per shortcut: id <TAB> title <TAB> url. Tabs and newlines are stripped on the way in.
    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    fun encodeShortcuts(shortcuts: List<HomeShortcut>): String =
        shortcuts.joinToString("\n") { "${clean(it.id)}\t${clean(it.title)}\t${clean(it.url)}" }

    fun decodeShortcuts(text: String?): List<HomeShortcut> {
        if (text.isNullOrBlank()) return emptyList()
        return text.split('\n').mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size == 3 && parts[0].isNotBlank() && parts[2].isNotBlank()) {
                HomeShortcut(parts[0], parts[1], parts[2])
            } else {
                null
            }
        }
    }

    /**
     * Turns what a person typed into a usable address, or null if it cannot
     * be one. "example.com" becomes "https://example.com".
     */
    fun normalizeUrl(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        if (text.startsWith("http://") || text.startsWith("https://")) {
            return if (text.substringAfter("://").isNotBlank()) text else null
        }
        if (text.contains("://")) return null
        val host = text.substringBefore('/').substringBefore('?')
        return if (host.contains('.') || host.startsWith("localhost")) "https://$text" else null
    }
}
