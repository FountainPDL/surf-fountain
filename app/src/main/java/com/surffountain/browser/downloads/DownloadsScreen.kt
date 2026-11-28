package com.surffountain.browser.downloads

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surffountain.browser.R
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import com.surffountain.browser.ui.theme.FountainPurple
import com.surffountain.browser.ui.theme.PureWhite
import com.surffountain.browser.ui.util.AdaptiveContentWidth
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.downloads_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        AdaptiveContentWidth(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (downloads.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.downloads_empty), style = MaterialTheme.typography.titleMedium)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(downloads, key = { it.id }) { download ->
                        DownloadRow(
                            download = download,
                            snapshot = progress[download.systemDownloadId],
                            onOpen = { openDownload(context, download) },
                            onDelete = { viewModel.delete(download.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    download: DownloadEntity,
    snapshot: DownloadSnapshot?,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    ListItem(
        modifier = Modifier.clickable(enabled = download.status == DownloadStatus.COMPLETE, onClick = onOpen),
        leadingContent = { FileBadge(download.fileName) },
        headlineContent = {
            Text(download.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(statusLabel(download, snapshot), style = MaterialTheme.typography.bodySmall)
        },
        trailingContent = {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        }
    )
}

@Composable
private fun FileBadge(fileName: String) {
    val extension = fileName.substringAfterLast('.', "").take(4).uppercase().ifBlank { "?" }
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(FountainPurple.copy(alpha = 0.85f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(text = extension, style = MaterialTheme.typography.labelSmall, color = PureWhite)
    }
}

@Composable
private fun statusLabel(download: DownloadEntity, snapshot: DownloadSnapshot?): String {
    return when (download.status) {
        DownloadStatus.RUNNING, DownloadStatus.PENDING -> {
            val percent = snapshot?.percent ?: -1
            if (percent >= 0) {
                stringResource(R.string.download_in_progress_percent, percent)
            } else {
                stringResource(R.string.download_in_progress)
            }
        }
        DownloadStatus.PAUSED -> stringResource(R.string.download_paused)
        DownloadStatus.FAILED -> stringResource(R.string.download_status_failed)
        DownloadStatus.COMPLETE -> formatSize(download.totalBytes) + " • " + formatDate(download.createdAt)
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 0) return ""
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    return "%.1f MB".format(kb / 1024.0)
}

private fun formatDate(timestamp: Long): String {
    val date = Date(timestamp)
    val today = Calendar.getInstance()
    val target = Calendar.getInstance().apply { time = date }
    return when {
        isSameDay(today, target) -> "Today"
        isSameDay(today.apply { add(Calendar.DAY_OF_YEAR, -1) }, target) -> "Yesterday"
        else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(date)
    }
}

private fun isSameDay(a: Calendar, b: Calendar): Boolean =
    a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

/**
 * Opens a finished download. The system DownloadManager's own content URI is
 * used rather than the stored file:// URI: handing a file:// URI to another
 * app throws FileUriExposedException on modern Android, which crashed the app
 * the moment a finished download was tapped.
 */
private fun openDownload(context: Context, download: DownloadEntity) {
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val uri = manager.getUriForDownloadedFile(download.systemDownloadId)
    if (uri == null) {
        Toast.makeText(context, context.getString(R.string.download_file_missing), Toast.LENGTH_LONG).show()
        return
    }
    val mime = manager.getMimeTypeForDownloadedFile(download.systemDownloadId)
        ?: download.mimeType
        ?: "*/*"
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.download_open_failed), Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, context.getString(R.string.download_open_failed), Toast.LENGTH_LONG).show()
    }
}
