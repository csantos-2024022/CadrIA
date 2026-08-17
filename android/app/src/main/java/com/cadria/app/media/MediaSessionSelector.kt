package com.cadria.app.media

enum class MediaPlaybackState {
    PLAYING,
    BUFFERING,
    CONNECTING,
    PAUSED,
    OTHER,
}

data class MediaSessionCandidate(
    val id: String,
    val packageName: String,
    val playbackState: MediaPlaybackState,
    val supportedCommands: Set<MediaCommand>,
)

sealed interface MediaSessionSelection {
    data class Selected(val candidate: MediaSessionCandidate) : MediaSessionSelection
    data object None : MediaSessionSelection
    data object Unsupported : MediaSessionSelection
    data object Ambiguous : MediaSessionSelection
}

object MediaSessionSelector {
    const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

    fun select(
        candidates: List<MediaSessionCandidate>,
        command: MediaCommand,
    ): MediaSessionSelection {
        if (candidates.isEmpty()) return MediaSessionSelection.None
        val eligible = candidates.filter { command in it.supportedCommands }
        if (eligible.isEmpty()) return MediaSessionSelection.Unsupported

        val youtubeMusic = eligible.filter { it.packageName == YOUTUBE_MUSIC_PACKAGE }
        return selectUniqueBest(if (youtubeMusic.isNotEmpty()) youtubeMusic else eligible)
    }

    private fun selectUniqueBest(candidates: List<MediaSessionCandidate>): MediaSessionSelection {
        if (candidates.size == 1) return MediaSessionSelection.Selected(candidates.single())
        val highestRank = candidates.maxOf(::stateRank)
        val best = candidates.filter { stateRank(it) == highestRank }
        return if (best.size == 1) MediaSessionSelection.Selected(best.single())
        else MediaSessionSelection.Ambiguous
    }

    private fun stateRank(candidate: MediaSessionCandidate): Int = when (candidate.playbackState) {
        MediaPlaybackState.PLAYING -> 4
        MediaPlaybackState.BUFFERING -> 3
        MediaPlaybackState.CONNECTING -> 2
        MediaPlaybackState.PAUSED -> 1
        MediaPlaybackState.OTHER -> 0
    }
}
