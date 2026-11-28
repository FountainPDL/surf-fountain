package com.surffountain.browser.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import com.surffountain.browser.data.repository.DownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadRepository: DownloadRepository
) : ViewModel() {

    val downloads: StateFlow<List<DownloadEntity>> = downloadRepository.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Live progress for every unfinished download, keyed by the system
     * DownloadManager id, polled once a second only while this screen is
     * visible and something is actually in flight. The same poll also writes
     * any final state it sees back to Room, so a missed completion broadcast
     * can never leave a row stuck on "Downloading…".
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val progress: StateFlow<Map<Long, DownloadSnapshot>> = downloads
        .map { list ->
            list.filter {
                it.status == DownloadStatus.RUNNING ||
                    it.status == DownloadStatus.PENDING ||
                    it.status == DownloadStatus.PAUSED
            }.map { it.systemDownloadId }
        }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap<Long, DownloadSnapshot>())
            } else {
                flow<Map<Long, DownloadSnapshot>> {
                    while (true) {
                        val snapshots = DownloadSync.query(context, ids)
                        snapshots.filter { it.isFinished }.forEach {
                            downloadRepository.markStatus(it.systemId, it.status, it.localUri, it.totalBytes)
                        }
                        ids.filter { id -> snapshots.none { it.systemId == id } }.forEach {
                            downloadRepository.markStatus(it, DownloadStatus.FAILED, null, -1L)
                        }
                        emit(snapshots.associateBy { it.systemId })
                        delay(1_000)
                    }
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap<Long, DownloadSnapshot>())

    fun delete(id: Long) {
        viewModelScope.launch { downloadRepository.delete(id) }
    }

    fun clearAll() {
        viewModelScope.launch { downloadRepository.clearAll() }
    }
}
