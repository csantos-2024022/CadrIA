package com.cadria.app.media

enum class MediaActionStatus {
    SUCCESS,
    NO_ACTIVE_SESSION,
    PERMISSION_REQUIRED,
    UNSUPPORTED,
    FAILED,
}

data class MediaActionResult(
    val status: MediaActionStatus,
    val message: String,
) {
    val success: Boolean get() = status == MediaActionStatus.SUCCESS
}

enum class MediaCommand {
    PLAY,
    PAUSE,
    PLAY_PAUSE,
    NEXT,
    PREVIOUS,
}
