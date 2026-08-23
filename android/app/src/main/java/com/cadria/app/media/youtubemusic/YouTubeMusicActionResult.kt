package com.cadria.app.media.youtubemusic

enum class YouTubeMusicOutcome {
    DIRECT_CONTENT_OPENED,
    PLAY_REQUESTED,
    SEARCH_OPENED,
    NOTIFICATION_POSTED,
    NOT_INSTALLED,
    EMPTY_QUERY,
    NOT_SUPPORTED,
}

data class YouTubeMusicActionResult(
    val outcome: YouTubeMusicOutcome,
    val success: Boolean,
    val message: String,
)
