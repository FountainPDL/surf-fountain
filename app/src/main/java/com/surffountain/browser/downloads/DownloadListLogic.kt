package com.surffountain.browser.downloads

import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

enum class DownloadFilter { ALL, ACTIVE, IMAGES, VIDEOS, AUDIO, DOCUMENTS, ARCHIVES, APPS, OTHER, FAILED }

enum class DownloadSort { NEWEST, OLDEST, NAME, SIZE, TYPE }

/**
 * One date header on the list, in the style Brave uses: a "Just now" bucket
 * for the last few minutes, then "Today - <date>", "Yesterday - <date>", and a
 * plain date for every older day.
 */
data class DateGroup(val kind: Kind, val epochDay: Long) {
    enum class Kind { JUST_NOW, TODAY, YESTERDAY, DAY }
}

/** What the Downloads page does when the user deletes something. */
enum class DeleteBehavior { ASK, LIST_ONLY, DELETE_FILE }

/** Everything the Downloads settings control. Defaults match the original behaviour. */
data class DownloadOptions(
    val wifiOnly: Boolean = false,
    val allowRoaming: Boolean = true,
    val askBeforeDownload: Boolean = false,
    val showProgressNotification: Boolean = true,
    /** Open a finished image, video, audio or document straight away (never apps or archives). */
    val autoOpen: Boolean = false,
    val deleteBehavior: DeleteBehavior = DeleteBehavior.ASK
)

/**
 * Searching, filtering, sorting and grouping of the Downloads list, kept free
 * of android.* so every rule is unit-tested.
 */
object DownloadListLogic {

    fun isActive(status: DownloadStatus): Boolean =
        status == DownloadStatus.RUNNING || status == DownloadStatus.PENDING || status == DownloadStatus.PAUSED

    fun categoryOf(item: DownloadEntity): DownloadCategory = DownloadCategory.of(item.fileName, item.mimeType)

    fun apply(
        items: List<DownloadEntity>,
        query: String,
        filter: DownloadFilter,
        sort: DownloadSort
    ): List<DownloadEntity> {
        val needle = query.trim().lowercase()
        val filtered = items.filter { item ->
            matchesFilter(item, filter) &&
                (needle.isEmpty() ||
                    item.fileName.lowercase().contains(needle) ||
                    item.url.lowercase().contains(needle))
        }
        return when (sort) {
            DownloadSort.NEWEST -> filtered.sortedByDescending { it.createdAt }
            DownloadSort.OLDEST -> filtered.sortedBy { it.createdAt }
            DownloadSort.NAME -> filtered.sortedBy { it.fileName.lowercase() }
            // Largest first; files of unknown size (-1) go last.
            DownloadSort.SIZE -> filtered.sortedByDescending { if (it.totalBytes < 0) Long.MIN_VALUE else it.totalBytes }
            DownloadSort.TYPE -> filtered.sortedWith(
                compareBy<DownloadEntity>({ categoryOf(it).ordinal }, { it.fileName.lowercase() })
            )
        }
    }

    private fun matchesFilter(item: DownloadEntity, filter: DownloadFilter): Boolean = when (filter) {
        DownloadFilter.ALL -> true
        DownloadFilter.ACTIVE -> isActive(item.status)
        DownloadFilter.FAILED -> item.status == DownloadStatus.FAILED
        DownloadFilter.IMAGES -> categoryOf(item) == DownloadCategory.IMAGE
        DownloadFilter.VIDEOS -> categoryOf(item) == DownloadCategory.VIDEO
        DownloadFilter.AUDIO -> categoryOf(item) == DownloadCategory.AUDIO
        DownloadFilter.DOCUMENTS -> categoryOf(item) == DownloadCategory.DOCUMENT
        DownloadFilter.ARCHIVES -> categoryOf(item) == DownloadCategory.ARCHIVE
        DownloadFilter.APPS -> categoryOf(item) == DownloadCategory.APP
        DownloadFilter.OTHER -> categoryOf(item) == DownloadCategory.OTHER
    }

    /** Downloads newer than this are listed under "Just now". */
    private const val JUST_NOW_MS = 5 * 60 * 1000L

    fun groupOf(timestamp: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): DateGroup {
        if (now - timestamp in 0 until JUST_NOW_MS) return DateGroup(DateGroup.Kind.JUST_NOW, 0)
        val day = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val daysAgo = java.time.temporal.ChronoUnit.DAYS.between(day, today)
        return when {
            daysAgo <= 0 -> DateGroup(DateGroup.Kind.TODAY, today.toEpochDay())
            daysAgo == 1L -> DateGroup(DateGroup.Kind.YESTERDAY, day.toEpochDay())
            else -> DateGroup(DateGroup.Kind.DAY, day.toEpochDay())
        }
    }

    /** "", "512 B", "340 KB", "12.4 MB", "1.25 GB". Unknown (negative) gives "". */
    fun formatSize(bytes: Long, locale: Locale = Locale.getDefault()): String {
        if (bytes < 0) return ""
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            bytes < 1024 -> "$bytes B"
            kb < 1024 -> String.format(locale, "%.0f KB", kb)
            mb < 1024 -> String.format(locale, "%.1f MB", mb)
            else -> String.format(locale, "%.2f GB", gb)
        }
    }

    fun hostOf(url: String): String =
        url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore(':')

    /** Characters that are not allowed in a file name on shared storage. */
    fun sanitizeFileName(name: String): String =
        name.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim('.', ' ')
}
