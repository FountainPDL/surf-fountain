package com.surffountain.browser.downloads

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.surffountain.browser.R
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus

/** Edit a file's name; the part before the extension is pre-selected. Shared by Rename and the pre-download prompt. */
@Composable
fun FileNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null
) {
    var value by remember {
        val dot = initialName.lastIndexOf('.')
        val end = if (dot > 0) dot else initialName.length
        mutableStateOf(TextFieldValue(initialName, TextRange(0, end)))
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val cleaned = DownloadListLogic.sanitizeFileName(value.text)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.downloads_file_name)) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(cleaned) }, enabled = cleaned.isNotEmpty()) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/** Delete / remove choice, in the spirit of Firefox's: the list entry and the file are separate things. */
@Composable
fun DeleteDialog(
    count: Int,
    onRemoveFromList: () -> Unit,
    onDeleteFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val resources = LocalResources.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(resources.getQuantityString(R.plurals.downloads_delete_title, count, count)) },
        text = { Text(stringResource(R.string.downloads_delete_body)) },
        confirmButton = {
            TextButton(onClick = onDeleteFiles) {
                Text(stringResource(R.string.downloads_delete_from_device), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRemoveFromList) { Text(stringResource(R.string.downloads_remove_from_list)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    )
}

@Composable
fun SortDialog(current: DownloadSort, onSelect: (DownloadSort) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_sort_title)) },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                DownloadSort.entries.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = option == current, role = Role.RadioButton) { onSelect(option) }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(selected = option == current, onClick = null)
                        Text(
                            stringResource(sortLabel(option)),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

/** Everything known about one download. Long values (URLs) can be selected and copied. */
@Composable
fun DetailsDialog(
    item: DownloadEntity,
    missing: Boolean,
    onCopyLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val category = DownloadListLogic.categoryOf(item)
    val statusText = when {
        missing -> stringResource(R.string.downloads_file_missing)
        item.status == DownloadStatus.FAILED -> failureText(item.failureReason)
        item.status == DownloadStatus.COMPLETE -> stringResource(R.string.downloads_status_complete)
        item.status == DownloadStatus.PAUSED -> stringResource(R.string.download_paused)
        else -> stringResource(R.string.download_in_progress)
    }
    val whenText = DateUtils.formatDateTime(
        context, item.createdAt,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_details_title)) },
        text = {
            SelectionContainer {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    DetailRow(stringResource(R.string.downloads_file_name), item.fileName)
                    DetailRow(stringResource(R.string.downloads_detail_type), categoryLabel(category) + (item.mimeType?.let { " ($it)" } ?: ""))
                    DetailRow(stringResource(R.string.downloads_detail_size), DownloadListLogic.formatSize(item.totalBytes).ifBlank { "—" })
                    DetailRow(stringResource(R.string.downloads_detail_status), statusText)
                    DetailRow(stringResource(R.string.downloads_detail_source), item.url)
                    item.referrer?.let { DetailRow(stringResource(R.string.downloads_detail_page), it) }
                    DetailRow(stringResource(R.string.downloads_detail_saved_in), stringResource(R.string.downloads_folder_name))
                    DetailRow(stringResource(R.string.downloads_detail_date), whenText)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
        dismissButton = {
            TextButton(onClick = onCopyLink) { Text(stringResource(R.string.downloads_menu_copy_link)) }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The optional "ask before downloading" prompt (Samsung Internet / Chrome style). */
@Composable
fun DownloadConfirmDialog(
    url: String,
    suggestedName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    FileNameDialog(
        title = stringResource(R.string.downloads_confirm_title),
        initialName = suggestedName,
        confirmLabel = stringResource(R.string.downloads_confirm_button),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        subtitle = DownloadListLogic.hostOf(url)
    )
}

// ---- shared labels -----------------------------------------------------------

fun sortLabel(sort: DownloadSort): Int = when (sort) {
    DownloadSort.NEWEST -> R.string.downloads_sort_newest
    DownloadSort.OLDEST -> R.string.downloads_sort_oldest
    DownloadSort.NAME -> R.string.downloads_sort_name
    DownloadSort.SIZE -> R.string.downloads_sort_size
    DownloadSort.TYPE -> R.string.downloads_sort_type
}

@Composable
fun categoryLabel(category: DownloadCategory): String = stringResource(
    when (category) {
        DownloadCategory.IMAGE -> R.string.cd_type_image
        DownloadCategory.VIDEO -> R.string.cd_type_video
        DownloadCategory.AUDIO -> R.string.cd_type_audio
        DownloadCategory.DOCUMENT -> R.string.cd_type_document
        DownloadCategory.ARCHIVE -> R.string.cd_type_archive
        DownloadCategory.APP -> R.string.downloads_type_app
        DownloadCategory.OTHER -> R.string.downloads_type_other
    }
)

@Composable
fun failureText(reason: Int?): String {
    val failure = DownloadFailure.fromReason(reason)
    return when (failure.kind) {
        DownloadFailure.Kind.NO_SPACE -> stringResource(R.string.downloads_fail_no_space)
        DownloadFailure.Kind.NETWORK -> stringResource(R.string.downloads_fail_network)
        DownloadFailure.Kind.SERVER ->
            if (failure.httpCode != null) {
                stringResource(R.string.downloads_fail_server_code, failure.httpCode)
            } else {
                stringResource(R.string.downloads_fail_server)
            }
        DownloadFailure.Kind.FILE_ERROR -> stringResource(R.string.downloads_fail_file)
        DownloadFailure.Kind.CANNOT_RESUME -> stringResource(R.string.downloads_fail_resume)
        DownloadFailure.Kind.ALREADY_EXISTS -> stringResource(R.string.downloads_fail_exists)
        DownloadFailure.Kind.TOO_MANY_REDIRECTS -> stringResource(R.string.downloads_fail_redirects)
        DownloadFailure.Kind.UNKNOWN -> stringResource(R.string.download_status_failed)
    }
}

@Composable
fun pausedText(reason: Int): String = stringResource(
    when (PausedReason.fromReason(reason)) {
        PausedReason.WAITING_TO_RETRY -> R.string.downloads_paused_retry
        PausedReason.WAITING_FOR_NETWORK -> R.string.downloads_paused_network
        PausedReason.WAITING_FOR_WIFI -> R.string.downloads_paused_wifi
        PausedReason.UNKNOWN -> R.string.download_paused
    }
)
