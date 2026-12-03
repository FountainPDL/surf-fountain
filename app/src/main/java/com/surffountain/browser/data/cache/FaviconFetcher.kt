package com.surffountain.browser.data.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches a site's icon straight from the site itself, the same request any
 * browser makes when it visits that site. No third-party icon service is
 * involved, so nothing about which sites you use is sent to anyone else.
 *
 * Order: read the page's own <link rel="icon"> declarations (Apple touch icons
 * first, they are the sharpest), then fall back to /favicon.ico. At most four
 * icons are fetched at once, each fetch is capped in time and size, and local or
 * private-network hosts are never contacted.
 */
@Singleton
class FaviconFetcher @Inject constructor() {

    private val gate = Semaphore(MAX_PARALLEL)

    /** The icon for [host] (no scheme), or null if the site has none or cannot be reached. */
    suspend fun fetch(host: String): Bitmap? {
        val clean = FaviconLinks.hostOf("https://$host/")
        if (!FaviconLinks.isPublicHost(clean)) return null
        return withTimeoutOrNull(TOTAL_TIMEOUT_MS) {
            gate.withPermit { withContext(Dispatchers.IO) { fetchBlocking(clean) } }
        }
    }

    private fun fetchBlocking(host: String): Bitmap? {
        for (base in listOf("https://$host/", "https://www.$host/", "http://$host/")) {
            val page = readText(base) ?: continue
            val candidates = FaviconLinks.ranked(FaviconLinks.parse(page.second, page.first))
                .map { it.url }
                .take(MAX_CANDIDATES)
            val origin = page.first.substringBefore("://", "https") + "://" +
                page.first.substringAfter("://").substringBefore('/')
            for (url in candidates + "$origin/favicon.ico") {
                decode(url)?.let { return it }
            }
            return null
        }
        return null
    }

    /** The page's final URL (after redirects) and its first part as text, or null. */
    private fun readText(url: String): Pair<String, String>? = try {
        val connection = open(url)
        try {
            if (connection.responseCode != 200) {
                null
            } else {
                val bytes = connection.inputStream.use { readLimited(it, MAX_HTML_BYTES) }
                connection.url.toString() to String(bytes, Charsets.UTF_8)
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: Exception) {
        null
    }

    private fun decode(url: String): Bitmap? = try {
        val connection = open(url)
        try {
            if (connection.responseCode != 200) {
                null
            } else {
                val bytes = connection.inputStream.use { readLimited(it, MAX_IMAGE_BYTES) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?.takeIf { it.width >= MIN_SIDE && it.height >= MIN_SIDE }
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: Exception) {
        null
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "text/html,image/*;q=0.9,*/*;q=0.5")
        return connection
    }

    /** Reads at most [limit] bytes; anything larger is cut off rather than held in memory. */
    private fun readLimited(stream: java.io.InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val read = stream.read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private companion object {
        const val MAX_PARALLEL = 4
        const val MAX_CANDIDATES = 4
        const val MAX_HTML_BYTES = 128 * 1024
        const val MAX_IMAGE_BYTES = 512 * 1024
        const val MIN_SIDE = 16
        const val TIMEOUT_MS = 4_000
        const val TOTAL_TIMEOUT_MS = 12_000L
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }
}
