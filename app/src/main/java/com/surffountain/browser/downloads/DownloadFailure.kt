package com.surffountain.browser.downloads

/**
 * Turns the numeric reason the system DownloadManager reports into something
 * a person can act on ("not enough storage" rather than "error 1006").
 * Pure Kotlin so it is unit-testable; the screen maps [Kind] to a string.
 */
data class DownloadFailure(val kind: Kind, val httpCode: Int? = null) {

    enum class Kind { NO_SPACE, NETWORK, SERVER, FILE_ERROR, CANNOT_RESUME, ALREADY_EXISTS, TOO_MANY_REDIRECTS, UNKNOWN }

    companion object {
        // Values of DownloadManager.ERROR_*; plain numbers keep this class JVM-testable.
        fun fromReason(reason: Int?): DownloadFailure = when {
            reason == null -> DownloadFailure(Kind.UNKNOWN)
            reason in 400..599 -> DownloadFailure(Kind.SERVER, reason)
            reason == 1006 -> DownloadFailure(Kind.NO_SPACE)
            reason == 1004 || reason == 1007 -> DownloadFailure(Kind.NETWORK)
            reason == 1001 -> DownloadFailure(Kind.FILE_ERROR)
            reason == 1008 -> DownloadFailure(Kind.CANNOT_RESUME)
            reason == 1009 -> DownloadFailure(Kind.ALREADY_EXISTS)
            reason == 1005 -> DownloadFailure(Kind.TOO_MANY_REDIRECTS)
            reason == 1002 -> DownloadFailure(Kind.SERVER)
            else -> DownloadFailure(Kind.UNKNOWN)
        }
    }
}

/** Why the system downloader has parked a download (DownloadManager.PAUSED_*). */
enum class PausedReason {
    WAITING_TO_RETRY, WAITING_FOR_NETWORK, WAITING_FOR_WIFI, UNKNOWN;

    companion object {
        fun fromReason(reason: Int): PausedReason = when (reason) {
            1 -> WAITING_TO_RETRY
            2 -> WAITING_FOR_NETWORK
            3 -> WAITING_FOR_WIFI
            else -> UNKNOWN
        }
    }
}
