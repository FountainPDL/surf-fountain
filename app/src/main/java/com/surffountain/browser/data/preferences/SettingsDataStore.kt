package com.surffountain.browser.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.surffountain.browser.downloads.DeleteBehavior
import com.surffountain.browser.home.HomeBackgroundType
import com.surffountain.browser.home.HomeCardStyle
import com.surffountain.browser.home.HomeCodec
import com.surffountain.browser.home.HomePalette
import com.surffountain.browser.home.HomeSection
import com.surffountain.browser.home.HomeSettings
import com.surffountain.browser.home.HomeShortcut
import com.surffountain.browser.home.TileShape
import com.surffountain.browser.downloads.DownloadOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "surf_fountain_settings")

enum class AppTheme { SYSTEM, LIGHT, DARK }

/**
 * Small, flat key-value settings. FountainSurf (the in-house search
 * provider) needs a live backend and isn't built yet, so the default
 * search/home engine here is a real, working one rather than a
 * placeholder URL that goes nowhere. The Search phase adds a proper
 * multi-engine picker; this key is where it plugs in.
 *
 * Every write goes through withContext(NonCancellable): these are all
 * launched from viewModelScope.launch { ... } call sites, and a
 * ViewModel's scope gets cancelled the moment its screen is popped —
 * which happens easily and fast (pick a setting, immediately tap back).
 * Without NonCancellable, a write racing that cancellation silently never
 * reaches disk. That was the actual cause of "search engine choice doesn't
 * take effect" — not a logic bug in the read/write itself.
 */
