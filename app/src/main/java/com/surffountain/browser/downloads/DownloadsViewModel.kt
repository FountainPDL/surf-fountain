package com.surffountain.browser.downloads

import android.content.Context
import android.webkit.WebSettings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.surffountain.browser.R
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.data.repository.DownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What the Downloads page shows, after search, filter and sort. */
data class DownloadsUiState(
    val items: List<DownloadEntity> = emptyList(),
    val totalCount: Int = 0,
    val query: String = "",
    val filter: DownloadFilter = DownloadFilter.ALL,
    val sort: DownloadSort = DownloadSort.NEWEST,
    val selection: Set<Long> = emptySet(),
    val activeCount: Int = 0,
    val completedBytes: Long = 0,
    /** Filters that would show at least one item, so chips for empty kinds are hidden. */
    val presentFilters: Set<DownloadFilter> = emptySet()
) {
    val isSelecting: Boolean get() = selection.isNotEmpty()
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadRepository: DownloadRepository,
    private val settingsDataStore: SettingsDataStore
) : ViewModel() {

    private val all: StateFlow<List<DownloadEntity>> = downloadRepository.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(DownloadFilter.ALL)
    private val sort = MutableStateFlow(DownloadSort.NEWEST)
    private val selection = MutableStateFlow<Set<Long>>(emptySet())
    private val refreshTick = MutableStateFlow(0)
    private var lastRemoved: List<DownloadEntity> = emptyList()

    private val removed = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    private val toasts = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    /** Fires with the number of rows just removed from the list, so the screen can offer Undo. */
    val removedEvents: SharedFlow<Int> = removed.asSharedFlow()

    /** String resource ids of short messages to show as a toast. */
    val toastEvents: SharedFlow<Int> = toasts.asSharedFlow()

    val uiState: StateFlow<DownloadsUiState> = combine(all, query, filter, sort, selection) { list, q, f, s, sel ->
        val visible = DownloadListLogic.apply(list, q, f, s)
        val ids = list.mapTo(HashSet()) { it.id }
        DownloadsUiState(
            items = visible,
            totalCount = list.size,
            query = q,
            filter = f,
            sort = s,
            selection = sel.filterTo(HashSet()) { it in ids },
            activeCount = list.count { DownloadListLogic.isActive(it.status) },
            completedBytes = list.filter { it.status == DownloadStatus.COMPLETE && it.totalBytes >= 0 }
                .sumOf { it.totalBytes },
            presentFilters = DownloadFilter.entries.filterTo(HashSet()) { candidate ->
                candidate != DownloadFilter.ALL &&
                    DownloadListLogic.apply(list, "", candidate, DownloadSort.NEWEST).isNotEmpty()
            }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState())

    /**
     * Live progress for every unfinished download, keyed by the system
     * DownloadManager id, polled once a second only while this screen is
     * visible and something is actually in flight. The same poll also writes
     * any final state it sees back to Room, so a missed completion broadcast
     * can never leave a row stuck on "Downloading…".
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val progress: StateFlow<Map<Long, DownloadSnapshot>> = all
        .map { list -> list.filter { DownloadListLogic.isActive(it.status) }.map { it.systemDownloadId } }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap<Long, DownloadSnapshot>())
            } else {
                flow<Map<Long, DownloadSnapshot>> {
                    while (true) {
                        val snapshots = DownloadSync.query(context, ids)
                        snapshots.filter { it.isFinished }.forEach {
                            val reason = if (it.status == DownloadStatus.FAILED) it.reason else null
                            downloadRepository.markStatus(it.systemId, it.status, it.localUri, it.totalBytes, reason)
                        }
                        ids.filter { id -> snapshots.none { it.systemId == id } }.forEach {
                            downloadRepository.markStatus(it, DownloadStatus.FAILED, null, -1L, null)
                        }
                        emit(snapshots.associateBy { it.systemId })
                        delay(1_000)
                    }
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap<Long, DownloadSnapshot>())

    /**
     * Finished downloads whose file is no longer on the device (deleted from
     * the Files app, say). Checked whenever the list changes or the screen
     * comes back to the front.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val missingIds: StateFlow<Set<Long>> = combine(all, refreshTick) { list, _ -> list }
        .mapLatest { list ->
            withContext(Dispatchers.IO) {
                list.filter { it.status == DownloadStatus.COMPLETE && !DownloadFiles.exists(context, it) }
                    .map { it.id }
                    .toSet()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val deleteBehavior: StateFlow<DeleteBehavior> = settingsDataStore.downloadOptions
        .map { it.deleteBehavior }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeleteBehavior.ASK)

    fun refreshFileState() {
        refreshTick.update { it + 1 }
    }

    // ---- search / filter / sort ------------------------------------------

    fun setQuery(value: String) {
        query.value = value
    }

    fun setFilter(value: DownloadFilter) {
        filter.value = value
    }

    fun setSort(value: DownloadSort) {
        sort.value = value
    }

    // ---- selection ----------------------------------------------------------

    fun toggleSelected(id: Long) {
        selection.update { if (id in it) it - id else it + id }
    }

    fun selectAllVisible() {
        selection.value = uiState.value.items.mapTo(HashSet()) { it.id }
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    // ---- actions ---------------------------------------------------------------

    /** Takes rows off the list (cancelling any still running); the files stay. Undoable. */
    fun removeFromList(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val rows = downloadRepository.getByIds(ids.toList())
            withContext(Dispatchers.IO) {
                rows.filter { DownloadListLogic.isActive(it.status) }.forEach { DownloadFiles.cancel(context, it) }
            }
            lastRemoved = rows
            downloadRepository.deleteByIds(ids.toList())
            selection.value = emptySet()
            removed.emit(rows.size)
        }
    }

    fun undoRemove() {
        val rows = lastRemoved
        lastRemoved = emptyList()
        if (rows.isEmpty()) return
        viewModelScope.launch { downloadRepository.restore(rows) }
    }

    /** Deletes the files from the device as well as the list entries. Not undoable. */
    fun deleteFiles(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val rows = downloadRepository.getByIds(ids.toList())
            val failed = withContext(Dispatchers.IO) { rows.count { !DownloadFiles.deleteFile(context, it) } }
            downloadRepository.deleteByIds(ids.toList())
            selection.value = emptySet()
            if (failed > 0) toasts.emit(R.string.downloads_delete_failed)
        }
    }

    fun cancel(item: DownloadEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { DownloadFiles.cancel(context, item) }
            downloadRepository.delete(item.id)
        }
    }

    /** Starts a failed download again, in the same list entry. */
    fun retry(item: DownloadEntity) {
        viewModelScope.launch {
            val options = settingsDataStore.downloadOptions.first()
            withContext(Dispatchers.IO) { DownloadFiles.cancel(context, item) }
            DownloadStarter.enqueue(
                context, item.url, WebSettings.getDefaultUserAgent(context), null,
                item.mimeType, item.referrer, options, item.fileName
            ).onSuccess { (systemId, name) ->
                downloadRepository.resetForRetry(item.id, systemId)
                if (name != item.fileName) downloadRepository.rename(item.id, name)
            }.onFailure {
                toasts.emit(R.string.downloads_retry_failed)
            }
        }
    }

    /** Downloads the same link again as a new entry. */
    fun downloadAgain(item: DownloadEntity) {
        viewModelScope.launch {
            val options = settingsDataStore.downloadOptions.first()
            DownloadStarter.enqueue(
                context, item.url, WebSettings.getDefaultUserAgent(context), null,
                item.mimeType, item.referrer, options
            ).onSuccess { (systemId, name) ->
                downloadRepository.recordNewDownload(systemId, item.url, name, item.mimeType, item.referrer)
            }.onFailure {
                toasts.emit(R.string.downloads_retry_failed)
            }
        }
    }

    fun rename(item: DownloadEntity, newName: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { DownloadFiles.rename(context, item, newName) }
            result.onSuccess { actual ->
                downloadRepository.rename(item.id, actual)
                toasts.emit(R.string.downloads_renamed)
            }.onFailure {
                toasts.emit(R.string.downloads_rename_failed)
            }
        }
    }

    fun removeCompleted() = removeWhere { it.status == DownloadStatus.COMPLETE }

    fun removeFailed() = removeWhere { it.status == DownloadStatus.FAILED }

    fun removeAllFromList() = removeWhere { true }

    private fun removeWhere(predicate: (DownloadEntity) -> Boolean) {
        removeFromList(all.value.filter(predicate).mapTo(HashSet()) { it.id })
    }

    fun retryFailedInSelection() {
        val ids = selection.value
        uiState.value.items.filter { it.id in ids && it.status == DownloadStatus.FAILED }.forEach { retry(it) }
        selection.value = emptySet()
    }
}
