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

/**
 * Site icons, kept per host in memory and on disk. The WebView only hands
 * out a page's icon once per load and never again, so without a cache every
 * restored tab and every shortcut had to show a plain letter until the page
 * was visited again.
 */
@Singleton
class FaviconCache @Inject constructor(
    @ApplicationContext context: Context
) {
    private val memory = LruCache<String, Bitmap>(MEMORY_ENTRIES)
    private val dir = File(context.cacheDir, "favicons").apply { mkdirs() }

    /** Memory-only lookup, safe to call from the main thread. */
    fun peek(host: String): Bitmap? = if (host.isBlank()) null else memory.get(host)

    /** Memory first, then disk. */
    suspend fun load(host: String): Bitmap? {
        if (host.isBlank()) return null
        memory.get(host)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val file = fileFor(host)
                if (!file.exists()) {
                    null
                } else {
                    BitmapFactory.decodeFile(file.absolutePath)?.also { memory.put(host, it) }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun save(host: String, icon: Bitmap) {
        if (host.isBlank() || icon.width <= 0 || icon.height <= 0) return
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
        memory.put(host, scaled)
        withContext(Dispatchers.IO) {
            try {
                fileFor(host).outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } catch (_: Exception) {
                // Best effort: the memory copy still works this session.
            }
        }
    }

    private fun fileFor(host: String): File =
        File(dir, host.replace(Regex("[^A-Za-z0-9.-]"), "_") + ".png")

    private companion object {
        const val MEMORY_ENTRIES = 64
        const val MAX_SIDE = 96
    }
}
