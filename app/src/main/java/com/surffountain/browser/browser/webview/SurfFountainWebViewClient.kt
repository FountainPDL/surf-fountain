package com.surffountain.browser.browser.webview

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.surffountain.browser.privacy.AdBlockEngine
import java.io.ByteArrayInputStream

/**
 * Policy: let the WebView handle http/https itself, hand any other scheme
 * (tel:, mailto:, market:, intent:, ...) to the OS.
 *
 * Shields: [shouldInterceptRequest] runs on a background thread (WebView's
 * own contract) for every sub-resource a page loads. Main-frame navigations
 * are never blocked here, only a site's own sub-resources.
 *
 * Downloads: a URL ending in a well-known download-only extension is
 * intercepted BEFORE the WebView navigates to it (that is what fixed the
 * black-screen / reload-loop bug). setDownloadListener (BrowserScreen) stays
 * as the fallback for downloads only revealed by a Content-Disposition header.
 *
 * Back/forward: every history change is pushed to the listener so the UI never
 * has to poll the WebView (polling from Compose is what left the buttons
 * permanently disabled).
 */
class SurfFountainWebViewClient(
    private val listener: WebViewEventListener,
    private val isShieldsEnabled: () -> Boolean,
    private val allowlistForCurrentSite: () -> Set<String> = { emptySet() },
    private val onDownloadUrl: (url: String) -> Unit
) : WebViewClient() {

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (url == null || url == BLANK_URL) return
        listener.onPageStarted(url)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        if (url == BLANK_URL) {
            // The blank page only exists to wipe the reused WebView for a new
            // tab; drop its history so it is never a back-target.
            view?.clearHistory()
            notifyNavigationState(view)
            return
        }
        url?.let { listener.onPageFinished(it, view?.title) }
        notifyNavigationState(view)
    }

    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        notifyNavigationState(view)
    }

    private fun notifyNavigationState(view: WebView?) {
        if (view == null) return
        listener.onNavigationStateChanged(view.canGoBackIgnoringBlank(), view.canGoForward())
    }

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        if (request == null || request.isForMainFrame) {
            return super.shouldInterceptRequest(view, request)
        }
        val host = request.url?.host
        return if (AdBlockEngine.isBlocked(host, isShieldsEnabled(), allowlistForCurrentSite())) {
            listener.onRequestBlocked(host.orEmpty())
            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        } else {
            super.shouldInterceptRequest(view, request)
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val uri = request?.url ?: return false
        return when (uri.scheme) {
            "http", "https" -> {
                if (isLikelyDownload(uri.path)) {
                    onDownloadUrl(uri.toString())
                    true
                } else {
                    false
                }
            }
            // Handled by the WebView itself.
            "about", "data", "blob", "javascript", "file" -> false
            "intent" -> {
                openIntentUri(view, uri.toString())
                true
            }
            else -> {
                try {
                    view?.context?.startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (_: ActivityNotFoundException) {
                    // No app can handle it — silently ignore rather than crash.
                } catch (_: SecurityException) {
                    // Same: an app refused the hand-off; never crash the browser.
                }
                true
            }
        }
    }

    /**
     * intent:// links (used by sites to open their own app). Parsed with the
     * standard hardening: BROWSABLE category only, no explicit component, no
     * selector, so a web page can never target an arbitrary internal
     * activity. If nothing can handle it, the page's own browser_fallback_url
     * is loaded instead.
     */
    private fun openIntentUri(view: WebView?, url: String) {
        if (view == null) return
        try {
            val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            intent.component = null
            intent.selector = null
            view.context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val fallback = try {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url")
            } catch (_: Exception) {
                null
            }
            if (!fallback.isNullOrBlank() && (fallback.startsWith("https://") || fallback.startsWith("http://"))) {
                view.loadUrl(fallback)
            }
        } catch (_: Exception) {
            // Malformed intent URI or a refused hand-off: ignore, never crash.
        }
    }

    private fun isLikelyDownload(path: String?): Boolean {
        val lower = path?.lowercase() ?: return false
        return DOWNLOAD_EXTENSIONS.any { lower.endsWith(it) }
    }

    companion object {
        private val DOWNLOAD_EXTENSIONS = listOf(
            ".pdf", ".zip", ".rar", ".7z", ".apk", ".exe", ".dmg", ".iso",
            ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx"
        )
    }
}
