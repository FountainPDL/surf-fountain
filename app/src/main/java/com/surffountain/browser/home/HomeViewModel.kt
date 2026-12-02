package com.surffountain.browser.home

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.surffountain.browser.data.cache.FaviconCache
import com.surffountain.browser.data.local.entity.HistoryEntity
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.data.repository.HistoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    historyRepository: HistoryRepository,
    private val settingsDataStore: SettingsDataStore,
    private val faviconCache: FaviconCache,
    private val wallpaperStore: WallpaperStore
) : ViewModel() {

    val mostVisited: StateFlow<List<HistoryEntity>> = historyRepository.observeMostVisited(15)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<HomeSettings> = settingsDataStore.homeSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeSettings())

    suspend fun favicon(host: String): Bitmap? = faviconCache.load(host)

    suspend fun wallpaper(version: Int): Bitmap? = wallpaperStore.load(version)

    /** Pins a site, or replaces the pinned site with the same id. */
    fun saveShortcut(shortcut: HomeShortcut) {
        viewModelScope.launch {
            val current = settings.value.shortcuts
            val next = if (current.any { it.id == shortcut.id }) {
                current.map { if (it.id == shortcut.id) shortcut else it }
            } else {
                current + shortcut
            }
            settingsDataStore.setHomeShortcuts(next)
        }
    }

    /** Pins a site that is not already pinned. */
    fun pin(title: String, url: String) {
        val clean = HomeCodec.normalizeUrl(url) ?: return
        if (settings.value.shortcuts.any { it.url == clean }) return
        saveShortcut(HomeShortcut(UUID.randomUUID().toString(), title.ifBlank { clean }, clean))
    }

    fun removeShortcut(id: String) {
        viewModelScope.launch {
            settingsDataStore.setHomeShortcuts(settings.value.shortcuts.filterNot { it.id == id })
        }
    }
}
