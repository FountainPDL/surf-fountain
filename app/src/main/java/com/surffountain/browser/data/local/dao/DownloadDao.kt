package com.surffountain.browser.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Insert
    suspend fun insert(download: DownloadEntity): Long

    /** Puts removed rows back (Undo), keeping their original ids. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(downloads: List<DownloadEntity>)

    @Query("SELECT * FROM downloads WHERE systemDownloadId = :systemDownloadId LIMIT 1")
    suspend fun findBySystemId(systemDownloadId: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<DownloadEntity>

    /** Rows that never reached a final state — used to reconcile with the
     *  system DownloadManager after the app was killed mid-download. */
    @Query("SELECT * FROM downloads WHERE status IN ('PENDING', 'RUNNING', 'PAUSED')")
    suspend fun getUnfinished(): List<DownloadEntity>

    /** Returns how many rows matched, so callers can tell "row not inserted
     *  yet" (0) from success. */
    @Query(
        "UPDATE downloads SET status = :status, localUri = :localUri, totalBytes = :totalBytes, " +
            "failureReason = :failureReason WHERE systemDownloadId = :systemDownloadId"
    )
    suspend fun updateStatus(
        systemDownloadId: Long,
        status: DownloadStatus,
        localUri: String?,
        totalBytes: Long,
        failureReason: Int?
    ): Int

    @Query("UPDATE downloads SET fileName = :fileName WHERE id = :id")
    suspend fun rename(id: Long, fileName: String)

    /** A retry: same row, new system download, back to the start. */
    @Query(
        "UPDATE downloads SET systemDownloadId = :systemDownloadId, status = 'RUNNING', " +
            "failureReason = NULL, localUri = NULL, totalBytes = -1, createdAt = :now WHERE id = :id"
    )
    suspend fun resetForRetry(id: Long, systemDownloadId: Long, now: Long)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM downloads WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}
