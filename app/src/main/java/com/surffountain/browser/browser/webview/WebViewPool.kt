package com.surffountain.browser.browser.webview

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One live WebView PER TAB, kept alive across screen changes.
 *
 * Why this exists: the browser used to share a single WebView between all
 * tabs and create it inside the BrowserScreen composable. Opening Settings,
 * History or Downloads removes BrowserScreen from composition, which threw
 * that WebView (and the page's back-stack) away, and every tab switch had to
 * reload the page from a saved Bundle. That is what felt "not retentive".
 *
 * Now each tab keeps its own WebView, so switching tabs or visiting another
 * screen and coming back shows the page exactly as left: same scroll, same
 * form data, same history, video still where it was.
 *
 * Memory is bounded: at most [MAX_LIVE] WebViews exist. The least recently
 * used one is saved to a Bundle (via [stateSink]) and destroyed; it is
 * recreated from that Bundle the next time its tab is opened. Tabs on the
 * New Tab page have no WebView at all until they navigate somewhere.
 *
 * WebViews are created with a MutableContextWrapper around the application
 * context, so a WebView held here never leaks an Activity; the Activity
 * context is swapped in only while the view is on screen.
 */
@Singleton
class WebViewPool @Inject constructor(
    @ApplicationContext private val appContext: Context
) {

    /** What the pool needs from the UI. Implemented by BrowserScreen while it is on screen. */
    interface Host {
        fun onShowFileChooser(
            callback: ValueCallback<Array<Uri>>,
            params: WebChromeClient.FileChooserParams
        ): Boolean

        fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback)
        fun onHideCustomView()
        fun onDownload(
            webView: WebView,
            url: String,
            userAgent: String?,
            contentDisposition: String?,
            mimeType: String?
        )
    }

    @Volatile
    var host: Host? = null

    /** Receives each tab's WebView state when its WebView is evicted or the app stops. */
    var stateSink: ((tabId: String, state: Bundle) -> Unit)? = null

    // Access-ordered: iteration starts at the least recently used entry.
    private val live = LinkedHashMap<String, WebView>(8, 0.75f, true)
    private val appliedNavigation = HashMap<String, Int>()
    private var shownTabId: String? = null

    fun peek(tabId: String): WebView? = live[tabId]

    /**
     * Records that [navigationRequestId] has been applied to this tab, and
     * returns true if that is a NEW explicit navigation (the user asked to go
     * somewhere) rather than the screen merely being shown again.
     */
    fun consumeNavigation(tabId: String, navigationRequestId: Int): Boolean {
        val previous = appliedNavigation.put(tabId, navigationRequestId)
        return previous != null && previous != navigationRequestId
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        tabId: String,
        listener: WebViewEventListener,
        isShieldsEnabled: () -> Boolean
    ): WebView {
        live[tabId]?.let { return it }
        val webView = WebView(MutableContextWrapper(appContext))
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.setSupportZoom(true)
        webView.settings.builtInZoomControls = true
        webView.settings.displayZoomControls = false
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        webView.webViewClient = SurfFountainWebViewClient(
            listener = listener,
            isShieldsEnabled = isShieldsEnabled,
            onDownloadUrl = { url ->
                host?.onDownload(webView, url, webView.settings.userAgentString, null, null)
            }
        )
        webView.webChromeClient = SurfFountainWebChromeClient(
            listener = listener,
            fileChooserHandler = { callback, params ->
                host?.onShowFileChooser(callback, params) ?: false
            },
            customViewShower = { view, callback -> host?.onShowCustomView(view, callback) },
            customViewHider = { host?.onHideCustomView() }
        )
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            host?.onDownload(webView, url, userAgent, contentDisposition, mimeType)
        }
        live[tabId] = webView
        return webView
    }

    /**
     * Loads [url], preferring the HTTP cache when there is no network, so a
     * page visited before still opens on a plane or in a tunnel instead of
     * showing an error page.
     */
    fun load(webView: WebView, url: String) {
        applyCacheMode(webView)
        webView.loadUrl(url)
    }

    /** Call before anything that makes the WebView fetch a page (load, restoreState). */
    fun applyCacheMode(webView: WebView) {
        webView.settings.cacheMode = if (isOnline()) {
            WebSettings.LOAD_DEFAULT
        } else {
            WebSettings.LOAD_CACHE_ELSE_NETWORK
        }
    }

    private fun isOnline(): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Puts [tabId]'s WebView into [container] (or empties it when [tabId] is
     * null or has no WebView). Only the shown WebView runs; the others are
     * paused so background tabs do not burn battery or keep audio playing.
     */
    fun show(container: FrameLayout, tabId: String?, activityContext: Context) {
        val target = tabId?.let { live[it] }
        val current = if (container.childCount > 0) container.getChildAt(0) else null
        if (current !== target) {
            container.removeAllViews()
            if (target != null) {
                (target.parent as? ViewGroup)?.removeView(target)
                (target.context as? MutableContextWrapper)?.baseContext = activityContext
                container.addView(
                    target,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }
        shownTabId = if (target != null) tabId else null
        for (webView in live.values) {
            if (webView === target) webView.onResume() else webView.onPause()
        }
    }

    /** BrowserScreen left the screen: detach and hand the context back so no Activity is held. */
    fun release(container: FrameLayout) {
        container.removeAllViews()
        shownTabId = null
        for (webView in live.values) {
            (webView.context as? MutableContextWrapper)?.baseContext = appContext
            webView.onPause()
        }
    }

    fun pauseAll() {
        for (webView in live.values) webView.onPause()
    }

    fun resumeShown() {
        val id = shownTabId ?: return
        live[id]?.onResume()
    }

    /** Writes every live tab's state to [stateSink]. */
    fun saveAll() {
        for ((id, webView) in live) saveState(id, webView)
    }

    /** Destroys the WebViews of tabs that no longer exist. */
    fun retainOnly(tabIds: Set<String>) {
        val iterator = live.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in tabIds) {
                destroyView(entry.value)
                iterator.remove()
            }
        }
        appliedNavigation.keys.retainAll(tabIds)
    }

    /** Keeps at most [maxLive] WebViews, evicting the least recently used first. */
    fun trim(maxLive: Int, protectedTabId: String?) {
        if (live.size <= maxLive) return
        val iterator = live.entries.iterator()
        while (live.size > maxLive && iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key == protectedTabId) continue
            saveState(entry.key, entry.value)
            destroyView(entry.value)
            iterator.remove()
        }
    }

    /** The system is short on memory: keep only the tab on screen. */
    fun trimForMemory() {
        trim(1, shownTabId)
    }

    fun destroyAll() {
        for (webView in live.values) destroyView(webView)
        live.clear()
        appliedNavigation.clear()
        shownTabId = null
    }

    private fun saveState(tabId: String, webView: WebView) {
        // A WebView that never loaded anything has no state worth keeping.
        if (webView.url.isNullOrBlank()) return
        val bundle = Bundle()
        webView.saveState(bundle)
        stateSink?.invoke(tabId, bundle)
    }

    private fun destroyView(webView: WebView) {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.webChromeClient = null
        webView.destroy()
    }

    companion object {
        const val MAX_LIVE = 5
    }
}
