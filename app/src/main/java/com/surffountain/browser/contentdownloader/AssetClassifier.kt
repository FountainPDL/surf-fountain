package com.surffountain.browser.contentdownloader

/**
 * Pure Kotlin (no android.* classes) so it runs in plain JVM unit tests.
 * Decides what kind of asset a URL is, from its file extension first and the
 * scanner's usage hint second, and pulls a readable file name and host out of
 * it.
 */
object AssetClassifier {

    private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "svg", "avif", "bmp", "ico", "heic")
    private val videoExt = setOf("mp4", "webm", "mkv", "mov", "avi", "m4v", "ogv", "3gp", "m3u8", "mpd")
    private val audioExt = setOf("mp3", "wav", "ogg", "oga", "m4a", "aac", "flac", "opus", "weba")
    private val documentExt = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "epub")
    private val codeExt = setOf("js", "mjs", "css", "json", "xml", "map", "wasm")
    private val fontExt = setOf("woff", "woff2", "ttf", "otf", "eot")
    private val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "apk", "exe", "dmg", "iso")

    fun classify(url: String, hint: String?): AssetType {
        val byExtension = when (extensionOf(url)) {
            in imageExt -> AssetType.IMAGE
            in videoExt -> AssetType.VIDEO
            in audioExt -> AssetType.AUDIO
            in documentExt -> AssetType.DOCUMENT
            in codeExt -> AssetType.CODE
            in fontExt -> AssetType.FONT
            in archiveExt -> AssetType.ARCHIVE
            else -> null
        }
        if (byExtension != null) return byExtension
        return when (hint?.lowercase()) {
            "image", "img" -> AssetType.IMAGE
            "video" -> AssetType.VIDEO
            "audio" -> AssetType.AUDIO
            "css", "script" -> AssetType.CODE
            "font" -> AssetType.FONT
            else -> AssetType.OTHER
        }
    }

    /** Lower-case extension of the URL's path, or "" if it has none. */
    fun extensionOf(url: String): String {
        val name = pathOf(url).substringAfterLast('/')
        if (!name.contains('.')) return ""
        return name.substringAfterLast('.').lowercase()
    }

    /** The last path segment, or the host if the path is empty. */
    fun fileNameOf(url: String): String {
        val name = pathOf(url).substringAfterLast('/')
        return name.ifBlank { hostOf(url).ifBlank { url } }
    }

    fun hostOf(url: String): String {
        val afterScheme = url.substringAfter("://", "")
        if (afterScheme.isEmpty()) return ""
        return afterScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
            .substringBefore(':')
    }

    private fun pathOf(url: String): String {
        val noFragment = url.substringBefore('#')
        val noQuery = noFragment.substringBefore('?')
        val afterScheme = noQuery.substringAfter("://", noQuery)
        return if (afterScheme.contains('/')) "/" + afterScheme.substringAfter('/') else ""
    }
}
