package com.surffountain.browser.browser

import android.graphics.Bitmap
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.surffountain.browser.browser.model.Tab
import com.surffountain.browser.browser.webview.BLANK_URL
import com.surffountain.browser.browser.webview.TabStateStore
import com.surffountain.browser.browser.webview.WebViewEventListener
import com.surffountain.browser.browser.webview.WebViewPool
import com.surffountain.browser.data.cache.FaviconCache
import com.surffountain.browser.data.local.entity.TabEntity
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.data.repository.BookmarkRepository
import com.surffountain.browser.data.repository.DownloadRepository
import com.surffountain.browser.data.repository.HistoryRepository
import com.surffountain.browser.data.repository.TabRepository
import com.surffountain.browser.downloads.DownloadOptions
import com.surffountain.browser.home.HomeShortcut
import com.surffountain.browser.utils.UrlUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

data class BrowserUiState(
    val tabs: List<Tab> = emptyList(),
    val activeTabId: String? = null,
    val isTabSwitcherVisible: Boolean = false
) {
    val activeTab: Tab? get() = tabs.firstOrNull { it.id == activeTabId }
}

/** True for the native New Tab page (the Home sentinel) or an empty tab. */
fun isHomeUrl(url: String): Boolean = url.isBlank() || url == SettingsDataStore.HOME_SENTINEL

/**
 * Owns tab state. Every tab has its own WebView (held by [webViewPool], not
 * by this class), and each WebView reports to its OWN tab through
 * [listenerFor], so a page still loading in a background tab can never
 * overwrite whichever tab is on screen.
 *
 * A tab's saved WebView state ([Tab.webViewState]) is only used to rebuild a
 * WebView that no longer exists: after it was evicted to save memory, or
 * after the app process was killed. It is mirrored to disk by
 * [TabStateStore] so it survives the latter.
 */
