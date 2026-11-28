package com.surffountain.browser.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surffountain.browser.R
import com.surffountain.browser.browser.webview.BLANK_URL
import com.surffountain.browser.browser.webview.SurfFountainWebChromeClient
import com.surffountain.browser.browser.webview.SurfFountainWebViewClient
import com.surffountain.browser.browser.webview.canGoBackIgnoringBlank
import com.surffountain.browser.contentdownloader.AssetScanner
import com.surffountain.browser.contentdownloader.ContentDownloaderSheet
import com.surffountain.browser.contentdownloader.ContentScanState
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.downloads.DownloadStarter
import com.surffountain.browser.home.HomeScreen
import com.surffountain.browser.ui.components.ComingSoonDialog
import com.surffountain.browser.ui.components.SoonBadge

/**
 * Hosts exactly one live WebView for the whole browsing session, and it
 * stays mounted for BrowserScreen's entire lifetime — Home is drawn as an
 * opaque overlay ON TOP of it when the active tab is on
 * SettingsDataStore.HOME_SENTINEL, never swapped in by removing the WebView
 * from composition (that disposed the WebView and its history every time).
 *
 * Because that one WebView is shared by every tab, switching to a brand-new
 * tab must wipe it (see the LaunchedEffect below); otherwise the new tab
 * inherits the previous tab's back-stack and "Back" jumps into another tab's
 * page.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    onNavigateToBookmarks: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToPdlAi: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    viewModel: BrowserViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isActiveTabBookmarked.collectAsStateWithLifecycle()
    val shieldsEnabled by viewModel.shieldsEnabled.collectAsStateWithLifecycle()
    val totalBlockedCount by viewModel.totalBlockedCount.collectAsStateWithLifecycle()
    val activeTab = uiState.activeTab

    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    var boundTabId by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showShieldsPanel by remember { mutableStateOf(false) }
    var comingSoonFeature by remember { mutableStateOf<String?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var customView by remember { mutableStateOf<View?>(null) }
    var contentScan by remember { mutableStateOf<ContentScanState?>(null) }
    val customViewCallbackHolder = remember { arrayOfNulls<WebChromeClient.CustomViewCallback>(1) }
    val fileCallbackHolder = remember { arrayOfNulls<ValueCallback<Array<Uri>>>(1) }
    val context = LocalContext.current

    val isHome = activeTab == null || isHomeUrl(activeTab.url)

    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = fileCallbackHolder[0]
        fileCallbackHolder[0] = null
        callback?.onReceiveValue(
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        )
    }

    fun hideCustomView() {
        customViewCallbackHolder[0]?.onCustomViewHidden()
        customViewCallbackHolder[0] = null
        customView = null
    }

    fun goBackOrHome() {
        val wv = webViewRef.value
        if (wv != null && wv.canGoBackIgnoringBlank()) {
            wv.goBack()
        } else {
            viewModel.navigateActiveTabTo(SettingsDataStore.HOME_SENTINEL)
        }
    }

    // Immersive mode: Full Screen from the menu, or a page's own fullscreen
    // video. Hides the status AND navigation bars (swipe from the edge
    // shows them briefly) and always restores them when it ends.
    val immersive = isFullscreen || customView != null
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(immersive, activity) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (immersive) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val w = activity?.window
            if (w != null) {
                WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Back priority: page video fullscreen, tab switcher, Full Screen mode,
    // then the page's own history, falling through to "go to New Tab" once
    // the WebView has nothing left to go back to.
    BackHandler(
        enabled = customView != null || uiState.isTabSwitcherVisible || isFullscreen ||
            !isHome || activeTab?.canGoBack == true
    ) {
        when {
            customView != null -> hideCustomView()
            uiState.isTabSwitcherVisible -> viewModel.hideTabSwitcher()
            isFullscreen -> isFullscreen = false
            else -> goBackOrHome()
        }
    }

    // Tab-switch / explicit-navigation driver. Keyed on the active tab's id
    // AND its navigationRequestId (see Tab.kt) so this fires exactly when
    // it should: a real tab switch, a brand new tab, or an explicit
    // navigate-to-this-url call — never on the WebView's own progress/title
    // callbacks updating the same Tab object.
    LaunchedEffect(activeTab?.id, activeTab?.navigationRequestId) {
        val tab = activeTab ?: return@LaunchedEffect
        val wv = webViewRef.value ?: return@LaunchedEffect

        val previousId = boundTabId
        val tabSwitched = previousId != tab.id
        if (tabSwitched) {
            // Whatever the old tab was still loading must not report into the new one.
            wv.stopLoading()
            val previousTab = uiState.tabs.firstOrNull { it.id == previousId }
            val currentUrl = wv.url
            if (previousId != null && previousTab != null && !isHomeUrl(previousTab.url) &&
                !currentUrl.isNullOrBlank() && currentUrl != BLANK_URL
            ) {
                val bundle = Bundle()
                wv.saveState(bundle)
                viewModel.captureWebViewState(previousId, bundle)
            }
        }
        boundTabId = tab.id

        when {
            isHomeUrl(tab.url) -> {
                if (tabSwitched) {
                    // Wipe the shared WebView so the new tab has no inherited history.
                    wv.loadUrl(BLANK_URL)
                    viewModel.onNavigationStateChanged(false, false)
                } else {
                    wv.stopLoading()
                }
            }
            tab.webViewState != null -> {
                wv.restoreState(tab.webViewState)
                viewModel.onNavigationStateChanged(wv.canGoBackIgnoringBlank(), wv.canGoForward())
            }
            else -> wv.loadUrl(tab.url)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                if (!isFullscreen) {
                    // navigationBarsPadding keeps the toolbar clear of the nav bar;
                    // imePadding lifts it above the keyboard so the address field is
                    // visible while typing.
                    Box(modifier = Modifier.navigationBarsPadding().imePadding()) {
                        AddressBar(
                            displayUrl = activeTab?.url?.takeUnless { isHomeUrl(it) } ?: "",
                            isSecure = activeTab?.url?.startsWith("https://") == true,
                            isLoading = activeTab?.isLoading == true,
                            progress = activeTab?.progress ?: 0,
                            isBookmarked = isBookmarked,
                            canBookmark = !isHome,
                            tabCount = uiState.tabs.size,
                            shieldsEnabled = shieldsEnabled,
                            blockedCount = activeTab?.blockedCount ?: 0,
                            onSubmit = { input -> viewModel.submitAddressBarInput(input) },
                            onToggleBookmark = viewModel::toggleBookmarkForActiveTab,
                            onTabsClick = viewModel::showTabSwitcher,
                            onReloadOrStop = {
                                val wv = webViewRef.value
                                if (wv != null) {
                                    if (activeTab?.isLoading == true) {
                                        wv.stopLoading()
                                        viewModel.onLoadStopped()
                                    } else if (!isHome) {
                                        wv.reload()
                                    }
                                }
                            },
                            onMenuClick = { menuExpanded = true },
                            onShieldsClick = { showShieldsPanel = true }
                        )
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                IconButton(
                                    onClick = { menuExpanded = false; goBackOrHome() },
                                    enabled = !isHome || activeTab?.canGoBack == true
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                                }
                                IconButton(
                                    onClick = { menuExpanded = false; webViewRef.value?.goForward() },
                                    enabled = activeTab?.canGoForward == true
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.action_forward))
                                }
                                IconButton(
                                    onClick = { menuExpanded = false; viewModel.navigateActiveTabTo(SettingsDataStore.HOME_SENTINEL) },
                                    enabled = !isHome
                                ) {
                                    Icon(Icons.Filled.Home, contentDescription = stringResource(R.string.nav_home))
                                }
                                IconButton(
                                    onClick = { menuExpanded = false; webViewRef.value?.reload() },
                                    enabled = !isHome
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.action_reload))
                                }
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.tabs_new_tab)) },
                                onClick = { menuExpanded = false; viewModel.openNewTab() }
                            )
                            StubMenuItem(R.string.menu_new_private_tab) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_add_to_group) { menuExpanded = false; comingSoonFeature = it }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.nav_history)) },
                                onClick = { menuExpanded = false; onNavigateToHistory() }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.downloads_title)) },
                                onClick = { menuExpanded = false; onNavigateToDownloads() }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.nav_bookmarks)) },
                                onClick = { menuExpanded = false; onNavigateToBookmarks() }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_download_content)) },
                                enabled = !isHome,
                                onClick = {
                                    menuExpanded = false
                                    val wv = webViewRef.value
                                    if (wv != null) {
                                        contentScan = ContentScanState.Scanning
                                        AssetScanner.scan(wv) { result ->
                                            contentScan = if (result != null) {
                                                ContentScanState.Ready(result)
                                            } else {
                                                ContentScanState.Failed
                                            }
                                        }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_ask_ai)) },
                                onClick = { menuExpanded = false; onNavigateToPdlAi() }
                            )
                            StubMenuItem(R.string.menu_summarize) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_translate) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_recent_tabs) { menuExpanded = false; comingSoonFeature = it }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_share)) },
                                enabled = !isHome,
                                onClick = {
                                    menuExpanded = false
                                    activeTab?.let { shareText(context, it.url, it.title) }
                                }
                            )
                            StubMenuItem(R.string.menu_add_to) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_zoom_level) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_desktop_layout) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_open_in_app) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_find_in_page) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_save_as_pdf) { menuExpanded = false; comingSoonFeature = it }
                            StubMenuItem(R.string.menu_take_snapshot) { menuExpanded = false; comingSoonFeature = it }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_full_screen)) },
                                onClick = { menuExpanded = false; isFullscreen = true }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.nav_settings)) },
                                onClick = { menuExpanded = false; onNavigateToSettings() }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_set_as_default)) },
                                onClick = { menuExpanded = false; openDefaultAppsSettings(context) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { factoryContext ->
                        WebView(factoryContext).also { webView ->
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
                                listener = viewModel,
                                isShieldsEnabled = { viewModel.shieldsEnabled.value },
                                onDownloadUrl = { url ->
                                    handleDownload(
                                        context = factoryContext,
                                        webView = webView,
                                        url = url,
                                        userAgent = webView.settings.userAgentString,
                                        contentDisposition = null,
                                        mimeType = null,
                                        viewModel = viewModel
                                    )
                                }
                            )
                            webView.webChromeClient = SurfFountainWebChromeClient(
                                listener = viewModel,
                                fileChooserHandler = { callback, params ->
                                    fileCallbackHolder[0]?.onReceiveValue(null)
                                    fileCallbackHolder[0] = callback
                                    try {
                                        fileChooserLauncher.launch(params.createIntent())
                                        true
                                    } catch (_: Exception) {
                                        fileCallbackHolder[0] = null
                                        callback.onReceiveValue(null)
                                        false
                                    }
                                },
                                customViewShower = { view, callback ->
                                    customViewCallbackHolder[0]?.onCustomViewHidden()
                                    customViewCallbackHolder[0] = callback
                                    customView = view
                                },
                                customViewHider = { hideCustomView() }
                            )
                            webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                handleDownload(
                                    context = factoryContext,
                                    webView = webView,
                                    url = url,
                                    userAgent = userAgent,
                                    contentDisposition = contentDisposition,
                                    mimeType = mimeType,
                                    viewModel = viewModel
                                )
                            }
                            webViewRef.value = webView
                        }
                    }
                )

                if (isHome) {
                    HomeScreen(
                        totalBlockedCount = totalBlockedCount,
                        onSubmitQuery = { query -> viewModel.submitAddressBarInput(query) },
                        onOpenPdlAi = onNavigateToPdlAi
                    )
                }

                if (uiState.isTabSwitcherVisible) {
                    TabSwitcherScreen(
                        tabs = uiState.tabs,
                        activeTabId = uiState.activeTabId,
                        onSelectTab = viewModel::switchToTab,
                        onCloseTab = viewModel::closeTab,
                        onNewTab = { viewModel.openNewTab() },
                        onDismiss = viewModel::hideTabSwitcher
                    )
                }
            }
        }

        customView?.let { view ->
            AndroidView(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                factory = { view }
            )
        }
    }

    if (showShieldsPanel) {
        val siteHost = activeTab?.url
            ?.takeUnless { isHomeUrl(it) }
            ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            .orEmpty()
        ShieldsPanel(
            siteHost = siteHost,
            shieldsEnabled = shieldsEnabled,
            blockedCount = activeTab?.blockedCount ?: 0,
            onToggle = viewModel::setShieldsEnabled,
            onDismiss = { showShieldsPanel = false }
        )
    }

    comingSoonFeature?.let { feature ->
        ComingSoonDialog(featureName = feature, onDismiss = { comingSoonFeature = null })
    }

    contentScan?.let { scanState ->
        ContentDownloaderSheet(
            state = scanState,
            onDismiss = { contentScan = null },
            onDownload = { assets ->
                val webView = webViewRef.value
                val userAgent = webView?.settings?.userAgentString
                val referer = webView?.url ?: activeTab?.url
                var started = 0
                var firstError: String? = null
                assets.forEach { asset ->
                    startDownload(context, viewModel, asset.url, userAgent, null, null, referer)
                        .onSuccess { started++ }
                        .onFailure { if (firstError == null) firstError = it.message }
                }
                if (started > 0) {
                    toast(context, R.string.cd_started, started)
                } else {
                    toast(context, R.string.download_failed_toast, firstError ?: "unknown error")
                }
                contentScan = null
            },
            onShareLinks = { assets ->
                shareText(context, assets.joinToString("\n") { it.url }, null)
            },
            onOpen = { asset ->
                viewModel.openNewTab(asset.url)
                contentScan = null
            },
            onCopy = { asset ->
                copyToClipboard(context, asset.url)
                toast(context, R.string.cd_copied)
            }
        )
    }
}

@Composable
private fun StubMenuItem(@StringRes labelRes: Int, onClick: (String) -> Unit) {
    val label = stringResource(labelRes)
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = { SoonBadge() },
        onClick = { onClick(label) }
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Common path for both download-detection routes (proactive extension
 * sniffing in shouldOverrideUrlLoading, and the setDownloadListener
 * fallback for extensionless URLs). stopLoading() is the fix for the
 * black-screen/reload-loop bug: without it the WebView is left partway
 * through navigating to a URL that was never actually a page.
 */
