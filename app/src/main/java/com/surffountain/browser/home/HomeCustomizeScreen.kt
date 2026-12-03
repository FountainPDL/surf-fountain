package com.surffountain.browser.home

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.surffountain.browser.R
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.ui.components.SiteIcon
import com.surffountain.browser.ui.theme.FountainNewTabGradient
import com.surffountain.browser.ui.util.AdaptiveContentWidth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeCustomizeViewModel @Inject constructor(
    private val store: SettingsDataStore,
    private val wallpaperStore: WallpaperStore
) : ViewModel() {

    val settings: StateFlow<HomeSettings> = store.homeSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeSettings())

    private val toastFlow = MutableSharedFlow<Int>(extraBufferCapacity = 2)
    val toasts: SharedFlow<Int> = toastFlow.asSharedFlow()

    suspend fun wallpaper(version: Int) = wallpaperStore.load(version)

    fun selectPreset(index: Int) {
        viewModelScope.launch { store.setHomeBackground(HomeBackgroundType.PRESET, index, settings.value.solidColor) }
    }

    fun selectSolid(color: Int) {
        viewModelScope.launch { store.setHomeBackground(HomeBackgroundType.SOLID, settings.value.presetIndex, color) }
    }

    fun pickWallpaper(uri: Uri) {
        viewModelScope.launch {
            if (wallpaperStore.import(uri)) store.setHomeWallpaper() else toastFlow.emit(R.string.home_wallpaper_failed)
        }
    }

    fun removeWallpaper() {
        viewModelScope.launch {
            wallpaperStore.delete()
            val s = settings.value
            store.setHomeBackground(HomeBackgroundType.PRESET, s.presetIndex, s.solidColor)
        }
    }

    fun setDim(value: Float) {
        viewModelScope.launch { store.setHomeDim(value) }
    }

    fun setAccent(index: Int) {
        viewModelScope.launch { store.setHomeAccent(index) }
    }

    fun setCardStyle(style: HomeCardStyle) {
        viewModelScope.launch { store.setHomeCardStyle(style) }
    }

    fun toggleSection(section: HomeSection, enabled: Boolean) {
        viewModelScope.launch {
            val s = settings.value
            store.setHomeSections(s.sectionOrder, if (enabled) s.enabledSections + section else s.enabledSections - section)
        }
    }

    fun moveSection(section: HomeSection, delta: Int) {
        viewModelScope.launch {
            val s = settings.value
            val order = s.sectionOrder.toMutableList()
            val from = order.indexOf(section)
            val to = from + delta
            if (from < 0 || to !in order.indices) return@launch
            order[from] = order[to].also { order[to] = order[from] }
            store.setHomeSections(order, s.enabledSections)
        }
    }

    fun setGrid(columns: Int, shape: TileShape, showLabels: Boolean) {
        viewModelScope.launch { store.setHomeGrid(columns, shape, showLabels) }
    }

    fun saveShortcut(shortcut: HomeShortcut) {
        viewModelScope.launch {
            val current = settings.value.shortcuts
            store.setHomeShortcuts(
                if (current.any { it.id == shortcut.id }) {
                    current.map { if (it.id == shortcut.id) shortcut else it }
                } else {
                    current + shortcut
                }
            )
        }
    }

    fun removeShortcut(id: String) {
        viewModelScope.launch { store.setHomeShortcuts(settings.value.shortcuts.filterNot { it.id == id }) }
    }

    fun moveShortcut(id: String, delta: Int) {
        viewModelScope.launch {
            val list = settings.value.shortcuts.toMutableList()
            val from = list.indexOfFirst { it.id == id }
            val to = from + delta
            if (from < 0 || to !in list.indices) return@launch
            list[from] = list[to].also { list[to] = list[from] }
            store.setHomeShortcuts(list)
        }
    }

    /** Back to the original look. Pinned sites are kept. */
    fun resetLook() {
        viewModelScope.launch {
            wallpaperStore.delete()
            store.resetHomeLook()
        }
    }
}

