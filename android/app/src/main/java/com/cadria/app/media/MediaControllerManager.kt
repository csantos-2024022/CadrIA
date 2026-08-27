package com.cadria.app.media

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.core.app.NotificationManagerCompat
import com.cadria.app.notifications.CadrIANotificationListener
import com.cadria.app.device.state.CurrentMediaState

class MediaControllerManager(private val context: Context) {
    fun currentState(): CurrentMediaState {
        if (!hasSessionAccess()) return CurrentMediaState(null, null, null, false)
        return runCatching {
            val manager = context.getSystemService(MediaSessionManager::class.java)
            val listener = ComponentName(context, CadrIANotificationListener::class.java)
            val controllers = manager.getActiveSessions(listener)
            val playing = controllers.filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            val selected = when { playing.size == 1 -> playing.single(); playing.isEmpty() && controllers.size == 1 -> controllers.single(); else -> null }
                ?: return CurrentMediaState(null, null, null, controllers.isNotEmpty())
            val metadata = selected.metadata
            val title = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata?.description?.title?.toString()
            val artist = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata?.description?.subtitle?.toString()
            val isPlaying = when (selected.playbackState?.state) {
                PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING -> true
                PlaybackState.STATE_PAUSED, PlaybackState.STATE_STOPPED -> false
                else -> null
            }
            CurrentMediaState(title, artist, isPlaying, true)
        }.getOrDefault(CurrentMediaState(null, null, null, false))
    }
    fun execute(command: MediaCommand): MediaActionResult {
        if (!hasSessionAccess()) {
            return MediaActionResult(
                MediaActionStatus.PERMISSION_REQUIRED,
                "Necesito acceso a las sesiones multimedia para controlar la música.",
            )
        }

        return try {
            val manager = context.getSystemService(MediaSessionManager::class.java)
            val listener = ComponentName(context, CadrIANotificationListener::class.java)
            val controllers = manager.getActiveSessions(listener)
            val byId = controllers.associateBy(::controllerId)
            val selection = MediaSessionSelector.select(controllers.map(::toCandidate), command)

            when (selection) {
                MediaSessionSelection.None -> noSession()
                MediaSessionSelection.Unsupported -> MediaActionResult(
                    MediaActionStatus.UNSUPPORTED,
                    "La sesión multimedia actual no admite esa acción.",
                )
                MediaSessionSelection.Ambiguous -> MediaActionResult(
                    MediaActionStatus.FAILED,
                    "Encontré varias sesiones multimedia y no pude elegir una de forma segura.",
                )
                is MediaSessionSelection.Selected -> {
                    val controller = byId[selection.candidate.id] ?: return noSession()
                    dispatch(controller, command)
                }
            }
        } catch (_: SecurityException) {
            MediaActionResult(
                MediaActionStatus.PERMISSION_REQUIRED,
                "Necesito acceso a las sesiones multimedia para controlar la música.",
            )
        } catch (_: Exception) {
            MediaActionResult(MediaActionStatus.FAILED, "No pude controlar la música.")
        }
    }

    private fun hasSessionAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    private fun toCandidate(controller: MediaController): MediaSessionCandidate {
        val state = controller.playbackState
        val actions = state?.actions ?: 0L
        val playbackState = when (state?.state) {
            PlaybackState.STATE_PLAYING -> MediaPlaybackState.PLAYING
            PlaybackState.STATE_BUFFERING -> MediaPlaybackState.BUFFERING
            PlaybackState.STATE_CONNECTING -> MediaPlaybackState.CONNECTING
            PlaybackState.STATE_PAUSED -> MediaPlaybackState.PAUSED
            else -> MediaPlaybackState.OTHER
        }
        val supported = buildSet {
            if (actions has PlaybackState.ACTION_PLAY) add(MediaCommand.PLAY)
            if (actions has PlaybackState.ACTION_PAUSE) add(MediaCommand.PAUSE)
            if (actions has PlaybackState.ACTION_SKIP_TO_NEXT) add(MediaCommand.NEXT)
            if (actions has PlaybackState.ACTION_SKIP_TO_PREVIOUS) add(MediaCommand.PREVIOUS)
            if (playbackState == MediaPlaybackState.PLAYING && MediaCommand.PAUSE in this ||
                playbackState != MediaPlaybackState.PLAYING && MediaCommand.PLAY in this
            ) add(MediaCommand.PLAY_PAUSE)
        }
        return MediaSessionCandidate(
            id = controllerId(controller),
            packageName = controller.packageName,
            playbackState = playbackState,
            supportedCommands = supported,
        )
    }

    private fun dispatch(controller: MediaController, command: MediaCommand): MediaActionResult {
        val controls = controller.transportControls
        when (command) {
            MediaCommand.PLAY -> controls.play()
            MediaCommand.PAUSE -> controls.pause()
            MediaCommand.NEXT -> controls.skipToNext()
            MediaCommand.PREVIOUS -> controls.skipToPrevious()
            MediaCommand.PLAY_PAUSE -> if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                controls.pause()
            } else {
                controls.play()
            }
        }
        return MediaActionResult(MediaActionStatus.SUCCESS, successMessage(command))
    }

    private fun successMessage(command: MediaCommand): String = when (command) {
        MediaCommand.PLAY -> "Continuando."
        MediaCommand.PAUSE -> "Pausé la música."
        MediaCommand.PLAY_PAUSE -> "Cambié el estado de reproducción."
        MediaCommand.NEXT -> "Siguiente canción."
        MediaCommand.PREVIOUS -> "Volviendo a la canción anterior."
    }

    private fun noSession() = MediaActionResult(
        MediaActionStatus.NO_ACTIVE_SESSION,
        "No encontré música reproduciéndose.",
    )

    private fun controllerId(controller: MediaController): String =
        "${controller.packageName}:${controller.sessionToken.hashCode()}"

    private infix fun Long.has(flag: Long): Boolean = this and flag != 0L
}
