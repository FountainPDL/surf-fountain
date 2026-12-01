package com.surffountain.browser.downloads

import android.app.DownloadManager
import android.content.Context
import com.surffountain.browser.data.local.entity.DownloadStatus

/** One DownloadManager row, translated into this app's vocabulary. */
data class DownloadSnapshot(
    val systemId: Long,
    val status: DownloadStatus,
    val localUri: String?,
    val totalBytes: Long,
    val downloadedBytes: Long,
    /** DownloadManager.COLUMN_REASON: an ERROR_* / HTTP code when failed, a PAUSED_* code when paused. */
    val reason: Int = 0
) {
    val isFinished: Boolean get() = status == DownloadStatus.COMPLETE || status == DownloadStatus.FAILED

    /** 0..100, or -1 while the total size is not known yet. */
    val percent: Int
        get() = if (totalBytes > 0) ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else -1
}

/**
 * The single place that talks to DownloadManager's query API. Used by the
 * completion receiver, the app-start reconcile, and the Downloads screen's
 * live progress, so all three agree on what a status code means.
 */
object DownloadSync {

    fun query(context: Context, systemIds: List<Long>): List<DownloadSnapshot> {
        if (systemIds.isEmpty()) return emptyList()
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(*systemIds.toLongArray())
        val result = mutableListOf<DownloadSnapshot>()
        manager.query(query)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
            val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val soFarIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
            while (cursor.moveToNext()) {
                val systemStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
                result += DownloadSnapshot(
                    systemId = if (idIdx >= 0) cursor.getLong(idIdx) else -1L,
                    status = when (systemStatus) {
                        DownloadManager.STATUS_PENDING -> DownloadStatus.PENDING
                        DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                        DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                        DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETE
                        else -> DownloadStatus.FAILED
                    },
                    localUri = if (uriIdx >= 0) cursor.getString(uriIdx) else null,
                    totalBytes = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L,
                    downloadedBytes = if (soFarIdx >= 0) cursor.getLong(soFarIdx) else 0L,
                    reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
                )
            }
        }
        return result
    }
}
