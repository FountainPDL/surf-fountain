package com.surffountain.browser

import android.app.Application
import android.app.DownloadManager
import android.content.ComponentCallbacks2
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.core.content.ContextCompat
import com.surffountain.browser.browser.webview.WebViewPool
import com.surffountain.browser.data.preferences.SettingsDataStore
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

    @Inject
    lateinit var webViewPool: WebViewPool

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    private val appScope = CoroutineScope(SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        val receiver = DownloadCompletionReceiver(downloadRepository, settingsDataStore, appScope)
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

        // The first WebView in a process pays a one-off start-up cost (loading
        // the browser engine). Pay it a moment after launch, while the user is
        // still looking at the first frame, so the first real page does not.
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                WebView(applicationContext).destroy()
            } catch (_: Exception) {
                // No WebView provider available right now; nothing to warm up.
            }
        }, 400)
    }

    /**
     * Android is short on memory: keep only the tab on screen alive. Every
     * other tab's state is saved first, so it comes back as it was.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
        ) {
            webViewPool.trimForMemory()
        }
    }
}