private fun handleDownload(
    context: Context,
    webView: WebView,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?,
    viewModel: BrowserViewModel
) {
    webView.stopLoading()
    viewModel.onDownloadDetected()
    startDownload(context, viewModel, url, userAgent, contentDisposition, mimeType, webView.url)
        .onSuccess { fileName -> toast(context, R.string.download_started_toast, fileName) }
        .onFailure { error -> toast(context, R.string.download_failed_toast, error.message ?: "unknown error") }
}

/** Enqueues one download and records it; returns the file name, or the
 *  failure so the caller decides how to tell the user. */
private fun startDownload(
    context: Context,
    viewModel: BrowserViewModel,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?,
    referer: String?
): Result<String> {
    val enqueued = DownloadStarter.enqueue(context, url, userAgent, contentDisposition, mimeType, referer)
    enqueued.onSuccess { (systemId, fileName) ->
        viewModel.recordDownload(systemId, url, fileName, mimeType)
    }
    return enqueued.map { it.second }
}

private fun toast(context: Context, @StringRes message: Int, vararg args: Any) {
    Toast.makeText(context, context.getString(message, *args), Toast.LENGTH_LONG).show()
}

private fun shareText(context: Context, text: String, subject: String?) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        if (!subject.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
    }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("URL", text))
}

private fun openDefaultAppsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
