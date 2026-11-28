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
 * resume, background continuation, and the system's own progress
 * notification for free.
 *
 * Returns a [Result] so a failure (unsupported scheme, a refused request, a
 * SecurityException) reaches the caller as a message it can show, instead of
 * crashing the app or — the old behaviour — failing silently.
 */
object DownloadStarter {

    fun enqueue(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        referer: String? = null
    ): Result<Pair<Long, String>> = runCatching {
        val uri = Uri.parse(url)
        require(uri.scheme == "http" || uri.scheme == "https") {
            "only http and https links can be downloaded"
        }
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)

        val request = DownloadManager.Request(uri).apply {
            setTitle(fileName)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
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
