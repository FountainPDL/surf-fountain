package com.surffountain.browser

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surffountain.browser.browser.BrowserViewModel
import com.surffountain.browser.data.cache.FaviconCache
import com.surffountain.browser.data.preferences.AppTheme
import com.surffountain.browser.settings.SettingsViewModel
import com.surffountain.browser.ui.components.LocalFaviconLoader
import com.surffountain.browser.ui.navigation.SurfFountainNavGraph
import com.surffountain.browser.ui.theme.SurfFountainTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The one and only Activity. Everything else is a Compose destination in
 * SurfFountainNavGraph — see that file's kdoc for how BrowserViewModel
 * ends up shared across all of them.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // Same instance the nav graph gets from hiltViewModel(): both are scoped
    // to this Activity.
    private val browserViewModel: BrowserViewModel by viewModels()

    /** Supplies site icons to every screen through LocalFaviconLoader. */
    @Inject
    lateinit var faviconCache: FaviconCache

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate() per the splashscreen library's
        // documented order.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // A link tapped in another app. Skipped when the Activity is being
        // recreated, so a rotation does not open the same link twice.
        if (savedInstanceState == null) handleViewIntent(intent)

        setContent {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val theme by settingsViewModel.theme.collectAsStateWithLifecycle()
            val darkTheme = when (theme) {
                AppTheme.SYSTEM -> isSystemInDarkTheme()
                AppTheme.LIGHT -> false
                AppTheme.DARK -> true
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
                onResult = { /* download notifications just work if granted; nothing breaks if not */ }
            )
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            SurfFountainTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(LocalFaviconLoader provides faviconCache) {
                    SurfFountainNavGraph()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    /** Opens an http(s) link from another app in a new tab. */
    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val url = intent.dataString ?: return
        if (url.startsWith("https://") || url.startsWith("http://")) {
            browserViewModel.openExternalUrl(url)
        }
    }
}
