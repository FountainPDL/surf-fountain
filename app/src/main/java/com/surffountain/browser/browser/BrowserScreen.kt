package com.surffountain.browser.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surffountain.browser.R
import com.surffountain.browser.browser.webview.WebViewPool
import com.surffountain.browser.browser.webview.canGoBackIgnoringBlank
import com.surffountain.browser.contentdownloader.AssetScanner
import com.surffountain.browser.contentdownloader.ContentDownloaderSheet
import com.surffountain.browser.contentdownloader.ContentScanState
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.downloads.DownloadConfirmDialog
import com.surffountain.browser.downloads.DownloadOptions
import com.surffountain.browser.downloads.DownloadStarter
import com.surffountain.browser.home.HomeScreen
import com.surffountain.browser.ui.components.ComingSoonDialog
import com.surffountain.browser.ui.motion.SfMotion

/**
 * Shows the active tab's WebView, which lives in [WebViewPool] — NOT in this
 * composable. That is deliberate: leaving this screen (Settings, History,
 * Downloads, ...) removes it from composition, and a WebView owned by it
 * would be destroyed along with its page and history. The pool keeps one
 * WebView per tab alive, and this screen only decides which one is shown.
 *
 * Home is drawn as an overlay when the active tab is on
 * SettingsDataStore.HOME_SENTINEL; in that state no WebView is attached at
 * all, so nothing underneath can receive touches.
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
    onNavigateToHomeCustomize: () -> Unit,
    viewModel: BrowserViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isActiveTabBookmarked.collectAsStateWithLifecycle()
    val shieldsEnabled by viewModel.shieldsEnabled.collectAsStateWithLifecycle()
    val totalBlockedCount by viewModel.totalBlockedCount.collectAsStateWithLifecycle()
    val activeTab = uiState.activeTab
    val pool = viewModel.webViewPool
    val context = LocalContext.current

    var container by remember { mutableStateOf<FrameLayout?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showShieldsPanel by remember { mutableStateOf(false) }
    var comingSoonFeature by remember { mutableStateOf<String?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var customView by remember { mutableStateOf<View?>(null) }
    var contentScan by remember { mutableStateOf<ContentScanState?>(null) }
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    val customViewCallbackHolder = remember { arrayOfNulls<WebChromeClient.CustomViewCallback>(1) }
    val fileCallbackHolder = remember { arrayOfNulls<ValueCallback<Array<Uri>>>(1) }

    val isHome = activeTab == null || isHomeUrl(activeTab.url)

    fun activeWebView(): WebView? = activeTab?.id?.let { pool.peek(it) }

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
        val webView = activeWebView()
        if (webView != null && webView.canGoBackIgnoringBlank()) {
            webView.goBack()
        } else {
            viewModel.navigateActiveTabTo(SettingsDataStore.HOME_SENTINEL)
        }
    }

    // The pool talks to the UI through this while the screen is visible.
    DisposableEffect(pool, context) {
        pool.host = object : WebViewPool.Host {
            override fun onShowFileChooser(
                callback: ValueCallback<Array<Uri>>,
                params: WebChromeClient.FileChooserParams
            ): Boolean {
                fileCallbackHolder[0]?.onReceiveValue(null)
                fileCallbackHolder[0] = callback
                return try {
                    fileChooserLauncher.launch(params.createIntent())
                    true
                } catch (_: Exception) {
                    fileCallbackHolder[0] = null
                    callback.onReceiveValue(null)
                    false
                }
            }

            override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
                customViewCallbackHolder[0]?.onCustomViewHidden()
                customViewCallbackHolder[0] = callback
                customView = view
            }

            override fun onHideCustomView() {
                hideCustomView()
            }

            override fun onDownload(
                webView: WebView,
                url: String,
                userAgent: String?,
                contentDisposition: String?,
                mimeType: String?
            ) {
                handleDownload(context, webView, url, userAgent, contentDisposition, mimeType, viewModel) {
                    pendingDownload = it
                }
            }
        }
        onDispose {
            pool.host = null
            customViewCallbackHolder[0]?.onCustomViewHidden()
            customViewCallbackHolder[0] = null
        }
    }

    // Pause WebViews (timers, media) while the app is in the background, and
    // snapshot every tab so it can be rebuilt after Android kills the process.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { pool.pauseAll() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { pool.resumeShown() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { pool.saveAll() }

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

    // Back priority: menu, page video fullscreen, tab switcher, Full Screen
    // mode, then the page's own history, falling through to "go to New Tab"
    // once the WebView has nothing left to go back to.
    BackHandler(
        enabled = menuExpanded || customView != null || uiState.isTabSwitcherVisible || isFullscreen ||
            !isHome || activeTab?.canGoBack == true
    ) {
        when {
            menuExpanded -> menuExpanded = false
            customView != null -> hideCustomView()
            uiState.isTabSwitcherVisible -> viewModel.hideTabSwitcher()
            isFullscreen -> isFullscreen = false
            else -> goBackOrHome()
        }
    }

    // Decides which WebView is on screen and whether to load anything.
    // Keyed on the active tab's id and its navigationRequestId so it runs on
    // a real tab switch, a new tab, an explicit navigation, or the screen
    // coming back — never on the page's own progress/title updates.
    LaunchedEffect(activeTab?.id, activeTab?.navigationRequestId, container) {
        val frame = container ?: return@LaunchedEffect
        val tab = activeTab ?: return@LaunchedEffect
        val explicit = pool.consumeNavigation(tab.id, tab.navigationRequestId)

        if (isHomeUrl(tab.url)) {
            // Home overlay: no WebView attached, so nothing can receive touches under it.
            if (explicit) pool.peek(tab.id)?.stopLoading()
            pool.show(frame, null, context)
            return@LaunchedEffect
        }

        var webView = pool.peek(tab.id)
        val isNew = webView == null
        if (webView == null) {
            webView = pool.create(tab.id, viewModel.listenerFor(tab.id)) { viewModel.shieldsEnabled.value }
        }
        pool.show(frame, tab.id, context)

        if (isNew) {
            // Rebuild from saved state (scroll, history, forms) when there is
            // one, otherwise just load the URL.
            val saved = tab.webViewState
            pool.applyCacheMode(webView)
            if (saved == null || webView.restoreState(saved) == null) {
                pool.load(webView, tab.url)
            }
        } else if (explicit) {
            pool.load(webView, tab.url)
        }
        pool.trim(WebViewPool.MAX_LIVE, tab.id)
        viewModel.onNavigationStateChanged(tab.id, webView.canGoBackIgnoringBlank(), webView.canGoForward())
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
                                val webView = activeWebView()
                                if (webView != null) {
                                    if (activeTab?.isLoading == true) {
                                        webView.stopLoading()
                                        viewModel.onLoadStopped()
                                    } else if (!isHome) {
                                        webView.reload()
                                    }
                                }
                            },
                            onMenuClick = { menuExpanded = true },
                            onShieldsClick = { showShieldsPanel = true }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { factoryContext -> FrameLayout(factoryContext).also { container = it } },
                    onRelease = { frame ->
                        pool.release(frame)
                        container = null
                    }
                )

                AnimatedVisibility(
                    visible = isHome,
                    enter = fadeIn(tween(SfMotion.FADE_IN_MS)),
                    exit = fadeOut(tween(SfMotion.FADE_OUT_MS))
                ) {
                    HomeScreen(
                        totalBlockedCount = totalBlockedCount,
                        onSubmitQuery = { query -> viewModel.submitAddressBarInput(query) },
                        onOpenPdlAi = onNavigateToPdlAi,
                        onCustomize = onNavigateToHomeCustomize,
                        onOpenBookmarks = onNavigateToBookmarks,
                        onOpenHistory = onNavigateToHistory,
                        onOpenDownloads = onNavigateToDownloads,
                        onOpenSettings = onNavigateToSettings
                    )
                }

                AnimatedVisibility(
                    visible = uiState.isTabSwitcherVisible,
                    enter = fadeIn(tween(160)) + scaleIn(
                        animationSpec = tween(240, easing = SfMotion.Emphasized),
                        initialScale = 0.94f
                    ),
                    exit = fadeOut(tween(120)) + scaleOut(
                        animationSpec = tween(160),
                        targetScale = 0.96f
                    )
                ) {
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

    if (menuExpanded) {
        val soonAction: (String) -> Unit = { name ->
            menuExpanded = false
            comingSoonFeature = name
        }
        val entries = listOf(
            MenuEntry(
                label = stringResource(R.string.action_back),
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                enabled = !isHome || activeTab?.canGoBack == true,
                onClick = { menuExpanded = false; goBackOrHome() }
            ),
            MenuEntry(
                label = stringResource(R.string.action_forward),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                enabled = activeTab?.canGoForward == true,
                onClick = { menuExpanded = false; activeWebView()?.goForward() }
            ),
            MenuEntry(
                label = stringResource(R.string.nav_home),
                icon = Icons.Filled.Home,
                enabled = !isHome,
                onClick = { menuExpanded = false; viewModel.navigateActiveTabTo(SettingsDataStore.HOME_SENTINEL) }
            ),
            MenuEntry(
                label = stringResource(R.string.action_reload),
                icon = Icons.Filled.Refresh,
                enabled = !isHome,
                onClick = { menuExpanded = false; activeWebView()?.reload() }
            ),
            MenuEntry(
                label = stringResource(R.string.tabs_new_tab),
                icon = Icons.Filled.Add,
                onClick = { menuExpanded = false; viewModel.openNewTab() }
            ),
            soonEntry(stringResource(R.string.menu_new_private_tab), Icons.Filled.Lock, soonAction),
            soonEntry(stringResource(R.string.menu_add_to_group), Icons.AutoMirrored.Filled.List, soonAction),
            soonEntry(stringResource(R.string.menu_recent_tabs), Icons.Filled.DateRange, soonAction),
            MenuEntry(
                label = stringResource(R.string.nav_history),
                icon = Icons.Filled.DateRange,
                onClick = { menuExpanded = false; onNavigateToHistory() }
            ),
            MenuEntry(
                label = stringResource(R.string.downloads_title),
                icon = Icons.Filled.KeyboardArrowDown,
                onClick = { menuExpanded = false; onNavigateToDownloads() }
            ),
            MenuEntry(
                label = stringResource(R.string.nav_bookmarks),
                icon = Icons.Filled.Star,
                onClick = { menuExpanded = false; onNavigateToBookmarks() }
            ),
            MenuEntry(
                label = stringResource(R.string.menu_download_content),
                icon = Icons.Filled.Search,
                enabled = !isHome,
                onClick = {
                    menuExpanded = false
                    val webView = activeWebView()
                    if (webView != null) {
                        contentScan = ContentScanState.Scanning
                        AssetScanner.scan(webView) { result ->
                            contentScan = if (result != null) {
                                ContentScanState.Ready(result)
                            } else {
                                ContentScanState.Failed
                            }
                        }
                    }
                }
            ),
            MenuEntry(
                label = stringResource(R.string.menu_ask_ai),
                icon = Icons.Filled.Face,
                onClick = { menuExpanded = false; onNavigateToPdlAi() }
            ),
            soonEntry(stringResource(R.string.menu_summarize), Icons.Filled.Edit, soonAction),
            soonEntry(stringResource(R.string.menu_translate), Icons.Filled.Info, soonAction),
            MenuEntry(
                label = stringResource(R.string.menu_share),
                icon = Icons.Filled.Share,
                enabled = !isHome,
                onClick = {
                    menuExpanded = false
                    activeTab?.let { shareText(context, it.url, it.title) }
                }
            ),
            MenuEntry(
                label = stringResource(R.string.menu_add_to_home),
                icon = Icons.Filled.Add,
                enabled = !isHome,
                onClick = {
                    menuExpanded = false
                    activeTab?.let {
                        viewModel.addHomeShortcut(it.url, it.title)
                        toast(context, R.string.home_shortcut_added)
                    }
                }
            ),
            soonEntry(stringResource(R.string.menu_zoom_level), Icons.Filled.Search, soonAction),
            soonEntry(stringResource(R.string.menu_desktop_layout), Icons.Filled.Build, soonAction),
            soonEntry(stringResource(R.string.menu_open_in_app), Icons.AutoMirrored.Filled.ExitToApp, soonAction),
            soonEntry(stringResource(R.string.menu_find_in_page), Icons.Filled.Search, soonAction),
            soonEntry(stringResource(R.string.menu_save_as_pdf), Icons.Filled.Create, soonAction),
            soonEntry(stringResource(R.string.menu_take_snapshot), Icons.Filled.Check, soonAction),
            MenuEntry(
                label = stringResource(R.string.menu_full_screen),
                icon = Icons.Filled.KeyboardArrowUp,
                onClick = { menuExpanded = false; isFullscreen = true }
            ),
            MenuEntry(
                label = stringResource(R.string.nav_settings),
                icon = Icons.Filled.Settings,
                onClick = { menuExpanded = false; onNavigateToSettings() }
            ),
            MenuEntry(
                label = stringResource(R.string.menu_set_as_default),
                icon = Icons.Filled.CheckCircle,
                onClick = { menuExpanded = false; openDefaultAppsSettings(context) }
            )
        )
        BrowserMenuSheet(entries = entries, onDismiss = { menuExpanded = false })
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

    // Only shown when "Ask before downloading" is on in Downloads settings.
    pendingDownload?.let { pending ->
        DownloadConfirmDialog(
            url = pending.url,
            suggestedName = pending.suggestedName,
            onConfirm = { name ->
                beginDownload(context, viewModel, pending, name)
                pendingDownload = null
            },
            onDismiss = { pendingDownload = null }
        )
    }

    contentScan?.let { scanState ->
        ContentDownloaderSheet(
            state = scanState,
            onDismiss = { contentScan = null },
            onDownload = { assets ->
                val webView = activeWebView()
                val userAgent = webView?.settings?.userAgentString
                val referer = webView?.url ?: activeTab?.url
                var started = 0
                var firstError: String? = null
                assets.forEach { asset ->
                    startDownload(
                        context, viewModel, asset.url, userAgent, null, null, referer,
                        viewModel.downloadOptions.value, null
                    )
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

private fun soonEntry(label: String, icon: ImageVector, onSoon: (String) -> Unit): MenuEntry =
    MenuEntry(label = label, icon = icon, soon = true, onClick = { onSoon(label) })

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** A download waiting for the user to confirm its name (see "Ask before downloading"). */
private data class PendingDownload(
    val url: String,
    val userAgent: String?,
    val contentDisposition: String?,
    val mimeType: String?,
    val referer: String?,
    val suggestedName: String
)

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
    viewModel: BrowserViewModel,
    onAsk: (PendingDownload) -> Unit
) {
    webView.stopLoading()
    viewModel.onDownloadDetected()
    val pending = PendingDownload(
        url = url,
        userAgent = userAgent,
        contentDisposition = contentDisposition,
        mimeType = mimeType,
        referer = webView.url,
        suggestedName = DownloadStarter.suggestedFileName(url, contentDisposition, mimeType)
    )
    if (viewModel.downloadOptions.value.askBeforeDownload) {
        onAsk(pending)
    } else {
        beginDownload(context, viewModel, pending, null)
    }
}

private fun beginDownload(
    context: Context,
    viewModel: BrowserViewModel,
    pending: PendingDownload,
    fileNameOverride: String?
) {
    startDownload(
        context, viewModel, pending.url, pending.userAgent, pending.contentDisposition,
        pending.mimeType, pending.referer, viewModel.downloadOptions.value, fileNameOverride
    )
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
    referer: String?,
    options: DownloadOptions,
    fileNameOverride: String?
): Result<String> {
    val enqueued = DownloadStarter.enqueue(
        context, url, userAgent, contentDisposition, mimeType, referer, options, fileNameOverride
    )
    enqueued.onSuccess { (systemId, fileName) ->
        viewModel.recordDownload(systemId, url, fileName, mimeType, referer)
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
    val intent = Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
