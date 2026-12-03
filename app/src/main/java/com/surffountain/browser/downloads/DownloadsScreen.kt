package com.surffountain.browser.downloads

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surffountain.browser.R
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import com.surffountain.browser.ui.components.SiteIcon
import com.surffountain.browser.ui.theme.FountainPurple
import com.surffountain.browser.ui.theme.PureWhite
import com.surffountain.browser.ui.util.AdaptiveContentWidth
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate
import java.time.ZoneId

/** One line in the list: a date header or a download. */
private sealed interface ListEntry {
    data class Header(val group: DateGroup) : ListEntry
    data class Item(val item: DownloadEntity) : ListEntry
}

/** Everything the per-file ⋮ menu can offer; which ones appear depends on the file's state. */
private enum class RowAction(@StringRes val label: Int) {
    OPEN(R.string.downloads_menu_open),
    OPEN_WITH(R.string.downloads_menu_open_with),
    SHARE_FILE(R.string.downloads_menu_share_file),
    SHARE_LINK(R.string.downloads_menu_share_link),
    COPY_LINK(R.string.downloads_menu_copy_link),
    RENAME(R.string.downloads_menu_rename),
    SOURCE_PAGE(R.string.downloads_menu_source_page),
    DOWNLOAD_AGAIN(R.string.downloads_menu_download_again),
    RETRY(R.string.downloads_menu_retry),
    CANCEL(R.string.downloads_menu_cancel),
    DETAILS(R.string.downloads_menu_details),
    SELECT(R.string.downloads_menu_select),
    REMOVE(R.string.downloads_remove_from_list),
    DELETE(R.string.downloads_delete_from_device)
}

