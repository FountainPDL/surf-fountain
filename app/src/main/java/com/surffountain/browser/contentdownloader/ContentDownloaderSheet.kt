package com.surffountain.browser.contentdownloader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.surffountain.browser.R

/**
 * The "Download Content" bottom sheet: every asset the scanner found on the
 * current page, filterable by type, with per-item Open / Copy URL and batch
 * Download / Share links for whatever is ticked.
 *
 * Honest limits (also stated in the app's docs): no thumbnail preview yet —
 * "Open" loads the asset in a new tab, which previews images/video/audio
 * natively — and data:/blob: items are counted but cannot be downloaded.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentDownloaderSheet(
    state: ContentScanState,
    onDismiss: () -> Unit,
    onDownload: (List<PageAsset>) -> Unit,
    onShareLinks: (List<PageAsset>) -> Unit,
    onOpen: (PageAsset) -> Unit,
    onCopy: (PageAsset) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        when (state) {
            ContentScanState.Scanning -> CenteredMessage(stringResource(R.string.cd_scanning), showSpinner = true)
            ContentScanState.Failed -> CenteredMessage(stringResource(R.string.cd_failed), showSpinner = false)
            is ContentScanState.Ready -> ReadyContent(
                result = state.result,
                onDownload = onDownload,
                onShareLinks = onShareLinks,
                onOpen = onOpen,
                onCopy = onCopy
            )
        }
    }
}

@Composable
private fun CenteredMessage(message: String, showSpinner: Boolean) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (showSpinner) {
                CircularProgressIndicator()
                Box(modifier = Modifier.padding(top = 16.dp))
            }
            Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ReadyContent(
    result: ScanResult,
    onDownload: (List<PageAsset>) -> Unit,
    onShareLinks: (List<PageAsset>) -> Unit,
    onOpen: (PageAsset) -> Unit,
    onCopy: (PageAsset) -> Unit
) {
    var filter by remember(result) { mutableStateOf<AssetType?>(null) }
    var selected by remember(result) { mutableStateOf(setOf<String>()) }
    val visible = remember(result, filter) { result.assets.filter { filter == null || it.type == filter } }
    val typesPresent = remember(result) { result.assets.map { it.type }.distinct() }
    val selectedAssets = result.assets.filter { it.url in selected }

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(
            text = stringResource(R.string.cd_title, result.assets.size),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (result.skippedInline > 0) {
            Text(
                text = stringResource(R.string.cd_skipped_inline, result.skippedInline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (result.assets.isEmpty()) {
            Text(
                text = stringResource(R.string.cd_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = filter == null,
                        onClick = { filter = null },
                        label = { Text(stringResource(R.string.cd_filter_all)) }
                    )
                }
                items(typesPresent) { type ->
                    FilterChip(
                        selected = filter == type,
                        onClick = { filter = type },
                        label = { Text(typeLabel(type)) }
                    )
                }
            }

            val allVisibleSelected = visible.isNotEmpty() && visible.all { it.url in selected }
            TextButton(
                onClick = {
                    val urls = visible.map { it.url }
                    selected = if (allVisibleSelected) selected - urls.toSet() else selected + urls
                },
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Text(stringResource(if (allVisibleSelected) R.string.cd_select_none else R.string.cd_select_all))
            }

            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(visible, key = { it.url }) { asset ->
                    ListItem(
                        leadingContent = {
                            Checkbox(checked = asset.url in selected, onCheckedChange = null)
                        },
                        headlineContent = {
                            Text(asset.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text(
                                text = typeLabel(asset.type) + " • " + asset.host,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingContent = {
                            Row {
                                TextButton(onClick = { onOpen(asset) }) { Text(stringResource(R.string.cd_open)) }
                                TextButton(onClick = { onCopy(asset) }) { Text(stringResource(R.string.cd_copy_url)) }
                            }
                        },
                        modifier = Modifier.clickable {
                            selected = if (asset.url in selected) selected - asset.url else selected + asset.url
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onShareLinks(selectedAssets) },
                    enabled = selectedAssets.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.cd_share_links))
                }
                Button(
                    onClick = { onDownload(selectedAssets) },
                    enabled = selectedAssets.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.cd_download_selected, selectedAssets.size))
                }
            }
        }
    }
}

@Composable
private fun typeLabel(type: AssetType): String = stringResource(
    when (type) {
        AssetType.IMAGE -> R.string.cd_type_image
        AssetType.VIDEO -> R.string.cd_type_video
        AssetType.AUDIO -> R.string.cd_type_audio
        AssetType.DOCUMENT -> R.string.cd_type_document
        AssetType.CODE -> R.string.cd_type_code
        AssetType.FONT -> R.string.cd_type_font
        AssetType.ARCHIVE -> R.string.cd_type_archive
        AssetType.OTHER -> R.string.cd_type_other
    }
)
