package com.surffountain.browser.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The New Tab wallpaper. A picked photo is copied into the app's own storage
 * (scaled down and rotated upright), so it keeps working if the original is
 * moved or deleted, and nothing about it ever leaves the device.
 */
@Singleton
class WallpaperStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val file = File(context.filesDir, "home_wallpaper.jpg")

    @Volatile
    private var cached: Bitmap? = null

    @Volatile
    private var cachedVersion = -1

    /** The wallpaper, or null if there is none. [version] lets a replaced wallpaper bypass the memory copy. */
    suspend fun load(version: Int): Bitmap? = withContext(Dispatchers.IO) {
        val current = cached
        if (current != null && cachedVersion == version) return@withContext current
        val decoded = try {
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        } catch (_: Exception) {
            null
        }
        cached = decoded
        cachedVersion = version
        decoded
    }

    /** Copies [uri] in. Returns false if it could not be read as an image. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@withContext false

            val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }

            // Camera photos are often stored sideways with a rotation flag that BitmapFactory ignores.
            val orientation = context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            val upright = if (degrees != 0f) {
                Bitmap.createBitmap(
                    scaled, 0, 0, scaled.width, scaled.height,
                    Matrix().apply { postRotate(degrees) }, true
                )
            } else {
                scaled
            }

            file.outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            cached = null
            cachedVersion = -1
            true
        } catch (_: Exception) {
            false
        }
    }

    fun delete() {
        file.delete()
        cached = null
        cachedVersion = -1
    }

    private companion object {
        const val MAX_SIDE = 1600
    }
}
