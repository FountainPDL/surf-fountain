package com.surffountain.browser.home

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surffountain.browser.R
import com.surffountain.browser.ui.motion.staggeredEntrance
import com.surffountain.browser.ui.theme.FountainNewTabGradient
import com.surffountain.browser.ui.theme.FountainRedLight
import com.surffountain.browser.ui.theme.PureBlack
import com.surffountain.browser.ui.theme.PureWhite
import com.surffountain.browser.ui.util.AdaptiveContentWidth
import kotlinx.coroutines.delay

/** Colours derived from the user's choices, so every block on the page agrees. */
private class HomeLook(
    val accent: Color,
    val statColor: Color,
    val onBackground: Color,
    val card: Color,
    val cardBorder: Color?
) {
    companion object {
        fun of(settings: HomeSettings): HomeLook {
            val light = settings.backgroundType == HomeBackgroundType.SOLID && HomePalette.isLight(settings.solidColor)
            val on = if (light) Color.Black else Color.White
            val accent = Color(HomePalette.accents[settings.accentIndex])
            val card = when (settings.cardStyle) {
                HomeCardStyle.GLASS -> if (light) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.32f)
                HomeCardStyle.SOLID -> if (light) Color.White else Color(0xFF1C1B1F).copy(alpha = 0.92f)
                HomeCardStyle.OUTLINE -> Color.Transparent
            }
            return HomeLook(
                accent = accent,
                statColor = if (settings.accentIndex == 0) FountainRedLight else accent,
                onBackground = on,
                card = card,
                cardBorder = if (settings.cardStyle == HomeCardStyle.OUTLINE) on.copy(alpha = 0.4f) else null
            )
        }
    }
}

/** A pinned site, or one of the most-visited sites from history. */
private data class Tile(val title: String, val url: String, val pinnedId: String?)

/** The page background: brand gradient, a preset, a solid colour, or the user's photo with a dimming layer. */
@Composable
fun HomeBackground(settings: HomeSettings, wallpaper: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        when {
            settings.backgroundType == HomeBackgroundType.SOLID ->
                Box(Modifier.fillMaxSize().background(Color(settings.solidColor)))
            settings.backgroundType == HomeBackgroundType.IMAGE && wallpaper != null -> {
                Image(
                    bitmap = wallpaper,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.dim)))
            }
            settings.backgroundType == HomeBackgroundType.PRESET && settings.presetIndex > 0 -> {
                val preset = HomePalette.presets[settings.presetIndex]
                Box(
                    Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(preset.top), Color(preset.bottom))))
                )
            }
            else -> Box(Modifier.fillMaxSize().background(FountainNewTabGradient))
        }
    }
}

/**
 * The native New-Tab page — rendered by BrowserScreen whenever the active
 * tab's url is SettingsDataStore.HOME_SENTINEL, the same way Chrome/Brave
 * show a native page rather than actually navigating anywhere for a blank
 * new tab. What it shows, in which order, and how it looks is up to the user
 * (see HomeCustomizeScreen).
 */
@Composable
fun HomeScreen(
    totalBlockedCount: Long,
    onSubmitQuery: (String) -> Unit,
    onOpenPdlAi: () -> Unit,
    onCustomize: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val mostVisited by viewModel.mostVisited.collectAsStateWithLifecycle()
    val wallpaper by produceState<ImageBitmap?>(null, settings.backgroundType, settings.wallpaperVersion) {
        value = if (settings.backgroundType == HomeBackgroundType.IMAGE) {
            viewModel.wallpaper(settings.wallpaperVersion)?.asImageBitmap()
        } else {
            null
        }
    }
    val look = remember(settings) { HomeLook.of(settings) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<HomeShortcut?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        HomeBackground(settings, wallpaper, Modifier.fillMaxSize())

        AdaptiveContentWidth(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(48.dp))
                val visible = settings.sectionOrder.filter { it in settings.enabledSections }
                visible.forEachIndexed { index, section ->
                    Box(
                        modifier = Modifier.fillMaxWidth().staggeredEntrance(index).padding(bottom = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when (section) {
                            HomeSection.TITLE -> Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium,
                                color = look.onBackground,
                                fontWeight = FontWeight.Bold
                            )
                            HomeSection.GREETING -> GreetingBlock(look)
                            HomeSection.SHIELDS -> StatsCard(totalBlockedCount, look)
                            HomeSection.SEARCH -> SearchBox(
                                query = query,
                                onQueryChange = { query = it },
                                onSubmit = { onSubmitQuery(query) },
                                look = look
                            )
                            HomeSection.PINNED -> if (settings.shortcuts.isNotEmpty()) {
                                TileGrid(
                                    title = stringResource(R.string.home_pinned),
                                    tiles = settings.shortcuts.map { Tile(it.title, it.url, it.id) },
                                    settings = settings,
                                    look = look,
                                    viewModel = viewModel,
                                    onOpen = onSubmitQuery,
                                    onEdit = { editing = it }
                                )
                            }
                            HomeSection.MOST_VISITED -> if (mostVisited.isNotEmpty()) {
                                TileGrid(
                                    title = stringResource(R.string.home_most_visited),
                                    tiles = mostVisited
                                        .filter { visited -> settings.shortcuts.none { it.url == visited.url } }
                                        .take(settings.columns * 2)
                                        .map { Tile(it.title.ifBlank { it.url }, it.url, null) },
                                    settings = settings,
                                    look = look,
                                    viewModel = viewModel,
                                    onOpen = onSubmitQuery,
                                    onEdit = { editing = it }
                                )
                            }
                            HomeSection.QUICK_LINKS -> QuickLinks(
                                look = look,
                                onBookmarks = onOpenBookmarks,
                                onHistory = onOpenHistory,
                                onDownloads = onOpenDownloads,
                                onSettings = onOpenSettings
                            )
                            HomeSection.PDL_AI -> PdlAiCard(look, onOpenPdlAi)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }

        IconButton(onClick = onCustomize, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = stringResource(R.string.home_customize),
                tint = look.onBackground.copy(alpha = 0.85f)
            )
        }
    }

    editing?.let { shortcut ->
        HomeShortcutDialog(
            existing = shortcut,
            onSave = {
                viewModel.saveShortcut(it)
                editing = null
            },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun GreetingBlock(look: HomeLook) {
    val context = LocalContext.current
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val hour = remember(now) { java.time.LocalTime.now().hour }
    val greeting = stringResource(
        when {
            hour < 5 -> R.string.home_greeting_night
            hour < 12 -> R.string.home_greeting_morning
            hour < 18 -> R.string.home_greeting_afternoon
            else -> R.string.home_greeting_evening
        }
    )
    val time = remember(now) { DateUtils.formatDateTime(context, now, DateUtils.FORMAT_SHOW_TIME) }
    val date = remember(now) {
        DateUtils.formatDateTime(
            context, now,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
        )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = time,
            style = MaterialTheme.typography.displaySmall,
            color = look.onBackground,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "$greeting  •  $date",
            style = MaterialTheme.typography.bodyMedium,
            color = look.onBackground.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun StatsCard(blockedCount: Long, look: HomeLook) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = look.card,
        border = look.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = formatBlockedCount(blockedCount),
                style = MaterialTheme.typography.headlineMedium,
                color = look.statColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.privacy_stats_label),
                style = MaterialTheme.typography.bodySmall,
                color = look.onBackground.copy(alpha = 0.85f)
            )
        }
    }
}

private fun formatBlockedCount(count: Long): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK".format(count / 1_000.0)
    else -> count.toString()
}

