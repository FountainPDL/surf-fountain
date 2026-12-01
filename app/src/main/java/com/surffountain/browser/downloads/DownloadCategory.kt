package com.surffountain.browser.downloads

/**
 * Broad kind of a downloaded file, for the filter chips and the badge colour.
 * Pure Kotlin (no android.* classes) so it runs in plain JVM unit tests.
 */
enum class DownloadCategory {
    IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APP, OTHER;

    companion object {
        private val image = setOf("jpg", "jpeg", "png", "gif", "webp", "svg", "avif", "bmp", "heic", "ico")
        private val video = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ogv", "m3u8")
        private val audio = setOf("mp3", "wav", "ogg", "oga", "m4a", "aac", "flac", "opus", "weba")
        private val document = setOf(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "epub", "odt", "ods", "odp", "md"
        )
        private val archive = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")
        private val app = setOf("apk", "apks", "xapk", "aab")

        /** The extension decides first; the MIME type is the fallback for names without one. */
        fun of(fileName: String, mimeType: String?): DownloadCategory {
            val extension = if (fileName.contains('.')) fileName.substringAfterLast('.').lowercase() else ""
            when (extension) {
                in image -> return IMAGE
                in video -> return VIDEO
                in audio -> return AUDIO
                in document -> return DOCUMENT
                in archive -> return ARCHIVE
                in app -> return APP
            }
            val mime = mimeType?.lowercase().orEmpty()
            return when {
                mime.startsWith("image/") -> IMAGE
                mime.startsWith("video/") -> VIDEO
                mime.startsWith("audio/") -> AUDIO
                mime == "application/pdf" || mime.startsWith("text/") -> DOCUMENT
                mime == "application/vnd.android.package-archive" -> APP
                mime == "application/zip" || mime == "application/x-7z-compressed" ||
                    mime == "application/gzip" || mime == "application/x-rar-compressed" -> ARCHIVE
                else -> OTHER
            }
        }
    }
}
