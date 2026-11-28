package com.surffountain.browser

import android.app.Application
import android.app.DownloadManager
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.surffountain.browser.data.repository.DownloadRepository
import com.surffountain.browser.downloads.DownloadCompletionReceiver
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Application entry point. Annotated for Hilt so it generates the
 * top-level dependency container every module in [di] hangs off of.
 *
 * Beyond that it registers the download-completion receiver for the whole
 * process lifetime, and reconciles any downloads that finished while the
 * app was not running.
 */
@HiltAndroidApp
class SurfFountainApplication : Application() {

    @Inject
    lateinit var downloadRepository: DownloadRepository

    private val appScope = CoroutineScope(SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        val receiver = DownloadCompletionReceiver(downloadRepository, appScope)
        // RECEIVER_EXPORTED, not NOT_EXPORTED: ACTION_DOWNLOAD_COMPLETE is sent
        // by the system download provider, which is a different app from this
        // one. A NOT_EXPORTED receiver is not delivered broadcasts from other
        // apps, so on recent Android versions the completion event never
        // arrived and every row stayed on "Downloading…" forever. Exported is
        // safe here: it is a protected system broadcast that only the system
        // can send.
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
        appScope.launch { downloadRepository.reconcile(applicationContext) }
    }
}