@Composable
private fun SearchBox(query: String, onQueryChange: (String) -> Unit, onSubmit: () -> Unit, look: HomeLook) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = PureWhite.copy(alpha = 0.92f),
        modifier = Modifier.fillMaxWidth().height(48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = look.accent)
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.address_bar_hint),
                        color = PureBlack.copy(alpha = 0.5f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = PureBlack),
                    cursorBrush = SolidColor(look.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TileGrid(
    title: String,
    tiles: List<Tile>,
    settings: HomeSettings,
    look: HomeLook,
    viewModel: HomeViewModel,
    onOpen: (String) -> Unit,
    onEdit: (HomeShortcut) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = look.onBackground.copy(alpha = 0.85f)
        )
        Spacer(modifier = Modifier.height(12.dp))
        tiles.chunked(settings.columns).forEach { rowTiles ->
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                rowTiles.forEach { tile ->
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        ShortcutTile(tile, settings, look, viewModel, onOpen, onEdit)
                    }
                }
                repeat(settings.columns - rowTiles.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** Tap opens the site. Long-press: edit or unpin a pinned site, or pin a most-visited one. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutTile(
    tile: Tile,
    settings: HomeSettings,
    look: HomeLook,
    viewModel: HomeViewModel,
    onOpen: (String) -> Unit,
    onEdit: (HomeShortcut) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val host = remember(tile.url) { tile.url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore(':') }
    val icon by produceState<ImageBitmap?>(null, host) { value = viewModel.favicon(host)?.asImageBitmap() }
    val shape = if (settings.tileShape == TileShape.CIRCLE) CircleShape else RoundedCornerShape(16.dp)
    val pinnedId = tile.pinnedId

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
        Box {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(shape)
                    .background(look.onBackground.copy(alpha = 0.15f))
                    .combinedClickable(
                        onClick = { onOpen(tile.url) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        }
                    )
            ) {
                val bitmap = icon
                if (bitmap != null) {
                    Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.size(30.dp))
                } else {
                    Text(
                        text = tile.title.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = look.onBackground
                    )
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (pinnedId != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_shortcut_edit)) },
                        onClick = {
                            menuOpen = false
                            onEdit(HomeShortcut(pinnedId, tile.title, tile.url))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_shortcut_remove)) },
                        onClick = {
                            menuOpen = false
                            viewModel.removeShortcut(pinnedId)
                        }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_shortcut_pin)) },
                        onClick = {
                            menuOpen = false
                            viewModel.pin(tile.title, tile.url)
                        }
                    )
                }
            }
        }
        if (settings.showLabels) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tile.title,
                style = MaterialTheme.typography.labelSmall,
                color = look.onBackground.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun QuickLinks(
    look: HomeLook,
    onBookmarks: () -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        listOf(
            R.string.nav_bookmarks to onBookmarks,
            R.string.nav_history to onHistory,
            R.string.downloads_title to onDownloads,
            R.string.nav_settings to onSettings
        ).forEach { (label, action) ->
            Surface(
                onClick = action,
                shape = RoundedCornerShape(14.dp),
                color = look.card,
                border = look.cardBorder?.let { BorderStroke(1.dp, it) },
                modifier = Modifier.weight(1f).padding(horizontal = 3.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)) {
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.labelMedium,
                        color = look.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PdlAiCard(look: HomeLook, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (look.card == Color.Transparent) Color.Transparent else look.card,
        border = look.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                text = stringResource(R.string.pdl_ai_teaser_title),
                style = MaterialTheme.typography.titleMedium,
                color = look.onBackground,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.pdl_ai_teaser_body),
                style = MaterialTheme.typography.bodySmall,
                color = look.onBackground.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = look.accent)) {
                Text(stringResource(R.string.pdl_ai_get_started), color = Color.White)
            }
        }
    }
}
