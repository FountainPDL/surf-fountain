package com.surffountain.browser.contentdownloader

/** Broad buckets used for the filter chips and the badge on each row. */
enum class AssetType { IMAGE, VIDEO, AUDIO, DOCUMENT, CODE, FONT, ARCHIVE, OTHER }

/**
 * One downloadable thing found on a page.
 *
 * @property source what the page used it for, as reported by the scanner
 *   (img, video, css, script, fetch, ...). Informational only.
 */
data class PageAsset(
    val url: String,
    val type: AssetType,
    val fileName: String,
    val host: String,
    val source: String
)

/** Everything one scan produced. [skippedInline] counts data: and blob: items,
 *  which exist on the page but have no URL the system downloader can fetch. */
data class ScanResult(
    val assets: List<PageAsset>,
    val skippedInline: Int
)

/** What the bottom sheet is showing. */
sealed interface ContentScanState {
    data object Scanning : ContentScanState
    data object Failed : ContentScanState
    data class Ready(val result: ScanResult) : ContentScanState
}
