package com.surffountain.browser.downloads

import android.app.DownloadManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.surffountain.browser.data.local.entity.DownloadEntity

/**
 * Everything the Downloads page does to a file on disk.
 *
 * Files saved by the system DownloadManager into the public Downloads folder
 * are registered in MediaStore under this app, so this app can rename, share
 * and delete them without any storage permission. The DownloadManager's own
 * record only knows the ORIGINAL path, so after a rename it can no longer
 * find the file; that is why lookups go through MediaStore by file name first
 * and only fall back to the DownloadManager.
 *
 * Every function is best-effort and never throws: the caller gets a null /
 * false / failed Result and tells the user.
 */
object DownloadFiles {

    private fun manager(context: Context) =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /** The MediaStore row for a file in the Downloads folder, or null. */
    fun findMediaUri(context: Context, fileName: String): Uri? {
        return try {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            val args = arrayOf(fileName, Environment.DIRECTORY_DOWNLOADS + "/%")
            context.contentResolver.query(
                collection, arrayOf(MediaStore.MediaColumns._ID), selection, args, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) ContentUris.withAppendedId(collection, cursor.getLong(0)) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** The best URI for opening or sharing the file: MediaStore first (it survives a rename). */
    fun contentUri(context: Context, item: DownloadEntity): Uri? {
        findMediaUri(context, item.fileName)?.let { return it }
        return try {
            manager(context).getUriForDownloadedFile(item.systemDownloadId)
        } catch (_: Exception) {
            null
        }
    }

    /** MIME type from the CURRENT file name (a rename can change the extension). */
    fun mimeType(item: DownloadEntity): String {
        val extension = item.fileName.substringAfterLast('.', "").lowercase()
        val byExtension = if (extension.isEmpty()) null else MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        return byExtension ?: item.mimeType ?: "*/*"
    }

    fun exists(context: Context, item: DownloadEntity): Boolean {
        if (findMediaUri(context, item.fileName) != null) return true
        return try {
            val uri = manager(context).getUriForDownloadedFile(item.systemDownloadId) ?: return false
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /** Renames the real file. Returns the name it actually ended up with. */
    fun rename(context: Context, item: DownloadEntity, newName: String): Result<String> = runCatching {
        val cleaned = DownloadListLogic.sanitizeFileName(newName)
        require(cleaned.isNotEmpty()) { "empty name" }
        val uri = findMediaUri(context, item.fileName) ?: error("file not found")
        val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, cleaned) }
        check(context.contentResolver.update(uri, values, null, null) > 0) { "not renamed" }
        // MediaStore may adjust the name if another file already has it.
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: cleaned
    }

    /** Deletes the file from the device. True if it is gone afterwards. */
    fun deleteFile(context: Context, item: DownloadEntity): Boolean {
        // For a download that has not finished this is a cancel; for a finished
        // one it also deletes the file the DownloadManager knows about.
        try {
            manager(context).remove(item.systemDownloadId)
        } catch (_: Exception) {
            // Already gone from the DownloadManager.
        }
        findMediaUri(context, item.fileName)?.let { uri ->
            try {
                context.contentResolver.delete(uri, null, null)
            } catch (_: Exception) {
                // Reported through the exists() check below.
            }
        }
        return !exists(context, item)
    }

    /** Stops a running download and forgets it in the system downloader. */
    fun cancel(context: Context, item: DownloadEntity) {
        try {
            manager(context).remove(item.systemDownloadId)
        } catch (_: Exception) {
            // Nothing to cancel.
        }
    }

    /** Total size of the device's shared storage, for the "Using X of Y" line. 0 if unknown. */
    @Suppress("DEPRECATION")
    fun totalStorageBytes(): Long = try {
        StatFs(Environment.getExternalStorageDirectory().absolutePath).totalBytes
    } catch (_: Exception) {
        0L
    }

    /** Where the system downloader saves files, for display only. */
    @Suppress("DEPRECATION")
    fun downloadsPath(): String =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath

    /**
     * Opens a finished download straight away when the "open automatically"
     * option is on. Only media and documents: an installer or an archive is
     * never launched without the user asking.
     */
    fun autoOpen(context: Context, item: DownloadEntity): Boolean {
        val category = DownloadListLogic.categoryOf(item)
        if (category != DownloadCategory.IMAGE && category != DownloadCategory.VIDEO &&
            category != DownloadCategory.AUDIO && category != DownloadCategory.DOCUMENT
        ) {
            return false
        }
        val uri = contentUri(context, item) ?: return false
        return try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, mimeType(item))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Opens the system's own Downloads app. */
    fun openSystemDownloads(context: Context): Boolean = try {
        context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }
}
