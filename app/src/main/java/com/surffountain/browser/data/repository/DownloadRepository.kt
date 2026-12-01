package com.surffountain.browser.data.repository

import android.content.Context
import com.surffountain.browser.data.local.dao.DownloadDao
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import com.surffountain.browser.downloads.DownloadSync
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class DownloadRepository @Inject constructor(
    private val downloadDao: DownloadDao
) {
    fun observeDownloads(): Flow<List<DownloadEntity>> = downloadDao.observeAll()

    suspend fun recordNewDownload(
        systemDownloadId: Long,
        url: String,
        fileName: String,
        mimeType: String?,
        referrer: String? = null
    ): Long = downloadDao.insert(
        DownloadEntity(
            systemDownloadId = systemDownloadId,
            url = url,
            fileName = fileName,
            mimeType = mimeType,
            status = DownloadStatus.RUNNING,
            referrer = referrer
        )
    )

    /** Returns the number of rows updated (0 if the row is not there yet). */
    suspend fun markStatus(
        systemDownloadId: Long,
        status: DownloadStatus,
        localUri: String?,
        totalBytes: Long,
        failureReason: Int? = null
    ): Int = downloadDao.updateStatus(systemDownloadId, status, localUri, totalBytes, failureReason)

    /**
     * Brings every unfinished row in line with what the system DownloadManager
     * says. Runs at app start: if the app was killed while a download was in
     * flight, the completion broadcast was missed and the row would otherwise
     * show "Downloading…" forever. A row the DownloadManager no longer knows
     * about (cancelled from the system UI) is marked failed.
     */
    suspend fun reconcile(context: Context) {
        val unfinished = downloadDao.getUnfinished()
        if (unfinished.isEmpty()) return
        val snapshots = DownloadSync.query(context, unfinished.map { it.systemDownloadId })
            .associateBy { it.systemId }
        for (row in unfinished) {
            val snapshot = snapshots[row.systemDownloadId]
            if (snapshot == null) {
                downloadDao.updateStatus(row.systemDownloadId, DownloadStatus.FAILED, null, row.totalBytes, null)
            } else if (snapshot.isFinished) {
                val reason = if (snapshot.status == DownloadStatus.FAILED) snapshot.reason else null
                downloadDao.updateStatus(row.systemDownloadId, snapshot.status, snapshot.localUri, snapshot.totalBytes, reason)
            }
        }
    }

    suspend fun findBySystemId(systemDownloadId: Long): DownloadEntity? = downloadDao.findBySystemId(systemDownloadId)

    suspend fun getByIds(ids: List<Long>): List<DownloadEntity> = downloadDao.getByIds(ids)

    suspend fun rename(id: Long, fileName: String) = downloadDao.rename(id, fileName)

    suspend fun resetForRetry(id: Long, systemDownloadId: Long) =
        downloadDao.resetForRetry(id, systemDownloadId, System.currentTimeMillis())

    suspend fun restore(downloads: List<DownloadEntity>) = downloadDao.insertAll(downloads)

    suspend fun delete(id: Long) = downloadDao.delete(id)

    suspend fun deleteByIds(ids: List<Long>) = downloadDao.deleteByIds(ids)

    suspend fun clearAll() = downloadDao.clearAll()
}
