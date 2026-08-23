package com.cadria.app.media.youtubemusic

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object YouTubeMusicIntentFactory {
    const val PACKAGE_NAME = "com.google.android.apps.youtube.music"
    private val VIDEO_ID_PATTERN = Regex("^[A-Za-z0-9_-]{11}$")

    fun directUrl(videoId: String): String? = videoId
        .takeIf(VIDEO_ID_PATTERN::matches)
        ?.let { "https://music.youtube.com/watch?v=$it" }

    fun direct(videoId: String): Intent? = directUrl(videoId)?.let { url ->
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(PACKAGE_NAME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun playFromSearch(query: String, kind: YouTubeMusicQueryKind): Intent =
        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(PACKAGE_NAME)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, kind.mediaFocus)
            putExtra(SearchManager.QUERY, query)
            when (kind) {
                YouTubeMusicQueryKind.ARTIST -> putExtra(MediaStore.EXTRA_MEDIA_ARTIST, query)
                YouTubeMusicQueryKind.PLAYLIST -> putExtra("android.intent.extra.playlist", query)
                YouTubeMusicQueryKind.GENERAL -> putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun search(query: String): Intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://music.youtube.com/search?q=${encodeQuery(query)}"),
    ).apply {
        setPackage(PACKAGE_NAME)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun mediaSearch(query: String): Intent = Intent(MediaStore.INTENT_ACTION_MEDIA_SEARCH).apply {
        setPackage(PACKAGE_NAME)
        putExtra(SearchManager.QUERY, query)
        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun encodeQuery(query: String): String = URLEncoder
        .encode(query, StandardCharsets.UTF_8.name())
        .replace("+", "%20")
}

enum class YouTubeMusicQueryKind(val mediaFocus: String) {
    GENERAL("vnd.android.cursor.item/audio"),
    ARTIST(MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE),
    PLAYLIST("vnd.android.cursor.item/playlist"),
}
