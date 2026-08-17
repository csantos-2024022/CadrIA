package com.cadria.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionSelectorTest {
    @Test
    fun `prefiere YouTube Music aunque otra sesion este reproduciendo`() {
        val youtube = candidate(
            "youtube",
            MediaSessionSelector.YOUTUBE_MUSIC_PACKAGE,
            MediaPlaybackState.PAUSED,
            MediaCommand.PLAY,
        )
        val spotify = candidate("spotify", "com.spotify.music", MediaPlaybackState.PLAYING, MediaCommand.PLAY)

        assertEquals(
            MediaSessionSelection.Selected(youtube),
            MediaSessionSelector.select(listOf(spotify, youtube), MediaCommand.PLAY),
        )
    }

    @Test
    fun `elige una unica sesion controlable de otro reproductor`() {
        val session = candidate("player", "example.player", MediaPlaybackState.PLAYING, MediaCommand.PAUSE)

        assertEquals(
            MediaSessionSelection.Selected(session),
            MediaSessionSelector.select(listOf(session), MediaCommand.PAUSE),
        )
    }

    @Test
    fun `elige la unica sesion que esta reproduciendo`() {
        val playing = candidate("one", "player.one", MediaPlaybackState.PLAYING, MediaCommand.NEXT)
        val paused = candidate("two", "player.two", MediaPlaybackState.PAUSED, MediaCommand.NEXT)

        assertEquals(
            MediaSessionSelection.Selected(playing),
            MediaSessionSelector.select(listOf(paused, playing), MediaCommand.NEXT),
        )
    }

    @Test
    fun `no elige arbitrariamente entre sesiones equivalentes`() {
        val sessions = listOf(
            candidate("one", "player.one", MediaPlaybackState.PAUSED, MediaCommand.PLAY),
            candidate("two", "player.two", MediaPlaybackState.PAUSED, MediaCommand.PLAY),
        )

        assertTrue(MediaSessionSelector.select(sessions, MediaCommand.PLAY) is MediaSessionSelection.Ambiguous)
    }

    @Test
    fun `distingue ausencia de sesion y accion no soportada`() {
        assertTrue(MediaSessionSelector.select(emptyList(), MediaCommand.NEXT) is MediaSessionSelection.None)
        assertTrue(
            MediaSessionSelector.select(
                listOf(candidate("one", "player.one", MediaPlaybackState.PLAYING, MediaCommand.PAUSE)),
                MediaCommand.NEXT,
            ) is MediaSessionSelection.Unsupported
        )
    }

    private fun candidate(
        id: String,
        packageName: String,
        state: MediaPlaybackState,
        vararg commands: MediaCommand,
    ) = MediaSessionCandidate(id, packageName, state, commands.toSet())
}