@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val tabRepository: TabRepository,
    private val historyRepository: HistoryRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val downloadRepository: DownloadRepository,
    private val settingsDataStore: SettingsDataStore,
    private val tabStateStore: TabStateStore,
    private val faviconCache: FaviconCache,
    /** One live WebView per tab; see WebViewPool. Exposed for BrowserScreen. */
    val webViewPool: WebViewPool
) : ViewModel() {

    private val _tabs = MutableStateFlow<List<Tab>>(emptyList())
    private val _activeTabId = MutableStateFlow<String?>(null)
    private val _isTabSwitcherVisible = MutableStateFlow(false)
    private val lastRecordedHistoryUrl = mutableMapOf<String, String>()
    private val initJob: Job

    val uiState: StateFlow<BrowserUiState> = combine(
        _tabs, _activeTabId, _isTabSwitcherVisible
    ) { tabs, activeId, switcherVisible ->
        BrowserUiState(tabs, activeId, switcherVisible)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    val isActiveTabBookmarked: StateFlow<Boolean> = combine(_activeTabId, _tabs) { id, tabs ->
        tabs.firstOrNull { it.id == id }?.url
    }.flatMapLatest { url ->
        if (url.isNullOrBlank() || isHomeUrl(url)) flowOf(false) else bookmarkRepository.observeIsBookmarked(url)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val searchTemplate: StateFlow<String> = settingsDataStore.searchTemplate.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsDataStore.DEFAULT_SEARCH_TEMPLATE
    )

    val shieldsEnabled: StateFlow<Boolean> = settingsDataStore.shieldsEnabled.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), true
    )

    fun setShieldsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setShieldsEnabled(enabled) }
    }

    /** The Downloads settings, always current (Eagerly, so reading .value never returns a stale default). */
    val downloadOptions: StateFlow<DownloadOptions> = settingsDataStore.downloadOptions.stateIn(
        viewModelScope, SharingStarted.Eagerly, DownloadOptions()
    )

    /** Pins the current page to the New Tab page (menu: Add to Home). A page already pinned is ignored. */
    fun addHomeShortcut(url: String, title: String) {
        if (isHomeUrl(url)) return
        viewModelScope.launch {
            val current = settingsDataStore.homeSettings.first().shortcuts
            if (current.any { it.url == url }) return@launch
            settingsDataStore.setHomeShortcuts(
                current + HomeShortcut(UUID.randomUUID().toString(), title.ifBlank { url }, url)
            )
        }
    }

    fun recordDownload(systemDownloadId: Long, url: String, fileName: String, mimeType: String?, referrer: String? = null) {
        viewModelScope.launch {
            downloadRepository.recordNewDownload(systemDownloadId, url, fileName, mimeType, referrer)
        }
    }

    /** Persisted all-time total, plus whatever every open tab has blocked on
     *  its current page and has not been flushed yet (see
     *  flushBlockedCountToTotal). Summed over ALL tabs, not just the active
     *  one, so switching tabs never makes the counter lose blocks. */
    val totalBlockedCount: StateFlow<Long> = combine(
        settingsDataStore.totalBlockedCount,
        _tabs
    ) { persisted, tabs ->
        persisted + tabs.sumOf { it.blockedCount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    init {
        webViewPool.stateSink = { tabId, state -> captureWebViewState(tabId, state) }
        initJob = viewModelScope.launch { restoreSession() }
        // Remember which tab was on screen so the next cold start can decide
        // whether to reuse it (it was the blank Home page) or open a new one.
        viewModelScope.launch {
            _activeTabId.filterNotNull().collect { settingsDataStore.setLastActiveTabId(it) }
        }
    }

    /**
     * Cold-start rule: if the tab that was on screen last time is still the
     * blank Home page, reuse it; otherwise open a fresh New Tab. Any other
     * leftover blank Home tabs are discarded, so tabs no longer pile up by
     * one on every launch (the old code opened a new tab each time and
     * persisted it). Real pages stay in the tab switcher.
     */
    private suspend fun restoreSession() {
        val saved = tabRepository.getSavedTabs()
        val lastActiveId = settingsDataStore.lastActiveTabId.first()
        val restored = saved.map { entity ->
            val host = hostOf(entity.url)
            Tab(
                id = entity.id,
                url = entity.url,
                title = entity.title,
                isPrivate = entity.isPrivate,
                favicon = faviconCache.loadCached(host),
                webViewState = if (isHomeUrl(entity.url)) null else withContext(Dispatchers.IO) {
                    tabStateStore.load(entity.id)
                }
            )
        }
        val reusable = restored.firstOrNull { it.id == lastActiveId && isHomeUrl(it.url) }
        restored
            .filter { isHomeUrl(it.url) && it.id != reusable?.id }
            .forEach { tabRepository.deleteTab(it.id) }
        _tabs.value = restored.filterNot { isHomeUrl(it.url) } + listOfNotNull(reusable)
        withContext(Dispatchers.IO) { tabStateStore.prune(_tabs.value.map { it.id }.toSet()) }
        if (reusable != null) {
            _activeTabId.value = reusable.id
            persistTabs()
        } else {
            createTab(url = null, private = false)
        }
    }

    private suspend fun createTab(url: String?, private: Boolean) {
        val targetUrl = url ?: settingsDataStore.homePageUrl.first()
        val tab = Tab(
            id = UUID.randomUUID().toString(),
            url = targetUrl,
            isPrivate = private,
            navigationRequestId = 1
        )
        _tabs.update { it + tab }
        _activeTabId.value = tab.id
        _isTabSwitcherVisible.value = false
        persistTabs()
    }

    fun openNewTab(url: String? = null, private: Boolean = false) {
        viewModelScope.launch { createTab(url, private) }
    }

    /** A link opened from another app (ACTION_VIEW). Waits for session
     *  restore to finish first so the new tab is not clobbered by it. */
    fun openExternalUrl(url: String) {
        viewModelScope.launch {
            initJob.join()
            createTab(url, private = false)
        }
    }

    fun closeTab(tabId: String) {
        flushBlockedCountToTotal(tabId)
        lastRecordedHistoryUrl.remove(tabId)
        val remaining = _tabs.value.filterNot { it.id == tabId }
        _tabs.value = remaining
        if (_activeTabId.value == tabId) {
            _activeTabId.value = remaining.lastOrNull()?.id
        }
        webViewPool.retainOnly(remaining.map { it.id }.toSet())
        viewModelScope.launch {
            withContext(Dispatchers.IO) { tabStateStore.delete(tabId) }
            tabRepository.deleteTab(tabId)
            if (remaining.isEmpty()) createTab(url = null, private = false)
        }
    }

    fun switchToTab(tabId: String) {
        if (_tabs.value.none { it.id == tabId }) return
        _activeTabId.value = tabId
        _isTabSwitcherVisible.value = false
    }

    fun showTabSwitcher() {
        _isTabSwitcherVisible.value = true
    }

    fun hideTabSwitcher() {
        _isTabSwitcherVisible.value = false
    }

    fun captureWebViewState(tabId: String, state: Bundle) {
        if (_tabs.value.none { it.id == tabId }) return
        updateTab(tabId) { it.copy(webViewState = state) }
        viewModelScope.launch(Dispatchers.IO) { tabStateStore.save(tabId, state) }
    }

    fun navigateActiveTabTo(url: String) {
        val id = _activeTabId.value ?: return
        // Dropping the stale saved state + bumping navigationRequestId is
        // what tells BrowserScreen's effect to loadUrl() instead of either
        // restoreState()-ing stale history or silently no-op'ing. Clearing
        // the title specifically for the Home sentinel keeps the tab
        // switcher's "New tab" fallback from showing a stale title.
        val clearedTitle = url == SettingsDataStore.HOME_SENTINEL
        updateTab(id) {
            it.copy(
                url = url,
                title = if (clearedTitle) "" else it.title,
                webViewState = null,
                navigationRequestId = it.navigationRequestId + 1
            )
        }
    }

    /** Address bar / Home search box entry point: figures out whether
     *  [input] is a URL or a search query and navigates the active tab. */
    fun submitAddressBarInput(input: String) {
        val resolved = UrlUtils.resolveInput(input, searchTemplate.value)
        if (resolved.isNotBlank()) navigateActiveTabTo(resolved)
    }

    fun toggleBookmarkForActiveTab() {
        val tab = uiState.value.activeTab ?: return
        if (isHomeUrl(tab.url)) return
        viewModelScope.launch {
            bookmarkRepository.toggleBookmark(
                url = tab.url,
                title = tab.title.ifBlank { tab.url },
                currentlyBookmarked = isActiveTabBookmarked.value
            )
        }
    }

    // ---- WebView events, one listener per tab ------------------------------

    /** The listener a tab's WebView reports to. Bound to [tabId] for life. */
    fun listenerFor(tabId: String): WebViewEventListener = object : WebViewEventListener {
        override fun onPageStarted(url: String) = pageStarted(tabId, url)
        override fun onPageFinished(url: String, title: String?) = pageFinished(tabId, url, title)
        override fun onProgressChanged(progress: Int) = progressChanged(tabId, progress)
        override fun onReceivedTitle(title: String) = updateTab(tabId) { it.copy(title = title) }
        override fun onReceivedIcon(icon: Bitmap?) = receivedIcon(tabId, icon)
        override fun onRequestBlocked(host: String) = requestBlocked(tabId)
        override fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean) =
            this@BrowserViewModel.onNavigationStateChanged(tabId, canGoBack, canGoForward)
    }

    private fun pageStarted(tabId: String, url: String) {
        if (url == BLANK_URL) return
        flushBlockedCountToTotal(tabId)
        pendingBlocked[tabId]?.set(0)
        val icon = faviconCache.peek(hostOf(url))
        updateTab(tabId) {
            it.copy(
                url = url,
                isLoading = true,
                progress = 0,
                blockedCount = 0,
                favicon = icon ?: it.favicon
            )
        }
    }

    private fun pageFinished(tabId: String, url: String, title: String?) {
        if (url == BLANK_URL) return
        updateTab(tabId) { it.copy(url = url, isLoading = false, progress = 100, title = title ?: it.title) }
        persistTabs()
        // Pages that never announce an icon (or whose icon was not captured) still get one,
        // fetched from the site itself; it also fills the bookmark, history and shortcut lists.
        val iconHost = hostOf(url)
        if (iconHost.isNotBlank() && _tabs.value.firstOrNull { it.id == tabId }?.favicon == null) {
            viewModelScope.launch {
                faviconCache.load(iconHost)?.let { icon -> updateTab(tabId) { it.copy(favicon = icon) } }
            }
        }
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        // WebViewClient.onPageFinished genuinely fires more than once for a
        // single page a human would call "one visit" — once per iframe, and
        // again as redirects settle. One recorded entry per genuine URL
        // change, per tab.
        if (!tab.isPrivate && lastRecordedHistoryUrl[tabId] != url) {
            lastRecordedHistoryUrl[tabId] = url
            viewModelScope.launch {
                historyRepository.recordVisit(tab.url, tab.title.ifBlank { tab.url })
            }
        }
    }

    /**
     * WebView reports progress up to ~100 times per page. Every report used
     * to rebuild the whole screen, which is what made loading feel janky, so
     * only changes of 5 points or more (and the final 100) get through.
     */
    private fun progressChanged(tabId: String, progress: Int) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (progress < 100 && progress >= tab.progress && progress - tab.progress < 5) return
        updateTab(tabId) { it.copy(progress = progress) }
    }

    private fun receivedIcon(tabId: String, icon: Bitmap?) {
        if (icon == null) return
        updateTab(tabId) { it.copy(favicon = icon) }
        val url = _tabs.value.firstOrNull { it.id == tabId }?.url ?: return
        val host = hostOf(url)
        if (host.isNotBlank()) {
            viewModelScope.launch { faviconCache.save(host, icon) }
        }
    }

    // shouldInterceptRequest can report hundreds of blocked requests per
    // page, from background threads. They are counted here and published to
    // the UI at most four times a second instead of once each.
    private val pendingBlocked = ConcurrentHashMap<String, AtomicInteger>()
    private val blockedFlushScheduled = AtomicBoolean(false)

    private fun requestBlocked(tabId: String) {
        pendingBlocked.getOrPut(tabId) { AtomicInteger() }.incrementAndGet()
        if (blockedFlushScheduled.compareAndSet(false, true)) {
            viewModelScope.launch {
                delay(250)
                blockedFlushScheduled.set(false)
                for (id in pendingBlocked.keys.toList()) {
                    val added = pendingBlocked[id]?.getAndSet(0) ?: 0
                    if (added > 0) updateTab(id) { it.copy(blockedCount = it.blockedCount + added) }
                }
            }
        }
    }

    /** Called when a download is detected instead of a real page — the page
     *  never actually finished loading as a page, so isLoading would
     *  otherwise be stuck true forever. */
    fun onDownloadDetected() {
        val id = _activeTabId.value ?: return
        updateTab(id) { it.copy(isLoading = false) }
    }

    /** The user pressed Stop. WebView fires no onPageFinished for that, so
     *  without this the progress bar would stay up forever. */
    fun onLoadStopped() = onDownloadDetected()

    fun onNavigationStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tab.canGoBack == canGoBack && tab.canGoForward == canGoForward) return
        updateTab(tabId) { it.copy(canGoBack = canGoBack, canGoForward = canGoForward) }
    }

    // ---- internal -----------------------------------------------------------

    /**
     * Uses StateFlow's atomic update{} rather than a plain read-modify-write
     * of .value — shouldInterceptRequest can fire from multiple concurrent
     * background-thread calls, and a plain get-then-set could lose an update
     * under that concurrency. update{} retries under contention instead.
     */
    private fun updateTab(id: String, transform: (Tab) -> Tab) {
        _tabs.update { tabs -> tabs.map { if (it.id == id) transform(it) else it } }
    }

    private fun flushBlockedCountToTotal(tabId: String) {
        val count = _tabs.value.firstOrNull { it.id == tabId }?.blockedCount ?: 0
        if (count > 0) {
            viewModelScope.launch { settingsDataStore.addToBlockedCount(count.toLong()) }
        }
    }

    private fun persistTabs() {
        viewModelScope.launch {
            val entities = _tabs.value.filterNot { it.isPrivate }.mapIndexed { index, tab ->
                TabEntity(
                    id = tab.id,
                    url = tab.url,
                    title = tab.title,
                    position = index,
                    isPrivate = tab.isPrivate
                )
            }
            tabRepository.saveTabs(entities)
        }
    }

    private fun hostOf(url: String): String =
        if (isHomeUrl(url)) "" else url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore(':')

    override fun onCleared() {
        webViewPool.stateSink = null
        webViewPool.destroyAll()
        super.onCleared()
    }
}
