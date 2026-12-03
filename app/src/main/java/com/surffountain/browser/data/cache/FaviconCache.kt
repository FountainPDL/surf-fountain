package com.surffountain.browser.data.cache

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Anything that can supply a site's icon. Screens get one through LocalFaviconLoader. */
interface FaviconLoader {
    /** Memory-only lookup, safe to call from the main thread. */
    fun peek(host: String): Bitmap?

    /** The icon, fetching it from the site if it has never been seen. Null if the site has none. */
    suspend fun load(host: String): Bitmap?
}

/**
 * Site icons, kept per host in memory and on disk, and fetched from the site
 * itself when missing. The WebView only hands out a page's icon once per load,
 * so on its own every restored tab, bookmark, history entry and shortcut would
 * show a plain letter until that page was visited again.
 *
 * Hosts are keyed without "www." so www.example.com and example.com share one icon.
 */
@Singleton
class FaviconCache @Inject constructor(
    @ApplicationContext context: Context,
    private val fetcher: FaviconFetcher
) : FaviconLoader {
    private val memory = LruCache<String, Bitmap>(MEMORY_ENTRIES)
    private val dir = File(context.cacheDir, "favicons").apply { mkdirs() }

    // Hosts that had no icon, so a list of 200 entries does not retry them all on every scroll.
    private val misses = LruCache<String, Long>(MISS_ENTRIES)

    private fun key(host: String): String = host.lowercase().removePrefix("www.")

    override fun peek(host: String): Bitmap? = key(host).let { if (it.isBlank()) null else memory.get(it) }

    /** Memory and disk only; never touches the network. Used while restoring tabs at start-up. */
    suspend fun loadCached(host: String): Bitmap? {
        val k = key(host)
        if (k.isBlank()) return null
        memory.get(k)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val file = fileFor(k)
                if (!file.exists()) {
                    null
                } else {
                    BitmapFactory.decodeFile(file.absolutePath)?.also { memory.put(k, it) }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun load(host: String): Bitmap? {
        val k = key(host)
        if (k.isBlank()) return null
        loadCached(k)?.let { return it }
        val missedAt = misses.get(k)
        if (missedAt != null && System.currentTimeMillis() - missedAt < MISS_TTL_MS) return null
        val fetched = fetcher.fetch(k)
        if (fetched == null) {
            misses.put(k, System.currentTimeMillis())
            return null
        }
        save(k, fetched)
        return memory.get(k) ?: fetched
    }

    suspend fun save(host: String, icon: Bitmap) {
        val k = key(host)
        if (k.isBlank() || icon.width <= 0 || icon.height <= 0) return
        val scaled = if (icon.width > MAX_SIDE || icon.height > MAX_SIDE) {
            val ratio = MAX_SIDE.toFloat() / maxOf(icon.width, icon.height)
            Bitmap.createScaledBitmap(
                icon,
                maxOf(1, (icon.width * ratio).toInt()),
                maxOf(1, (icon.height * ratio).toInt()),
                true
            )
        } else {
            icon
        }
        memory.put(k, scaled)
        misses.remove(k)
        withContext(Dispatchers.IO) {
            try {
                fileFor(k).outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } catch (_: Exception) {
                // Best effort: the memory copy still works this session.
            }
        }
    }

    private fun fileFor(key: String): File =
        File(dir, key.replace(Regex("[^A-Za-z0-9.-]"), "_") + ".png")

    private companion object {
        const val MEMORY_ENTRIES = 96
        const val MISS_ENTRIES = 256
        const val MISS_TTL_MS = 6 * 60 * 60 * 1000L
        const val MAX_SIDE = 128
    }
}
