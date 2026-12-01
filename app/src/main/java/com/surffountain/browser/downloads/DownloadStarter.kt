package com.surffountain.browser.downloads

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil

/**
 * Hands the actual file transfer to Android's own DownloadManager system
 * service rather than reimplementing HTTP downloading — that gets retry,
 * background continuation, and the system's own progress notification for
 * free. (It also means there is no user-controlled pause/resume: the system
 * downloader pauses by itself when the network drops and resumes on its own.)
 *
 * Returns a [Result] so a failure (unsupported scheme, a refused request, a
 * SecurityException) reaches the caller as a message it can show, instead of
 * crashing the app or — the old behaviour — failing silently.
 */
object DownloadStarter {

    fun suggestedFileName(url: String, contentDisposition: String?, mimeType: String?): String =
        URLUtil.guessFileName(url, contentDisposition, mimeType)

    fun enqueue(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        referer: String? = null,
        options: DownloadOptions = DownloadOptions(),
        fileNameOverride: String? = null
    ): Result<Pair<Long, String>> = runCatching {
        val uri = Uri.parse(url)
        require(uri.scheme == "http" || uri.scheme == "https") {
            "only http and https links can be downloaded"
        }
        val chosen = fileNameOverride?.let { DownloadListLogic.sanitizeFileName(it) }?.takeIf { it.isNotEmpty() }
        val fileName = chosen ?: suggestedFileName(url, contentDisposition, mimeType)

        val request = DownloadManager.Request(uri).apply {
            setTitle(fileName)
            setNotificationVisibility(
                if (options.showProgressNotification) {
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                } else {
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_ONLY_COMPLETION
                }
            )
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            if (options.wifiOnly) {
                setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI)
            }
            setAllowedOverMetered(!options.wifiOnly)
            setAllowedOverRoaming(options.allowRoaming)
            if (!mimeType.isNullOrBlank()) setMimeType(mimeType)

            val cookie = CookieManager.getInstance().getCookie(url)
            if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
            if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
            if (!referer.isNullOrBlank()) addRequestHeader("Referer", referer)
        }

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.enqueue(request) to fileName
    }
}