@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val HOME_PAGE_URL = stringPreferencesKey("home_page_url")
        val SEARCH_TEMPLATE = stringPreferencesKey("search_template")
        val SHIELDS_ENABLED = booleanPreferencesKey("shields_enabled")
        val TOTAL_BLOCKED_COUNT = longPreferencesKey("total_blocked_count")
        val PDL_AI_API_KEY = stringPreferencesKey("pdl_ai_api_key")
        val LAST_ACTIVE_TAB_ID = stringPreferencesKey("last_active_tab_id")
        val DL_WIFI_ONLY = booleanPreferencesKey("dl_wifi_only")
        val DL_ROAMING = booleanPreferencesKey("dl_roaming")
        val DL_ASK_BEFORE = booleanPreferencesKey("dl_ask_before")
        val DL_NOTIFY_PROGRESS = booleanPreferencesKey("dl_notify_progress")
        val DL_AUTO_OPEN = booleanPreferencesKey("dl_auto_open")
        val DL_DELETE_BEHAVIOR = stringPreferencesKey("dl_delete_behavior")
        val HOME_BG_TYPE = stringPreferencesKey("home_bg_type")
        val HOME_PRESET = intPreferencesKey("home_preset")
        val HOME_SOLID = intPreferencesKey("home_solid")
        val HOME_WALLPAPER_VERSION = intPreferencesKey("home_wallpaper_version")
        val HOME_DIM = floatPreferencesKey("home_dim")
        val HOME_ACCENT = intPreferencesKey("home_accent")
        val HOME_CARD_STYLE = stringPreferencesKey("home_card_style")
        val HOME_SECTION_ORDER = stringPreferencesKey("home_section_order")
        val HOME_SECTIONS_ENABLED = stringPreferencesKey("home_sections_enabled")
        val HOME_COLUMNS = intPreferencesKey("home_columns")
        val HOME_TILE_SHAPE = stringPreferencesKey("home_tile_shape")
        val HOME_LABELS = booleanPreferencesKey("home_labels")
        val HOME_SHORTCUTS = stringPreferencesKey("home_shortcuts")
    }

    val theme: Flow<AppTheme> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.THEME]) {
            "LIGHT" -> AppTheme.LIGHT
            "DARK" -> AppTheme.DARK
            else -> AppTheme.SYSTEM
        }
    }

    /** What a new tab, and the toolbar Home button, navigate to. Defaults
     *  to the native New-Tab page rather than an external URL — the same
     *  default every mainstream mobile browser ships with. */
    val homePageUrl: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.HOME_PAGE_URL] ?: HOME_SENTINEL
    }

    /** URL template (containing a literal "%s") used to turn a typed or
     *  home-screen search query into a URL. Google by default; becomes a
     *  full multi-engine picker in Settings > Search engine. */
    val searchTemplate: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.SEARCH_TEMPLATE] ?: DEFAULT_SEARCH_TEMPLATE
    }

    /** Shields — ad/tracker blocking. On by default, in keeping with
     *  "Private" being half the app's tagline. */
    val shieldsEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SHIELDS_ENABLED] ?: true
    }

    suspend fun setShieldsEnabled(enabled: Boolean) = writeNonCancellable {
        context.dataStore.edit { it[Keys.SHIELDS_ENABLED] = enabled }
    }

    /** All-time blocked count, for the New Tab Privacy Stats widget.
     *  BrowserViewModel flushes each page's live count in here as that
     *  page is navigated away from or its tab closes — see its kdoc. */
    val totalBlockedCount: Flow<Long> = context.dataStore.data.map { prefs ->
        prefs[Keys.TOTAL_BLOCKED_COUNT] ?: 0L
    }

    suspend fun addToBlockedCount(delta: Long) {
        if (delta <= 0) return
        writeNonCancellable {
            context.dataStore.edit { prefs ->
                val current = prefs[Keys.TOTAL_BLOCKED_COUNT] ?: 0L
                prefs[Keys.TOTAL_BLOCKED_COUNT] = current + delta
            }
        }
    }

    /** Stored in plain DataStore for now, not Android Keystore-encrypted —
     *  fine for local development, not where this should stay once PDL AI
     *  actually makes calls with it. Flagged here on purpose rather than
     *  quietly left as a surprise. */
    val pdlAiApiKey: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.PDL_AI_API_KEY] ?: ""
    }

    suspend fun setPdlAiApiKey(key: String) = writeNonCancellable {
        context.dataStore.edit { it[Keys.PDL_AI_API_KEY] = key }
    }

    /** Id of the tab that was on screen last. Used on cold start to decide
     *  whether the app can reuse an already-blank Home tab or must open a
     *  fresh one — see BrowserViewModel's init block. */
    val lastActiveTabId: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.LAST_ACTIVE_TAB_ID]
    }

    /** Everything the user can change about the New Tab page, as one value. */
    val homeSettings: Flow<HomeSettings> = context.dataStore.data.map { prefs ->
        val defaults = HomeSettings()
        HomeSettings(
            backgroundType = prefs[Keys.HOME_BG_TYPE].toEnumOr(defaults.backgroundType),
            presetIndex = (prefs[Keys.HOME_PRESET] ?: defaults.presetIndex).coerceIn(0, HomePalette.presets.lastIndex),
            solidColor = prefs[Keys.HOME_SOLID] ?: defaults.solidColor,
            wallpaperVersion = prefs[Keys.HOME_WALLPAPER_VERSION] ?: 0,
            dim = (prefs[Keys.HOME_DIM] ?: defaults.dim).coerceIn(0f, 0.7f),
            accentIndex = (prefs[Keys.HOME_ACCENT] ?: 0).coerceIn(0, HomePalette.accents.lastIndex),
            cardStyle = prefs[Keys.HOME_CARD_STYLE].toEnumOr(defaults.cardStyle),
            sectionOrder = HomeCodec.decodeOrder(prefs[Keys.HOME_SECTION_ORDER]),
            enabledSections = HomeCodec.decodeEnabled(prefs[Keys.HOME_SECTIONS_ENABLED]),
            columns = (prefs[Keys.HOME_COLUMNS] ?: defaults.columns).coerceIn(3, 5),
            tileShape = prefs[Keys.HOME_TILE_SHAPE].toEnumOr(defaults.tileShape),
            showLabels = prefs[Keys.HOME_LABELS] ?: true,
            shortcuts = HomeCodec.decodeShortcuts(prefs[Keys.HOME_SHORTCUTS])
        )
    }

    suspend fun setHomeBackground(type: HomeBackgroundType, presetIndex: Int, solidColor: Int) = writeNonCancellable {
        context.dataStore.edit {
            it[Keys.HOME_BG_TYPE] = type.name
            it[Keys.HOME_PRESET] = presetIndex
            it[Keys.HOME_SOLID] = solidColor
        }
    }

    /** A new wallpaper file is in place: switch to it and bump the version so the page reloads it. */
    suspend fun setHomeWallpaper() = writeNonCancellable {
        context.dataStore.edit {
            it[Keys.HOME_BG_TYPE] = HomeBackgroundType.IMAGE.name
            it[Keys.HOME_WALLPAPER_VERSION] = (it[Keys.HOME_WALLPAPER_VERSION] ?: 0) + 1
        }
    }

    suspend fun setHomeDim(value: Float) = writeNonCancellable {
        context.dataStore.edit { it[Keys.HOME_DIM] = value }
    }

    suspend fun setHomeAccent(index: Int) = writeNonCancellable {
        context.dataStore.edit { it[Keys.HOME_ACCENT] = index }
    }

    suspend fun setHomeCardStyle(style: HomeCardStyle) = writeNonCancellable {
        context.dataStore.edit { it[Keys.HOME_CARD_STYLE] = style.name }
    }

    suspend fun setHomeSections(order: List<HomeSection>, enabled: Set<HomeSection>) = writeNonCancellable {
        context.dataStore.edit {
            it[Keys.HOME_SECTION_ORDER] = HomeCodec.encodeOrder(order)
            it[Keys.HOME_SECTIONS_ENABLED] = HomeCodec.encodeEnabled(enabled)
        }
    }

    suspend fun setHomeGrid(columns: Int, shape: TileShape, showLabels: Boolean) = writeNonCancellable {
        context.dataStore.edit {
            it[Keys.HOME_COLUMNS] = columns
            it[Keys.HOME_TILE_SHAPE] = shape.name
            it[Keys.HOME_LABELS] = showLabels
        }
    }

    suspend fun setHomeShortcuts(shortcuts: List<HomeShortcut>) = writeNonCancellable {
        context.dataStore.edit { it[Keys.HOME_SHORTCUTS] = HomeCodec.encodeShortcuts(shortcuts) }
    }

    /** Back to the original look. The user's pinned shortcuts are kept. */
    suspend fun resetHomeLook() = writeNonCancellable {
        context.dataStore.edit {
            it.remove(Keys.HOME_BG_TYPE)
            it.remove(Keys.HOME_PRESET)
            it.remove(Keys.HOME_SOLID)
            it.remove(Keys.HOME_DIM)
            it.remove(Keys.HOME_ACCENT)
            it.remove(Keys.HOME_CARD_STYLE)
            it.remove(Keys.HOME_SECTION_ORDER)
            it.remove(Keys.HOME_SECTIONS_ENABLED)
            it.remove(Keys.HOME_COLUMNS)
            it.remove(Keys.HOME_TILE_SHAPE)
            it.remove(Keys.HOME_LABELS)
        }
    }

    /** Everything on the Downloads settings screen, as one value. */
    val downloadOptions: Flow<DownloadOptions> = context.dataStore.data.map { prefs ->
        DownloadOptions(
            wifiOnly = prefs[Keys.DL_WIFI_ONLY] ?: false,
            allowRoaming = prefs[Keys.DL_ROAMING] ?: true,
            askBeforeDownload = prefs[Keys.DL_ASK_BEFORE] ?: false,
            showProgressNotification = prefs[Keys.DL_NOTIFY_PROGRESS] ?: true,
            autoOpen = prefs[Keys.DL_AUTO_OPEN] ?: false,
            deleteBehavior = runCatching { DeleteBehavior.valueOf(prefs[Keys.DL_DELETE_BEHAVIOR].orEmpty()) }
                .getOrDefault(DeleteBehavior.ASK)
        )
    }

    suspend fun setDownloadWifiOnly(value: Boolean) = writeNonCancellable {
        context.dataStore.edit { it[Keys.DL_WIFI_ONLY] = value }
    }

    suspend fun setDownloadRoaming(value: Boolean) = writeNonCancellable {
        context.dataStore.edit { it[Keys.DL_ROAMING] = value }
    }

    suspend fun setDownloadAskBefore(value: Boolean) = writeNonCancellable {
        context.dataStore.edit { it[Keys.DL_ASK_BEFORE] = value }
    }

    suspend fun setDownloadNotifyProgress(value: Boolean) = writeNonCancellable {
        context.dataStore.edit { it[Keys.DL_NOTIFY_PROGRESS] = value }
    }

    suspend fun setDownloadAutoOpen(value: Boolean) = writeNonCancellable {
        context.dataStore.edit { it[Keys.DL_AUTO_OPEN] = value }
    }

    suspend fun setDownloadDeleteBehavior(value: DeleteBehavior) = writeNonCancellable {
        context.dataStore.edit { it[Keys.DL_DELETE_BEHAVIOR] = value.name }
    }

    suspend fun setLastActiveTabId(id: String) = writeNonCancellable {
        context.dataStore.edit { it[Keys.LAST_ACTIVE_TAB_ID] = id }
    }

    suspend fun setTheme(theme: AppTheme) = writeNonCancellable {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setHomePageUrl(url: String) = writeNonCancellable {
        context.dataStore.edit { it[Keys.HOME_PAGE_URL] = url }
    }

    suspend fun setSearchTemplate(template: String) = writeNonCancellable {
        context.dataStore.edit { it[Keys.SEARCH_TEMPLATE] = template }
    }

    private suspend fun writeNonCancellable(block: suspend () -> Unit) {
        withContext(NonCancellable) { block() }
    }

    companion object {
        /** Not a real network scheme — recognized by BrowserScreen to mean
         *  "render the native Home composable instead of a WebView". */
        const val HOME_SENTINEL = "surf://home"
        const val DEFAULT_SEARCH_TEMPLATE = "https://www.google.com/search?q=%s"
    }
}

/** An enum stored by name, falling back to [default] for a missing or unknown value. */
private inline fun <reified T : Enum<T>> String?.toEnumOr(default: T): T =
    if (this == null) default else runCatching { enumValueOf<T>(this) }.getOrDefault(default)
