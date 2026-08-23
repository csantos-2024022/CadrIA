package com.cadria.app.media.youtubemusic

import com.cadria.app.device.DeviceActionExecutionMode
import com.cadria.app.network.DeviceAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeMusicControllerTest {
    @Test
    fun `valid video id builds exact YouTube Music URL`() {
        assertEquals(
            "https://music.youtube.com/watch?v=d5gf9dXbPi0",
            YouTubeMusicIntentFactory.directUrl("d5gf9dXbPi0"),
        )
        assertEquals(null, YouTubeMusicIntentFactory.directUrl("../../bad"))
    }

    @Test
    fun `foreground opens resolved video directly`() {
        val platform = FakePlatform(directSupported = true)
        val result = YouTubeMusicController(platform).execute(
            DeviceAction("MEDIA_SEARCH_AND_PLAY", query = "Birds of a Feather", videoId = "d5gf9dXbPi0"),
            DeviceActionExecutionMode.DIRECT,
        )

        assertEquals(YouTubeMusicOutcome.DIRECT_CONTENT_OPENED, result.outcome)
        assertEquals("d5gf9dXbPi0", platform.directVideoId)
        assertEquals(null, platform.playQuery)
    }

    @Test
    fun `invalid video id never opens direct and uses search fallback`() {
        val platform = FakePlatform(searchSupported = true, directSupported = true)
        val result = YouTubeMusicController(platform).execute(
            DeviceAction("MEDIA_SEARCH_AND_PLAY", query = "Birds of a Feather", videoId = "../../bad"),
            DeviceActionExecutionMode.DIRECT,
        )

        assertEquals(null, platform.directVideoId)
        assertEquals(YouTubeMusicOutcome.SEARCH_OPENED, result.outcome)
    }

    @Test
    fun `foreground requests direct playback when supported`() {
        val platform = FakePlatform(playSupported = true)
        val result = YouTubeMusicController(platform).execute(
            DeviceAction("MEDIA_SEARCH_AND_PLAY", query = "Birds of a Feather"),
            DeviceActionExecutionMode.DIRECT,
        )

        assertEquals(YouTubeMusicOutcome.PLAY_REQUESTED, result.outcome)
        assertEquals("Birds of a Feather", platform.playQuery)
        assertTrue(result.success)
    }

    @Test
    fun `foreground falls back to prepared search`() {
        val platform = FakePlatform(playSupported = false, searchSupported = true)
        val result = YouTubeMusicController(platform).execute(
            DeviceAction("MEDIA_SEARCH_AND_PLAY", query = "The Climb"),
            DeviceActionExecutionMode.DIRECT,
        )

        assertEquals(YouTubeMusicOutcome.SEARCH_OPENED, result.outcome)
        assertEquals("The Climb", platform.searchQuery)
    }

    @Test
    fun `background posts notification and never launches`() {
        val platform = FakePlatform(notificationSupported = true)
        val result = YouTubeMusicController(platform).execute(
            DeviceAction("MEDIA_PLAY_ARTIST", query = "Billie Eilish"),
            DeviceActionExecutionMode.BACKGROUND_NOTIFICATION,
        )

        assertEquals(YouTubeMusicOutcome.NOTIFICATION_POSTED, result.outcome)
        assertEquals("Billie Eilish", platform.notificationQuery)
        assertEquals(null, platform.playQuery)
        assertEquals(null, platform.searchQuery)
    }

    @Test
    fun `background notification carries resolved video without launching`() {
        val platform = FakePlatform(notificationSupported = true, directSupported = true)
        YouTubeMusicController(platform).execute(
            DeviceAction("MEDIA_SEARCH_AND_PLAY", query = "Birds of a Feather", videoId = "d5gf9dXbPi0"),
            DeviceActionExecutionMode.BACKGROUND_NOTIFICATION,
        )

        assertEquals("d5gf9dXbPi0", platform.notificationVideoId)
        assertEquals(null, platform.directVideoId)
    }

    @Test
    fun `reports empty query and missing app`() {
        val empty = YouTubeMusicController(FakePlatform()).execute(
            DeviceAction("MEDIA_SEARCH", query = "  "), DeviceActionExecutionMode.DIRECT,
        )
        val missing = YouTubeMusicController(FakePlatform(installed = false)).execute(
            DeviceAction("MEDIA_SEARCH", query = "CadrIA"), DeviceActionExecutionMode.DIRECT,
        )

        assertEquals(YouTubeMusicOutcome.EMPTY_QUERY, empty.outcome)
        assertEquals(YouTubeMusicOutcome.NOT_INSTALLED, missing.outcome)
        assertFalse(missing.success)
    }

    @Test
    fun `encodes unicode symbols and spaces safely`() {
        assertEquals(
            "Beyonc%C3%A9%20%26%20Guns%20N%27%20Roses%20%F0%9F%8E%B5",
            YouTubeMusicIntentFactory.encodeQuery("Beyoncé & Guns N' Roses 🎵"),
        )
    }

    private class FakePlatform(
        private val installed: Boolean = true,
        private val playSupported: Boolean = false,
        private val searchSupported: Boolean = false,
        private val notificationSupported: Boolean = false,
        private val directSupported: Boolean = false,
    ) : YouTubeMusicPlatform {
        var directVideoId: String? = null
        var playQuery: String? = null
        var searchQuery: String? = null
        var notificationQuery: String? = null
        var notificationVideoId: String? = null

        override fun isInstalled() = installed
        override fun openDirect(videoId: String): Boolean {
            directVideoId = videoId
            return directSupported
        }
        override fun playFromSearch(query: String, kind: YouTubeMusicQueryKind): Boolean {
            playQuery = query
            return playSupported
        }
        override fun openSearch(query: String): Boolean {
            searchQuery = query
            return searchSupported
        }
        override fun postNotification(query: String, videoId: String?): Boolean {
            notificationQuery = query
            notificationVideoId = videoId
            return notificationSupported
        }
    }
}