private fun actionsFor(item: DownloadEntity, missing: Boolean): List<RowAction> {
    val hasPage = item.referrer != null
    return buildList {
        when {
            item.status == DownloadStatus.COMPLETE && !missing -> {
                add(RowAction.OPEN)
                add(RowAction.OPEN_WITH)
                add(RowAction.SHARE_FILE)
                add(RowAction.SHARE_LINK)
                add(RowAction.COPY_LINK)
                add(RowAction.RENAME)
                if (hasPage) add(RowAction.SOURCE_PAGE)
                add(RowAction.DOWNLOAD_AGAIN)
                add(RowAction.DETAILS)
                add(RowAction.SELECT)
                add(RowAction.REMOVE)
                add(RowAction.DELETE)
            }
            item.status == DownloadStatus.COMPLETE -> {
                add(RowAction.DOWNLOAD_AGAIN)
                add(RowAction.COPY_LINK)
                if (hasPage) add(RowAction.SOURCE_PAGE)
                add(RowAction.DETAILS)
                add(RowAction.REMOVE)
            }
            item.status == DownloadStatus.FAILED -> {
                add(RowAction.RETRY)
                add(RowAction.COPY_LINK)
                if (hasPage) add(RowAction.SOURCE_PAGE)
                add(RowAction.DETAILS)
                add(RowAction.REMOVE)
            }
            else -> {
                add(RowAction.CANCEL)
                add(RowAction.SHARE_LINK)
                add(RowAction.COPY_LINK)
                if (hasPage) add(RowAction.SOURCE_PAGE)
                add(RowAction.DETAILS)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val missing by viewModel.missingIds.collectAsStateWithLifecycle()
    val deleteBehavior by viewModel.deleteBehavior.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val searchFocus = remember { FocusRequester() }

    var searchOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var selectionOverflowOpen by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DownloadEntity?>(null) }
    var detailsTarget by remember { mutableStateOf<DownloadEntity?>(null) }
    var deleteTargetIds by remember { mutableStateOf<Set<Long>?>(null) }

    // A file deleted from the Files app is noticed when the user comes back here.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshFileState() }

    // "N removed · Undo". collectLatest so a newer removal replaces an older snackbar.
    LaunchedEffect(Unit) {
        viewModel.removedEvents.collectLatest { count ->
            val result = snackbarHostState.showSnackbar(
                message = resources.getQuantityString(R.plurals.downloads_removed, count, count),
                actionLabel = resources.getString(R.string.action_undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove()
        }
    }
    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { res ->
            Toast.makeText(context, resources.getString(res), Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(searchOpen) { if (searchOpen) searchFocus.requestFocus() }
    // A filter chip disappears when its last file goes; fall back to All.
    LaunchedEffect(ui.presentFilters, ui.filter) {
        if (ui.filter != DownloadFilter.ALL && ui.filter !in ui.presentFilters) viewModel.setFilter(DownloadFilter.ALL)
    }

    BackHandler(enabled = ui.isSelecting || searchOpen) {
        if (ui.isSelecting) {
            viewModel.clearSelection()
        } else {
            searchOpen = false
            viewModel.setQuery("")
        }
    }

    fun requestDelete(ids: Set<Long>) {
        when (deleteBehavior) {
            DeleteBehavior.ASK -> deleteTargetIds = ids
            DeleteBehavior.LIST_ONLY -> viewModel.removeFromList(ids)
            DeleteBehavior.DELETE_FILE -> viewModel.deleteFiles(ids)
        }
    }

    fun handleAction(action: RowAction, item: DownloadEntity) {
        when (action) {
            RowAction.OPEN -> openFile(context, item, chooser = false)
            RowAction.OPEN_WITH -> openFile(context, item, chooser = true)
            RowAction.SHARE_FILE -> shareFiles(context, listOf(item))
            RowAction.SHARE_LINK -> shareText(context, item.url)
            RowAction.COPY_LINK -> {
                copyText(context, item.url)
                toast(context, R.string.cd_copied)
            }
            RowAction.RENAME -> renameTarget = item
            RowAction.SOURCE_PAGE -> item.referrer?.let(onOpenUrl)
            RowAction.DETAILS -> detailsTarget = item
            RowAction.DOWNLOAD_AGAIN -> viewModel.downloadAgain(item)
            RowAction.RETRY -> viewModel.retry(item)
            RowAction.CANCEL -> viewModel.cancel(item)
            RowAction.SELECT -> viewModel.toggleSelected(item.id)
            RowAction.REMOVE -> viewModel.removeFromList(setOf(item.id))
            RowAction.DELETE -> requestDelete(setOf(item.id))
        }
    }

    renameTarget?.let { item ->
        FileNameDialog(
            title = stringResource(R.string.downloads_menu_rename),
            initialName = item.fileName,
            confirmLabel = stringResource(R.string.downloads_menu_rename),
            onConfirm = { name ->
                viewModel.rename(item, name)
                renameTarget = null
            },
            onDismiss = { renameTarget = null }
        )
    }
    detailsTarget?.let { item ->
        DetailsDialog(
            item = item,
            missing = item.id in missing,
            onCopyLink = {
                copyText(context, item.url)
                toast(context, R.string.cd_copied)
            },
            onDismiss = { detailsTarget = null }
        )
    }
    deleteTargetIds?.let { ids ->
        DeleteDialog(
            count = ids.size,
            onRemoveFromList = {
                viewModel.removeFromList(ids)
                deleteTargetIds = null
            },
            onDeleteFiles = {
                viewModel.deleteFiles(ids)
                deleteTargetIds = null
            },
            onDismiss = { deleteTargetIds = null }
        )
    }
    if (showSort) {
        SortDialog(
            current = ui.sort,
            onSelect = {
                viewModel.setSort(it)
                showSort = false
            },
            onDismiss = { showSort = false }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            when {
                ui.isSelecting -> TopAppBar(
                    title = {
                        Text(resources.getQuantityString(R.plurals.downloads_selected, ui.selection.size, ui.selection.size))
                    },
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        IconButton(onClick = viewModel::selectAllVisible) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = stringResource(R.string.cd_select_all))
                        }
                        IconButton(onClick = {
                            shareFiles(
                                context,
                                ui.items.filter { it.id in ui.selection && it.status == DownloadStatus.COMPLETE }
                            )
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.menu_share))
                        }
                        IconButton(onClick = { requestDelete(ui.selection) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                        Box {
                            IconButton(onClick = { selectionOverflowOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = selectionOverflowOpen,
                                onDismissRequest = { selectionOverflowOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_remove_from_list)) },
                                    onClick = {
                                        selectionOverflowOpen = false
                                        viewModel.removeFromList(ui.selection)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_menu_retry)) },
                                    onClick = {
                                        selectionOverflowOpen = false
                                        viewModel.retryFailedInSelection()
                                    }
                                )
                            }
                        }
                    }
                )
                searchOpen -> TopAppBar(
                    title = {
                        TextField(
                            value = ui.query,
                            onValueChange = viewModel::setQuery,
                            singleLine = true,
                            placeholder = { Text(stringResource(R.string.downloads_search_hint)) },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            trailingIcon = {
                                if (ui.query.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setQuery("") }) {
                                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_clear))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().focusRequester(searchFocus)
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            searchOpen = false
                            viewModel.setQuery("")
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    }
                )
                else -> TopAppBar(
                    title = { Text(stringResource(R.string.downloads_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.downloads_settings_title))
                        }
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.downloads_search_hint))
                        }
                        Box {
                            IconButton(onClick = { overflowOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = null)
                            }
                            DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_sort_title)) },
                                    onClick = { overflowOpen = false; showSort = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_menu_select)) },
                                    enabled = ui.items.isNotEmpty(),
                                    onClick = { overflowOpen = false; viewModel.selectAllVisible() }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_remove_completed)) },
                                    onClick = { overflowOpen = false; viewModel.removeCompleted() }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_remove_failed)) },
                                    onClick = { overflowOpen = false; viewModel.removeFailed() }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_remove_all)) },
                                    onClick = { overflowOpen = false; viewModel.removeAllFromList() }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_open_folder)) },
                                    onClick = {
                                        overflowOpen = false
                                        if (!DownloadFiles.openSystemDownloads(context)) {
                                            toast(context, R.string.download_open_failed)
                                        }
                                    }
                                )
                            }
                        }
                    }
                )
            }
        }
    ) { padding ->
        AdaptiveContentWidth(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                StorageLine(completedBytes = ui.completedBytes, activeCount = ui.activeCount)
                HorizontalDivider()
                if (ui.totalCount > 0) {
                    FilterRow(
                        selected = ui.filter,
                        present = ui.presentFilters,
                        onSelect = viewModel::setFilter
                    )
                }
                when {
                    ui.totalCount == 0 -> EmptyMessage(stringResource(R.string.downloads_empty))
                    ui.items.isEmpty() -> EmptyMessage(stringResource(R.string.downloads_no_results))
                    else -> DownloadList(
                        ui = ui,
                        progress = progress,
                        missing = missing,
                        onClick = { item ->
                            when {
                                ui.isSelecting -> viewModel.toggleSelected(item.id)
                                item.status == DownloadStatus.COMPLETE && item.id !in missing ->
                                    openFile(context, item, chooser = false)
                                item.status == DownloadStatus.COMPLETE ->
                                    toast(context, R.string.download_file_missing)
                                else -> detailsTarget = item
                            }
                        },
                        onLongClick = { item -> viewModel.toggleSelected(item.id) },
                        onSwipeRemove = { item -> viewModel.removeFromList(setOf(item.id)) },
                        onAction = ::handleAction
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageLine(completedBytes: Long, activeCount: Int) {
    val total = remember { DownloadFiles.totalStorageBytes() }
    val used = DownloadListLogic.formatSize(completedBytes)
    val storage = if (total > 0) {
        stringResource(R.string.downloads_storage_using, used, DownloadListLogic.formatSize(total))
    } else {
        stringResource(R.string.downloads_storage_used, used)
    }
    val text = if (activeCount > 0) {
        stringResource(R.string.downloads_active_count, activeCount) + "  •  " + storage
    } else {
        storage
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
private fun FilterRow(selected: DownloadFilter, present: Set<DownloadFilter>, onSelect: (DownloadFilter) -> Unit) {
    val chips = listOf(DownloadFilter.ALL) + DownloadFilter.entries.filter { it != DownloadFilter.ALL && it in present }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        items(chips, key = { it.name }) { chip ->
            val isSelected = chip == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(chip) },
                label = { Text(stringResource(filterLabel(chip))) },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                }
            )
        }
    }
}

private fun filterLabel(filter: DownloadFilter): Int = when (filter) {
    DownloadFilter.ALL -> R.string.cd_filter_all
    DownloadFilter.ACTIVE -> R.string.downloads_filter_active
    DownloadFilter.IMAGES -> R.string.downloads_filter_images
    DownloadFilter.VIDEOS -> R.string.downloads_filter_videos
    DownloadFilter.AUDIO -> R.string.downloads_filter_audio
    DownloadFilter.DOCUMENTS -> R.string.downloads_filter_documents
    DownloadFilter.ARCHIVES -> R.string.downloads_filter_archives
    DownloadFilter.APPS -> R.string.downloads_filter_apps
    DownloadFilter.OTHER -> R.string.downloads_filter_other
    DownloadFilter.FAILED -> R.string.downloads_filter_failed
}

@Composable
private fun EmptyMessage(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DownloadList(
    ui: DownloadsUiState,
    progress: Map<Long, DownloadSnapshot>,
    missing: Set<Long>,
    onClick: (DownloadEntity) -> Unit,
    onLongClick: (DownloadEntity) -> Unit,
    onSwipeRemove: (DownloadEntity) -> Unit,
    onAction: (RowAction, DownloadEntity) -> Unit
) {
    // Date headers only make sense when the list is in date order.
    val entries = remember(ui.items, ui.sort) {
        val byDate = ui.sort == DownloadSort.NEWEST || ui.sort == DownloadSort.OLDEST
        val now = System.currentTimeMillis()
        val result = ArrayList<ListEntry>(ui.items.size + 8)
        var lastGroup: DateGroup? = null
        for (item in ui.items) {
            if (byDate) {
                val group = DownloadListLogic.groupOf(item.createdAt, now)
                if (group != lastGroup) {
                    result += ListEntry.Header(group)
                    lastGroup = group
                }
            }
            result += ListEntry.Item(item)
        }
        result
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(
            entries,
            key = {
                when (it) {
                    is ListEntry.Header -> "h-${it.group.kind}-${it.group.epochDay}"
                    is ListEntry.Item -> it.item.id
                }
            }
        ) { entry ->
            when (entry) {
                is ListEntry.Header -> Text(
                    text = groupLabel(entry.group),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
                )
                is ListEntry.Item -> DownloadRow(
                    item = entry.item,
                    snapshot = progress[entry.item.systemDownloadId],
                    missing = entry.item.id in missing,
                    selected = entry.item.id in ui.selection,
                    selectionMode = ui.isSelecting,
                    onClick = { onClick(entry.item) },
                    onLongClick = { onLongClick(entry.item) },
                    onSwipeRemove = { onSwipeRemove(entry.item) },
                    onAction = { action -> onAction(action, entry.item) },
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}

@Composable
private fun groupLabel(group: DateGroup): String {
    val context = LocalContext.current
    val date = remember(group) {
        val millis = LocalDate.ofEpochDay(group.epochDay).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        DateUtils.formatDateTime(
            context, millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH
        )
    }
    return when (group.kind) {
        DateGroup.Kind.JUST_NOW -> stringResource(R.string.downloads_group_just_now)
        DateGroup.Kind.TODAY -> stringResource(R.string.downloads_group_today, date)
        DateGroup.Kind.YESTERDAY -> stringResource(R.string.downloads_group_yesterday, date)
        DateGroup.Kind.DAY -> date
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun DownloadRow(
    item: DownloadEntity,
    snapshot: DownloadSnapshot?,
    missing: Boolean,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSwipeRemove: () -> Unit,
    onAction: (RowAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) colors.secondaryContainer else colors.surface,
        animationSpec = tween(180),
        label = "rowSelection"
    )
    // Swipe left to take the entry off the list. Undo is offered, and the file stays.
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onSwipeRemove()
                true
            } else {
                false
            }
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = !selectionMode,
        modifier = modifier,
        backgroundContent = {
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.errorContainer)
                    .padding(horizontal = 24.dp)
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.downloads_remove_from_list),
                    tint = colors.onErrorContainer
                )
            }
        }
    ) {
        ListItem(
            modifier = Modifier.combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            ),
            colors = ListItemDefaults.colors(containerColor = container),
            leadingContent = {
                if (selectionMode) {
                    Checkbox(checked = selected, onCheckedChange = null)
                } else {
                    FileBadge(item)
                }
            },
            headlineContent = {
                Text(item.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis)
            },
            supportingContent = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val problem = missing || item.status == DownloadStatus.FAILED
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SiteIcon(url = item.referrer ?: item.url, size = 14.dp)
                        Text(
                            text = statusLine(item, snapshot, missing),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (problem) colors.error else colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                    if (item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.PENDING) {
                        DownloadProgressBar(percent = snapshot?.percent ?: -1)
                    }
                }
            },
            trailingContent = {
                if (!selectionMode) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.downloads_menu_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            actionsFor(item, missing).forEach { action ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(action.label),
                                            color = if (action == RowAction.DELETE) colors.error else Color.Unspecified
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onAction(action)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        )
    }
}

/** "26.68 MB • example.com", or a problem / progress description instead. */
@Composable
private fun statusLine(item: DownloadEntity, snapshot: DownloadSnapshot?, missing: Boolean): String {
    val host = DownloadListLogic.hostOf(item.url)
    val size = DownloadListLogic.formatSize(item.totalBytes)
    return when {
        missing -> stringResource(R.string.downloads_file_missing)
        item.status == DownloadStatus.FAILED -> failureText(item.failureReason)
        item.status == DownloadStatus.PAUSED -> pausedText(snapshot?.reason ?: 0)
        item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.PENDING -> {
            val percent = snapshot?.percent ?: -1
            if (percent >= 0) {
                stringResource(R.string.download_in_progress_percent, percent)
            } else {
                stringResource(R.string.download_in_progress)
            }
        }
        else -> listOf(size, host).filter { it.isNotBlank() }.joinToString("  •  ")
    }
}

@Composable
private fun FileBadge(item: DownloadEntity) {
    val extension = item.fileName.substringAfterLast('.', "").take(4).uppercase().ifBlank { "?" }
    val failed = item.status == DownloadStatus.FAILED
    val color by animateColorAsState(
        targetValue = if (failed) MaterialTheme.colorScheme.error else FountainPurple.copy(alpha = 0.85f),
        animationSpec = tween(300),
        label = "badgeColor"
    )
    Box(
        modifier = Modifier.size(44.dp).background(color, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(text = extension, style = MaterialTheme.typography.labelSmall, color = PureWhite)
    }
}

/** Eases toward each new percentage; shows an indeterminate bar until the size is known. */
@Composable
private fun DownloadProgressBar(percent: Int) {
    val barModifier = Modifier.fillMaxWidth().padding(top = 6.dp)
    if (percent < 0) {
        LinearProgressIndicator(modifier = barModifier)
    } else {
        val animated by animateFloatAsState(
            targetValue = percent / 100f,
            animationSpec = tween(400),
            label = "downloadProgress"
        )
        LinearProgressIndicator(progress = { animated }, modifier = barModifier)
    }
}

// ---- actions that need a Context ------------------------------------------------

private fun toast(context: Context, @StringRes message: Int) {
    Toast.makeText(context, context.getString(message), Toast.LENGTH_SHORT).show()
}

private fun openFile(context: Context, item: DownloadEntity, chooser: Boolean) {
    val uri = DownloadFiles.contentUri(context, item)
    if (uri == null) {
        toast(context, R.string.download_file_missing)
        return
    }
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, DownloadFiles.mimeType(item))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(if (chooser) Intent.createChooser(view, null) else view)
    } catch (_: ActivityNotFoundException) {
        toast(context, R.string.download_open_failed)
    } catch (_: SecurityException) {
        toast(context, R.string.download_open_failed)
    }
}

private fun shareFiles(context: Context, items: List<DownloadEntity>) {
    val uris = items.mapNotNull { DownloadFiles.contentUri(context, it) }
    if (uris.isEmpty()) {
        toast(context, R.string.download_file_missing)
        return
    }
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    intent.type = if (items.size == 1) DownloadFiles.mimeType(items[0]) else "*/*"
    val clip = ClipData.newRawUri("files", uris[0])
    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    intent.clipData = clip
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
}

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("URL", text))
}
