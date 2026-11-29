package com.surffountain.browser.browser.webview

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps each tab's WebView state (back/forward list, scroll position, form
 * data) on disk, so a tab comes back exactly as it was even after Android
 * killed the app in the background. Without this only the tab's URL
 * survived, and the page's back-stack was lost.
 *
 * The state is a Bundle produced by WebView.saveState. It is written with a
 * Parcel, which is fine for restoring on the same device and app, but is not
 * guaranteed stable across Android or WebView upgrades. That is why every
 * read is wrapped: a state that cannot be read simply means that tab reloads
 * its URL, never a crash.
 */
@Singleton
class TabStateStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val dir = File(context.filesDir, "tab_state").apply { mkdirs() }

    fun save(tabId: String, state: Bundle) {
        var parcel: Parcel? = null
        try {
            parcel = Parcel.obtain()
            parcel.writeBundle(state)
            val bytes = parcel.marshall()
            // A pathological history can be huge; losing its state is better
            // than filling storage.
            if (bytes.size <= MAX_BYTES) File(dir, "$tabId.bin").writeBytes(bytes)
        } catch (_: Exception) {
            // Best effort: the tab simply reloads its URL next time.
        } finally {
            parcel?.recycle()
        }
    }

    fun load(tabId: String): Bundle? {
        val file = File(dir, "$tabId.bin")
        if (!file.exists()) return null
        var parcel: Parcel? = null
        return try {
            val bytes = file.readBytes()
            parcel = Parcel.obtain()
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            parcel.readBundle(TabStateStore::class.java.classLoader)
        } catch (_: Exception) {
            file.delete()
            null
        } finally {
            parcel?.recycle()
        }
    }

    fun delete(tabId: String) {
        File(dir, "$tabId.bin").delete()
    }

    /** Removes state files whose tab no longer exists. */
    fun prune(validTabIds: Set<String>) {
        dir.listFiles()?.forEach { file ->
            if (file.name.removeSuffix(".bin") !in validTabIds) file.delete()
        }
    }

    private companion object {
        const val MAX_BYTES = 2_000_000
    }
}
