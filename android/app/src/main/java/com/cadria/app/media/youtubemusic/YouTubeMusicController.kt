package com.cadria.app.media.youtubemusic

import android.content.Context
import com.cadria.app.device.DeviceActionExecutionMode
import com.cadria.app.network.DeviceAction

class YouTubeMusicController(
    private val platform: YouTubeMusicPlatform,
) {
    constructor(context: Context) : this(AndroidYouTubeMusicPlatform(context))

    fun execute(action: DeviceAction, mode: DeviceActionExecutionMode): YouTubeMusicActionResult {
        val query = action.query?.trim().orEmpty()
        if (query.isEmpty()) return result(YouTubeMusicOutcome.EMPTY_QUERY, false, "Necesito saber qué quieres escuchar.")
        if (!platform.isInstalled()) return result(YouTubeMusicOutcome.NOT_INSTALLED, false, "YouTube Music no está instalado.")

        val kind = when (action.type) {
            "MEDIA_PLAY_ARTIST" -> YouTubeMusicQueryKind.ARTIST
            "MEDIA_PLAY_PLAYLIST" -> YouTubeMusicQueryKind.PLAYLIST
            else -> YouTubeMusicQueryKind.GENERAL
        }
        val videoId = action.videoId?.takeIf { YouTubeMusicIntentFactory.directUrl(it) != null }
        if (mode == DeviceActionExecutionMode.BACKGROUND_NOTIFICATION) {
            return if (platform.postNotification(query, videoId)) {
                result(YouTubeMusicOutcome.NOTIFICATION_POSTED, true, "Preparé YouTube Music. Toca la notificación para abrirla.")
            } else result(YouTubeMusicOutcome.NOT_SUPPORTED, false, "No pude preparar YouTube Music.")
        }

        if (videoId != null && platform.openDirect(videoId)) {
            return result(YouTubeMusicOutcome.DIRECT_CONTENT_OPENED, true, "Abriendo $query en YouTube Music.")
        }

        if (action.type != "MEDIA_SEARCH") {
            if (platform.playFromSearch(query, kind)) {
                return result(YouTubeMusicOutcome.PLAY_REQUESTED, true, "Buscando $query en YouTube Music.")
            }
        }
        return if (platform.openSearch(query)) {
            result(YouTubeMusicOutcome.SEARCH_OPENED, true, "Buscando $query en YouTube Music.")
        } else result(YouTubeMusicOutcome.NOT_SUPPORTED, false, "YouTube Music no pudo abrir la búsqueda.")
    }

    private fun result(outcome: YouTubeMusicOutcome, success: Boolean, message: String) =
        YouTubeMusicActionResult(outcome, success, message)
}

interface YouTubeMusicPlatform {
    fun isInstalled(): Boolean
    fun openDirect(videoId: String): Boolean
    fun playFromSearch(query: String, kind: YouTubeMusicQueryKind): Boolean
    fun openSearch(query: String): Boolean
    fun postNotification(query: String, videoId: String?): Boolean
}

private class AndroidYouTubeMusicPlatform(private val context: Context) : YouTubeMusicPlatform {
    override fun isInstalled(): Boolean = runCatching {
        context.packageManager.getPackageInfo(YouTubeMusicIntentFactory.PACKAGE_NAME, 0)
    }.isSuccess

    override fun openDirect(videoId: String): Boolean =
        YouTubeMusicIntentFactory.direct(videoId)?.let(::launchIfResolvable) ?: false

    override fun playFromSearch(query: String, kind: YouTubeMusicQueryKind): Boolean =
        launchIfResolvable(YouTubeMusicIntentFactory.playFromSearch(query, kind))

    override fun openSearch(query: String): Boolean =
        launchIfResolvable(YouTubeMusicIntentFactory.mediaSearch(query)) ||
            launchIfResolvable(YouTubeMusicIntentFactory.search(query))

    override fun postNotification(query: String, videoId: String?): Boolean {
        val intent = videoId?.let(YouTubeMusicIntentFactory::direct) ?: YouTubeMusicIntentFactory.search(query)
        return PendingYouTubeMusicNotification(context).show(query, intent)
    }

    private fun launchIfResolvable(intent: android.content.Intent): Boolean {
        if (intent.resolveActivity(context.packageManager) == null) return false
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }
}