@StringRes
private fun sectionLabel(section: HomeSection): Int = when (section) {
    HomeSection.TITLE -> R.string.home_section_title
    HomeSection.GREETING -> R.string.home_section_greeting
    HomeSection.SHIELDS -> R.string.home_section_shields
    HomeSection.SEARCH -> R.string.home_section_search
    HomeSection.PINNED -> R.string.home_pinned
    HomeSection.MOST_VISITED -> R.string.home_most_visited
    HomeSection.QUICK_LINKS -> R.string.home_section_quick_links
    HomeSection.PDL_AI -> R.string.home_section_pdl_ai
}

/** Everything about how the New Tab page looks and what it shows. Changes apply immediately. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeCustomizeScreen(
    onBack: () -> Unit,
    viewModel: HomeCustomizeViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val wallpaper by produceState<ImageBitmap?>(null, settings.backgroundType, settings.wallpaperVersion) {
        value = if (settings.backgroundType == HomeBackgroundType.IMAGE) {
            viewModel.wallpaper(settings.wallpaperVersion)?.asImageBitmap()
        } else {
            null
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.pickWallpaper(uri)
    }
    var shortcutDialogOpen by remember { mutableStateOf(false) }
    var shortcutBeingEdited by remember { mutableStateOf<HomeShortcut?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.toasts.collect { res ->
            Toast.makeText(context, resources.getString(res), Toast.LENGTH_SHORT).show()
        }
    }

    if (shortcutDialogOpen) {
        HomeShortcutDialog(
            existing = shortcutBeingEdited,
            onSave = {
                viewModel.saveShortcut(it)
                shortcutDialogOpen = false
            },
            onDismiss = { shortcutDialogOpen = false }
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.home_reset_title)) },
            text = { Text(stringResource(R.string.home_reset_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    viewModel.resetLook()
                }) { Text(stringResource(R.string.home_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_customize_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    TextButton(onClick = { confirmReset = true }) { Text(stringResource(R.string.home_reset)) }
                }
            )
        }
    ) { padding ->
        AdaptiveContentWidth(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Preview(settings, wallpaper)

                // ---- background ----
                Card(stringResource(R.string.home_bg_title)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        HomePalette.presets.forEachIndexed { index, gradient ->
                            val brush: Brush = if (index == 0) {
                                FountainNewTabGradient
                            } else {
                                Brush.verticalGradient(listOf(Color(gradient.top), Color(gradient.bottom)))
                            }
                            Swatch(
                                brush = brush,
                                selected = settings.backgroundType == HomeBackgroundType.PRESET && settings.presetIndex == index,
                                onClick = { viewModel.selectPreset(index) }
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.home_bg_solid),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        HomePalette.solids.forEach { color ->
                            Swatch(
                                brush = SolidColor(Color(color)),
                                selected = settings.backgroundType == HomeBackgroundType.SOLID && settings.solidColor == color,
                                onClick = { viewModel.selectSolid(color) }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        TextButton(onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.home_bg_photo), modifier = Modifier.padding(start = 6.dp))
                        }
                        if (settings.backgroundType == HomeBackgroundType.IMAGE) {
                            TextButton(onClick = viewModel::removeWallpaper) {
                                Text(stringResource(R.string.home_bg_remove_photo))
                            }
                        }
                    }
                    if (settings.backgroundType == HomeBackgroundType.IMAGE) {
                        var dim by remember(settings.dim) { mutableFloatStateOf(settings.dim) }
                        Text(stringResource(R.string.home_bg_dim), style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = dim,
                            onValueChange = { dim = it },
                            onValueChangeFinished = { viewModel.setDim(dim) },
                            valueRange = 0f..0.7f
                        )
                    }
                }

                // ---- accent ----
                Card(stringResource(R.string.home_accent_title)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        HomePalette.accents.forEachIndexed { index, color ->
                            Swatch(
                                brush = SolidColor(Color(color)),
                                selected = settings.accentIndex == index,
                                onClick = { viewModel.setAccent(index) }
                            )
                        }
                    }
                }

                // ---- card style ----
                Card(stringResource(R.string.home_card_style_title)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            HomeCardStyle.GLASS to R.string.home_card_glass,
                            HomeCardStyle.SOLID to R.string.home_card_solid,
                            HomeCardStyle.OUTLINE to R.string.home_card_outline
                        ).forEach { (style, label) ->
                            FilterChip(
                                selected = settings.cardStyle == style,
                                onClick = { viewModel.setCardStyle(style) },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                }

                // ---- sections: visibility and order ----
                Card(stringResource(R.string.home_sections_title)) {
                    settings.sectionOrder.forEachIndexed { index, section ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = section in settings.enabledSections,
                                onCheckedChange = { viewModel.toggleSection(section, it) }
                            )
                            Text(
                                stringResource(sectionLabel(section)),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f).padding(start = 12.dp)
                            )
                            IconButton(onClick = { viewModel.moveSection(section, -1) }, enabled = index > 0) {
                                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.home_move_up))
                            }
                            IconButton(
                                onClick = { viewModel.moveSection(section, 1) },
                                enabled = index < settings.sectionOrder.lastIndex
                            ) {
                                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.home_move_down))
                            }
                        }
                    }
                }

                // ---- site tiles ----
                Card(stringResource(R.string.home_tiles_title)) {
                    Text(stringResource(R.string.home_tiles_columns), style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        listOf(3, 4, 5).forEach { count ->
                            FilterChip(
                                selected = settings.columns == count,
                                onClick = { viewModel.setGrid(count, settings.tileShape, settings.showLabels) },
                                label = { Text(count.toString()) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        FilterChip(
                            selected = settings.tileShape == TileShape.CIRCLE,
                            onClick = { viewModel.setGrid(settings.columns, TileShape.CIRCLE, settings.showLabels) },
                            label = { Text(stringResource(R.string.home_tiles_circle)) }
                        )
                        FilterChip(
                            selected = settings.tileShape == TileShape.ROUNDED,
                            onClick = { viewModel.setGrid(settings.columns, TileShape.ROUNDED, settings.showLabels) },
                            label = { Text(stringResource(R.string.home_tiles_rounded)) }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = settings.showLabels,
                            onCheckedChange = { viewModel.setGrid(settings.columns, settings.tileShape, it) }
                        )
                        Text(
                            stringResource(R.string.home_tiles_labels),
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }

                // ---- pinned sites ----
                Card(stringResource(R.string.home_pinned)) {
                    if (settings.shortcuts.isEmpty()) {
                        Text(
                            stringResource(R.string.home_pinned_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    settings.shortcuts.forEachIndexed { index, shortcut ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SiteIcon(url = shortcut.url, label = shortcut.title, size = 36.dp)
                            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(shortcut.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    shortcut.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { viewModel.moveShortcut(shortcut.id, -1) }, enabled = index > 0) {
                                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.home_move_up))
                            }
                            IconButton(
                                onClick = { viewModel.moveShortcut(shortcut.id, 1) },
                                enabled = index < settings.shortcuts.lastIndex
                            ) {
                                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.home_move_down))
                            }
                            IconButton(onClick = {
                                shortcutBeingEdited = shortcut
                                shortcutDialogOpen = true
                            }) {
                                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.home_shortcut_edit))
                            }
                            IconButton(onClick = { viewModel.removeShortcut(shortcut.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.home_shortcut_remove))
                            }
                        }
                    }
                    TextButton(onClick = {
                        shortcutBeingEdited = null
                        shortcutDialogOpen = true
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.home_shortcut_add), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Preview(settings: HomeSettings, wallpaper: ImageBitmap?) {
    val light = settings.backgroundType == HomeBackgroundType.SOLID && HomePalette.isLight(settings.solidColor)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(16.dp))
    ) {
        HomeBackground(settings, wallpaper, Modifier.fillMaxSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = if (light) Color.Black else Color.White
            )
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth(0.7f).height(36.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = Color(HomePalette.accents[settings.accentIndex]),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 10.dp))
            content()
        }
    }
}

@Composable
private fun Swatch(brush: Brush, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(brush)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}
