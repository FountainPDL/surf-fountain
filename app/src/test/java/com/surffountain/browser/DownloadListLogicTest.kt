package com.surffountain.browser

import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.DownloadStatus
import com.surffountain.browser.downloads.DateGroup
import com.surffountain.browser.downloads.DownloadCategory
import com.surffountain.browser.downloads.DownloadFailure
import com.surffountain.browser.downloads.DownloadFilter
import com.surffountain.browser.downloads.DownloadListLogic
import com.surffountain.browser.downloads.DownloadSort
import com.surffountain.browser.downloads.PausedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class DownloadListLogicTest {

    private fun item(
        id: Long,
        name: String,
        status: DownloadStatus = DownloadStatus.COMPLETE,
        size: Long = 100,
        at: Long = id,
        mime: String? = null,
        url: String = "https://example.com/$name"
    ) = DownloadEntity(
        id = id, systemDownloadId = id, url = url, fileName = name, mimeType = mime,
        status = status, totalBytes = size, createdAt = at
    )

    private val items = listOf(
        item(1, "holiday.JPG", size = 3_000_000, at = 10),
        item(2, "report.pdf", size = 500_000, at = 30),
        item(3, "movie.mp4", status = DownloadStatus.RUNNING, size = -1, at = 20),
        item(4, "setup.apk", status = DownloadStatus.FAILED, size = 9_000_000, at = 5),
        item(5, "notes", mime = "text/plain", size = 10, at = 40)
    )

    @Test
    fun categoryUsesExtensionThenMime() {
        assertEquals(DownloadCategory.IMAGE, DownloadCategory.of("a.PNG", null))
        assertEquals(DownloadCategory.APP, DownloadCategory.of("x.apk", "application/octet-stream"))
        assertEquals(DownloadCategory.DOCUMENT, DownloadCategory.of("notes", "text/plain"))
        assertEquals(DownloadCategory.VIDEO, DownloadCategory.of("clip", "video/mp4"))
        assertEquals(DownloadCategory.OTHER, DownloadCategory.of("blob.bin", null))
    }

    @Test
    fun filtersByTypeAndStatus() {
        assertEquals(listOf(1L), DownloadListLogic.apply(items, "", DownloadFilter.IMAGES, DownloadSort.NEWEST).map { it.id })
        assertEquals(listOf(3L), DownloadListLogic.apply(items, "", DownloadFilter.ACTIVE, DownloadSort.NEWEST).map { it.id })
        assertEquals(listOf(4L), DownloadListLogic.apply(items, "", DownloadFilter.FAILED, DownloadSort.NEWEST).map { it.id })
        assertEquals(listOf(5L, 2L), DownloadListLogic.apply(items, "", DownloadFilter.DOCUMENTS, DownloadSort.NEWEST).map { it.id })
    }

    @Test
    fun searchMatchesNameOrUrlIgnoringCase() {
        assertEquals(listOf(1L), DownloadListLogic.apply(items, "  HOLIDAY ", DownloadFilter.ALL, DownloadSort.NEWEST).map { it.id })
        assertEquals(5, DownloadListLogic.apply(items, "example.com", DownloadFilter.ALL, DownloadSort.NEWEST).size)
        assertEquals(emptyList<Long>(), DownloadListLogic.apply(items, "zzz", DownloadFilter.ALL, DownloadSort.NEWEST).map { it.id })
    }

    @Test
    fun sortsEveryWay() {
        assertEquals(listOf(5L, 2L, 3L, 1L, 4L), DownloadListLogic.apply(items, "", DownloadFilter.ALL, DownloadSort.NEWEST).map { it.id })
        assertEquals(listOf(4L, 1L, 3L, 2L, 5L), DownloadListLogic.apply(items, "", DownloadFilter.ALL, DownloadSort.OLDEST).map { it.id })
        assertEquals(listOf(1L, 3L, 5L, 2L, 4L), DownloadListLogic.apply(items, "", DownloadFilter.ALL, DownloadSort.NAME).map { it.id })
        // Largest first, unknown size (-1) last.
        assertEquals(listOf(4L, 1L, 2L, 5L, 3L), DownloadListLogic.apply(items, "", DownloadFilter.ALL, DownloadSort.SIZE).map { it.id })
    }

    @Test
    fun groupsByCalendarDay() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 11, 29, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        fun at(day: Int) = ZonedDateTime.of(2026, 11, day, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(DateGroup.Kind.JUST_NOW, DownloadListLogic.groupOf(now - 60_000, now, zone).kind)
        assertEquals(DateGroup.Kind.TODAY, DownloadListLogic.groupOf(at(29), now, zone).kind)
        assertEquals(DateGroup.Kind.YESTERDAY, DownloadListLogic.groupOf(at(28), now, zone).kind)
        assertEquals(DateGroup.Kind.DAY, DownloadListLogic.groupOf(at(24), now, zone).kind)
        // Every older calendar day gets its own header; the same day shares one.
        assertNotEquals(DownloadListLogic.groupOf(at(24), now, zone), DownloadListLogic.groupOf(at(10), now, zone))
        assertEquals(
            DownloadListLogic.groupOf(at(24), now, zone),
            DownloadListLogic.groupOf(at(24) + 3_600_000, now, zone)
        )
    }

    @Test
    fun formatsSizes() {
        assertEquals("", DownloadListLogic.formatSize(-1, Locale.US))
        assertEquals("512 B", DownloadListLogic.formatSize(512, Locale.US))
        assertEquals("340 KB", DownloadListLogic.formatSize(340 * 1024L, Locale.US))
        assertEquals("12.4 MB", DownloadListLogic.formatSize((12.4 * 1024 * 1024).toLong(), Locale.US))
        assertEquals("1.25 GB", DownloadListLogic.formatSize((1.25 * 1024 * 1024 * 1024).toLong(), Locale.US))
    }

    @Test
    fun sanitizesFileNames() {
        assertEquals("a_b_c.txt", DownloadListLogic.sanitizeFileName(" a/b:c.txt "))
        assertEquals("report", DownloadListLogic.sanitizeFileName("report..."))
        assertEquals("", DownloadListLogic.sanitizeFileName("   "))
        assertEquals("example.com", DownloadListLogic.hostOf("https://example.com:8080/x?y=1"))
    }

    @Test
    fun explainsFailures() {
        assertEquals(DownloadFailure.Kind.NO_SPACE, DownloadFailure.fromReason(1006).kind)
        assertEquals(DownloadFailure.Kind.SERVER, DownloadFailure.fromReason(404).kind)
        assertEquals(404, DownloadFailure.fromReason(404).httpCode)
        assertEquals(DownloadFailure.Kind.UNKNOWN, DownloadFailure.fromReason(null).kind)
        assertEquals(PausedReason.WAITING_FOR_WIFI, PausedReason.fromReason(3))
        assertEquals(PausedReason.UNKNOWN, PausedReason.fromReason(99))
    }
}
