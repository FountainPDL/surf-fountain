package com.surffountain.browser.data.cache

import kotlin.math.abs

/**
 * The pure part of site-icon fetching: finding icon links in a page's HTML,
 * ranking them, and a few helpers. No android.* classes, so it is unit-tested.
 */
object FaviconLinks {

    enum class Kind { APPLE_TOUCH, ICON }

    data class Candidate(val url: String, val size: Int, val kind: Kind)

    private val linkTag = Regex("<link\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val attribute = Regex("([a-zA-Z][\\w-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))")

    /** The host of an http(s) URL, lower-case, without port or "www." — also the cache key. */
    fun hostOf(url: String): String {
        val afterScheme = url.substringAfter("://", "")
        if (afterScheme.isEmpty()) return ""
        return afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.")
    }

    /** False for hosts that must never be contacted for an icon: this device, local networks, raw private IPs. */
    fun isPublicHost(host: String): Boolean {
        if (host.isBlank() || host.any { it.isWhitespace() }) return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".localhost") || host.endsWith(".internal")) return false
        if (host.startsWith("[") || host.contains(':')) return false
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() != null }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return !(a == 10 || a == 127 || a == 0 || (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) || (a == 192 && b == 168))
        }
        return host.contains('.')
    }

    /** Turns [href] into an absolute URL relative to the page at [baseUrl], or null if it cannot be one. */
    fun resolve(baseUrl: String, href: String): String? {
        val ref = href.trim()
        if (ref.isEmpty() || ref.startsWith("data:", ignoreCase = true) || ref.startsWith("javascript:", ignoreCase = true)) return null
        if (ref.startsWith("http://", true) || ref.startsWith("https://", true)) return ref
        val scheme = baseUrl.substringBefore("://", "https")
        val rest = baseUrl.substringAfter("://", "")
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty()) return null
        if (ref.startsWith("//")) return "$scheme:$ref"
        if (ref.startsWith("/")) return "$scheme://$authority$ref"
        val path = rest.substringAfter(authority, "").substringBefore('?').substringBefore('#')
        val directory = if (path.contains('/')) path.substringBeforeLast('/') + "/" else "/"
        return "$scheme://$authority$directory$ref"
    }

    /** Every usable icon the page declares. SVG icons are skipped: Android cannot decode them as bitmaps. */
    fun parse(html: String, baseUrl: String): List<Candidate> {
        val result = ArrayList<Candidate>()
        for (match in linkTag.findAll(html)) {
            val attrs = HashMap<String, String>()
            for (a in attribute.findAll(match.value)) {
                attrs[a.groupValues[1].lowercase()] = a.groupValues[2].ifEmpty { a.groupValues[3].ifEmpty { a.groupValues[4] } }
            }
            val rel = attrs["rel"]?.lowercase()?.split(Regex("\\s+")).orEmpty()
            if (rel.none { it.contains("icon") } || rel.any { it == "mask-icon" }) continue
            val href = attrs["href"] ?: continue
            val type = attrs["type"]?.lowercase().orEmpty()
            if (type.contains("svg") || href.substringBefore('?').lowercase().endsWith(".svg")) continue
            val url = resolve(baseUrl, href) ?: continue
            val size = attrs["sizes"]?.let { sizes ->
                Regex("(\\d+)x(\\d+)").findAll(sizes.lowercase()).maxOfOrNull { it.groupValues[1].toInt() }
            } ?: 0
            val kind = if (rel.any { it.startsWith("apple-touch-icon") }) Kind.APPLE_TOUCH else Kind.ICON
            result += Candidate(url, size, kind)
        }
        return result
    }

    /** Best first: Apple touch icons (large, sharp), then the icon whose size is closest to 128 px. */
    fun ranked(candidates: List<Candidate>): List<Candidate> =
        candidates.distinctBy { it.url }.sortedByDescending { score(it) }

    private fun score(candidate: Candidate): Int {
        val kindWeight = if (candidate.kind == Kind.APPLE_TOUCH) 1000 else 0
        val size = if (candidate.size > 0) candidate.size else 48
        return kindWeight - abs(size - 128)
    }

    /** A stable, pleasant colour for a site with no icon yet, as ARGB. The same host always gets the same one. */
    fun colorFor(host: String): Int {
        val hue = ((host.hashCode().toLong() and 0x7FFFFFFF) % 360).toFloat()
        return hsvToArgb(hue, 0.55f, 0.62f)
    }

    private fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val c = value * saturation
        val x = c * (1 - abs((hue / 60f) % 2 - 1))
        val m = value - c
        val (r, g, b) = when {
            hue < 60 -> Triple(c, x, 0f)
            hue < 120 -> Triple(x, c, 0f)
            hue < 180 -> Triple(0f, c, x)
            hue < 240 -> Triple(0f, x, c)
            hue < 300 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun channel(v: Float) = ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
