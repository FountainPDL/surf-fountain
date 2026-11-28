package com.surffountain.browser.browser.webview

import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView

/**
 * Title / favicon / progress go to the [WebViewEventListener]. File upload
 * (<input type="file">) and fullscreen video need an Activity to host them,
 * so those two are handed to BrowserScreen through the handler lambdas below
 * instead of being handled here.
 */
class SurfFountainWebChromeClient(
    private val listener: WebViewEventListener,
    private val fileChooserHandler: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean,
    private val customViewShower: (View, WebChromeClient.CustomViewCallback) -> Unit,
    private val customViewHider: () -> Unit
) : WebChromeClient() {

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        listener.onProgressChanged(newProgress)
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        title?.let(listener::onReceivedTitle)
    }

    override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
        super.onReceivedIcon(view, icon)
        listener.onReceivedIcon(icon)
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        if (filePathCallback == null || fileChooserParams == null) return false
        return fileChooserHandler(filePathCallback, fileChooserParams)
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view == null || callback == null) return
        customViewShower(view, callback)
    }

    override fun onHideCustomView() {
        customViewHider()
    }
}
