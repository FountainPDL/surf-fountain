package com.surffountain.browser.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.surffountain.browser.R
import com.surffountain.browser.data.preferences.SettingsDataStore
import com.surffountain.browser.ui.util.AdaptiveContentWidth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadSettingsViewModel @Inject constructor(
    private val store: SettingsDataStore
) : ViewModel() {

    val options: StateFlow<DownloadOptions> = store.downloadOptions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadOptions())

    fun setAskBefore(value: Boolean) {
        viewModelScope.launch { store.setDownloadAskBefore(value) }
    }

    fun setAutoOpen(value: Boolean) {
        viewModelScope.launch { store.setDownloadAutoOpen(value) }
    }

    fun setProgressNotification(value: Boolean) {
        viewModelScope.launch { store.setDownloadNotifyProgress(value) }
    }

    fun setWifiOnly(value: Boolean) {
        viewModelScope.launch { store.setDownloadWifiOnly(value) }
    }

    fun setRoaming(value: Boolean) {
        viewModelScope.launch { store.setDownloadRoaming(value) }
    }

    fun setDeleteBehavior(value: DeleteBehavior) {
        viewModelScope.launch { store.setDownloadDeleteBehavior(value) }
    }
}

/** Downloads settings as a stack of rounded cards with switches. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSettingsScreen(
    onBack: () -> Unit,
    viewModel: DownloadSettingsViewModel = hiltViewModel()
) {
    val options by viewModel.options.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.downloads_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        AdaptiveContentWidth(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                // Tapping the location opens the system's own Downloads app.
                SettingCard(modifier = Modifier.clickable { DownloadFiles.openSystemDownloads(context) }) {
                    Text(stringResource(R.string.downloads_setting_location), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.downloads_folder_name) + "  " + DownloadFiles.downloadsPath(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SwitchCard(
                    title = stringResource(R.string.downloads_setting_ask),
                    summary = stringResource(R.string.downloads_setting_ask_summary),
                    checked = options.askBeforeDownload,
                    onChange = viewModel::setAskBefore
                )
                SwitchCard(
                    title = stringResource(R.string.downloads_setting_auto_open),
                    summary = stringResource(R.string.downloads_setting_auto_open_summary),
                    checked = options.autoOpen,
                    onChange = viewModel::setAutoOpen
                )
                SwitchCard(
                    title = stringResource(R.string.downloads_setting_progress),
                    summary = stringResource(R.string.downloads_setting_progress_summary),
                    checked = options.showProgressNotification,
                    onChange = viewModel::setProgressNotification
                )
                SwitchCard(
                    title = stringResource(R.string.downloads_setting_wifi_only),
                    summary = stringResource(R.string.downloads_setting_wifi_only_summary),
                    checked = options.wifiOnly,
                    onChange = viewModel::setWifiOnly
                )
                SwitchCard(
                    title = stringResource(R.string.downloads_setting_roaming),
                    summary = stringResource(R.string.downloads_setting_roaming_summary),
                    checked = options.allowRoaming,
                    onChange = viewModel::setRoaming
                )
                DeleteBehaviorCard(selected = options.deleteBehavior, onSelect = viewModel::setDeleteBehavior)
                Text(
                    text = stringResource(R.string.downloads_setting_engine_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            content()
        }
    }
}

@Composable
private fun SwitchCard(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingCard(modifier = Modifier.clickable { onChange(!checked) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun DeleteBehaviorCard(selected: DeleteBehavior, onSelect: (DeleteBehavior) -> Unit) {
    SettingCard {
        Text(stringResource(R.string.downloads_setting_delete), style = MaterialTheme.typography.bodyLarge)
        Column(modifier = Modifier.selectableGroup().padding(top = 4.dp)) {
            DeleteBehavior.entries.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(selected = option == selected, role = Role.RadioButton) { onSelect(option) }
                        .padding(vertical = 6.dp)
                ) {
                    RadioButton(selected = option == selected, onClick = null)
                    Text(
                        stringResource(
                            when (option) {
                                DeleteBehavior.ASK -> R.string.downloads_delete_ask
                                DeleteBehavior.LIST_ONLY -> R.string.downloads_remove_from_list
                                DeleteBehavior.DELETE_FILE -> R.string.downloads_delete_from_device
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            }
        }
    }
}
