package com.surffountain.browser.browser.webview

import android.webkit.WebView

/** The blank page used to wipe a reused WebView when a fresh New Tab is shown. */
const val BLANK_URL = "about:blank"

/**
 * Back-availability that ignores the internal about:blank entry. When a
 * brand-new tab is shown the shared WebView is loaded with about:blank and
 * its history cleared, but that blank page remains as entry 0 under whatever
 * the user opens next. Stepping "back" onto it would show an empty page while
 * the tab still claims to be on the real URL, so it never counts as history.
 */
fun WebView.canGoBackIgnoringBlank(): Boolean {
    val list = copyBackForwardList()
    val index = list.currentIndex
    if (index <= 0) return false
    if (index == 1) return list.getItemAtIndex(0).url != BLANK_URL
    return true
}
