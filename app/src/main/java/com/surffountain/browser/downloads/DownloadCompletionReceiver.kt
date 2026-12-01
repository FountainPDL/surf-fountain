package com.surffountain.browser.downloads

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.surffountain.browser.data.local.entity.DownloadStatus
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.data.repository.DownloadRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Registered dynamically (SurfFountainApplication.onCreate) rather than in
 * the manifest — implicit broadcast manifest registration has been
 * restricted since Android 8.
 *
 * A very small download can finish before its Room row has even been
 * inserted (the row is written right after enqueue). The update then matches
 * zero rows, so it is retried a few times instead of leaving the row stuck
 * on "Downloading…" forever.
 */
class DownloadCompletionReceiver(
    private val repository: DownloadRepository,
    private val settings: SettingsDataStore,
    private val scope: CoroutineScope
) : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val systemId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        if (systemId == -1L) return

        val appContext = context.applicationContext
        scope.launch {
            val snapshot = DownloadSync.query(appContext, listOf(systemId)).firstOrNull()
            val status = snapshot?.status ?: DownloadStatus.FAILED
            val reason = if (status == DownloadStatus.FAILED) snapshot?.reason else null
            var rows = repository.markStatus(systemId, status, snapshot?.localUri, snapshot?.totalBytes ?: -1L, reason)
            var attempts = 0
            while (rows == 0 && attempts < 6) {
                delay(500)
                rows = repository.markStatus(systemId, status, snapshot?.localUri, snapshot?.totalBytes ?: -1L, reason)
                attempts++
            }
            if (status == DownloadStatus.COMPLETE && settings.downloadOptions.first().autoOpen) {
                repository.findBySystemId(systemId)?.let { DownloadFiles.autoOpen(appContext, it) }
            }
        }
    }
}
