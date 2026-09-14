package com.cadria.app.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import com.cadria.app.network.DeviceAction
import android.content.IntentFilter
import android.media.AudioManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.core.content.ContextCompat
import com.cadria.app.calls.CallController
import com.cadria.app.calls.CallExecutionMode
import com.cadria.app.device.alarm.AlarmController
import com.cadria.app.device.alarm.ClockExecutionMode
import com.cadria.app.media.MediaCommand
import com.cadria.app.media.MediaControllerManager
import com.cadria.app.media.youtubemusic.YouTubeMusicController
import com.cadria.app.reminders.ReminderController
import com.cadria.app.apps.SafeIntentLauncher
import com.cadria.app.device.state.AndroidDeviceStateProvider
import com.cadria.app.device.state.BluetoothState
import com.cadria.app.scheduled.ScheduledActionController
import com.cadria.app.messaging.whatsapp.NewWhatsAppMessageController
import com.cadria.app.messaging.whatsapp.WhatsAppConversationLauncher
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceOutcome
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceServices
import com.cadria.app.contacts.AndroidContactRepository


data class DeviceActionResult(
    val success: Boolean,
    val reply: String? = null,
    val requiredPermission: String? = null,
)

enum class DeviceActionExecutionMode { DIRECT, BACKGROUND_NOTIFICATION }

object DeviceActionExecutor {

    fun execute(
        context: Context,
        action: DeviceAction,
        mode: DeviceActionExecutionMode = DeviceActionExecutionMode.DIRECT,
    ): DeviceActionResult {

        return when (action.type) {

            "CALL_CONTACT", "CALL_NUMBER" -> CallController(context).execute(
                action,
                if (mode == DeviceActionExecutionMode.DIRECT) CallExecutionMode.DIRECT
                else CallExecutionMode.BACKGROUND_NOTIFICATION,
            )

            "SET_ALARM", "SET_TIMER" -> AlarmController(context).execute(
                action,
                if (mode == DeviceActionExecutionMode.DIRECT) ClockExecutionMode.DIRECT
                else ClockExecutionMode.BACKGROUND_NOTIFICATION,
            )

            "CREATE_REMINDER", "LIST_REMINDERS", "CANCEL_REMINDER" -> ReminderController(context).execute(action)

            "CREATE_SCHEDULED_ACTION", "LIST_SCHEDULED_ACTIONS", "CANCEL_SCHEDULED_ACTION" ->
                ScheduledActionController(context).execute(action)

            "PREPARE_SMART_REPLY" -> {
                val conversationId = action.query.orEmpty()
                val text = action.text.orEmpty()
                val launcher = WhatsAppConversationLauncher(context)
                val newMessages = NewWhatsAppMessageController(AndroidContactRepository(context), launcher::availability)
                when (val outcome = WhatsAppVoiceServices.session.prepareSuggestedReply(conversationId, text, newMessages)) {
                    is WhatsAppVoiceOutcome.Prompt -> DeviceActionResult(true, outcome.speech)
                    is WhatsAppVoiceOutcome.Completed -> DeviceActionResult(false, outcome.speech)
                    is WhatsAppVoiceOutcome.RetryConfirmation -> DeviceActionResult(false, outcome.speech)
                    is WhatsAppVoiceOutcome.NewMessageConfirmed -> DeviceActionResult(false, outcome.speech)
                    WhatsAppVoiceOutcome.NotHandled -> DeviceActionResult(false, "No pude preparar la respuesta.")
                }
            }

            "MEDIA_PLAY", "MEDIA_PAUSE", "MEDIA_PLAY_PAUSE", "MEDIA_NEXT", "MEDIA_PREVIOUS" -> {
                val command = when (action.type) {
                    "MEDIA_PLAY" -> MediaCommand.PLAY
                    "MEDIA_PAUSE" -> MediaCommand.PAUSE
                    "MEDIA_PLAY_PAUSE" -> MediaCommand.PLAY_PAUSE
                    "MEDIA_NEXT" -> MediaCommand.NEXT
                    else -> MediaCommand.PREVIOUS
                }
                val result = MediaControllerManager(context).execute(command)
                DeviceActionResult(result.success, result.message)
            }

            "MEDIA_SEARCH_AND_PLAY", "MEDIA_SEARCH", "MEDIA_PLAY_ARTIST", "MEDIA_PLAY_PLAYLIST" -> {
                val result = YouTubeMusicController(context).execute(action, mode)
                DeviceActionResult(result.success, result.message)
            }

            "TORCH_ON" -> setTorch(
    context = context,
    enabled = true
)

"TORCH_OFF" -> setTorch(
    context = context,
    enabled = false
)


            "VOLUME_UP" -> adjustVolume(
    context,
    AudioManager.ADJUST_RAISE
)

"VOLUME_DOWN" -> adjustVolume(
    context,
    AudioManager.ADJUST_LOWER
)

"VOLUME_MUTE" -> adjustVolume(
    context,
    AudioManager.ADJUST_MUTE
)

            "VOLUME_SET" -> setVolume(context, action.target)

            "GET_BLUETOOTH" -> when (val state = AndroidDeviceStateProvider(context).bluetooth()) {
                is BluetoothState.Available -> DeviceActionResult(true, if (state.enabled) "Bluetooth está activado." else "Bluetooth está desactivado.")
                BluetoothState.PermissionRequired -> DeviceActionResult(false, "Necesito permiso para consultar Bluetooth.", android.Manifest.permission.BLUETOOTH_CONNECT)
                BluetoothState.Unavailable -> DeviceActionResult(false, "No pude consultar Bluetooth en este teléfono.")
            }

            "OPEN_APP", "MAP_SEARCH", "MAP_NAVIGATE", "YOUTUBE_SEARCH", "OPEN_URL", "OPEN_SETTINGS", "OPEN_SYSTEM_PANEL" ->
                SafeIntentLauncher(context).execute(action, mode)

            "GET_BATTERY" -> {
                getBatteryLevel(context)
            }

            else -> {
                DeviceActionResult(
                    success = false
                )
            }
        }
    }

    private fun setTorch(
    context: Context,
    enabled: Boolean
): DeviceActionResult {

    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
        return DeviceActionResult(
            success = false,
            reply = "Necesito permiso de cámara para controlar la linterna.",
            requiredPermission = Manifest.permission.CAMERA,
        )
    }

    return try {
        val cameraManager =
            context.getSystemService(Context.CAMERA_SERVICE)
                as CameraManager

        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->

            val characteristics =
                cameraManager.getCameraCharacteristics(id)

            val hasFlash =
                characteristics.get(
                    CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) == true

            hasFlash
        }

        if (cameraId == null) {
            return DeviceActionResult(
                success = false,
                reply = "No encontré una linterna disponible en el teléfono."
            )
        }

        cameraManager.setTorchMode(
            cameraId,
            enabled
        )

        DeviceActionResult(
            success = true,
            reply =
                if (enabled)
                    "Encendí la linterna."
                else
                    "Apagué la linterna."
        )

    } catch (e: Exception) {

        DeviceActionResult(
            success = false,
            reply = "No pude controlar la linterna."
        )
    }
}

    private fun adjustVolume(
    context: Context,
    direction: Int
): DeviceActionResult {

    val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE)
            as AudioManager

    audioManager.adjustStreamVolume(
        AudioManager.STREAM_MUSIC,
        direction,
        AudioManager.FLAG_SHOW_UI
    )

    val reply = when (direction) {
        AudioManager.ADJUST_RAISE ->
            "Subí el volumen."

        AudioManager.ADJUST_LOWER ->
            "Bajé el volumen."

        AudioManager.ADJUST_MUTE ->
            "Silencié el volumen."

        else ->
            "Ajusté el volumen."
    }

    return DeviceActionResult(
        success = true,
        reply = reply
    )
}

    private fun openApp(
        context: Context,
        target: String?
    ): Boolean {

        val packageName = when (target?.lowercase()) {
            "youtube" -> "com.google.android.youtube"
            "youtube_music" -> "com.google.android.apps.youtube.music"
            "spotify" -> "com.spotify.music"
            "whatsapp" -> "com.whatsapp"
            else -> return false
        }

        val intent =
            context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return false

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        context.startActivity(intent)

        return true
    }

    private fun getBatteryLevel(
    context: Context
): DeviceActionResult {

    val batteryStatus = context.registerReceiver(
        null,
        IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    )

    if (batteryStatus == null) {
        return DeviceActionResult(
            success = false,
            reply = "No pude consultar la batería."
        )
    }

    val level = batteryStatus.getIntExtra(
        BatteryManager.EXTRA_LEVEL,
        -1
    )

    val scale = batteryStatus.getIntExtra(
        BatteryManager.EXTRA_SCALE,
        -1
    )

    if (level < 0 || scale <= 0) {
        return DeviceActionResult(
            success = false,
            reply = "No pude obtener el nivel de batería."
        )
    }

    val percentage = (level * 100) / scale

    return DeviceActionResult(
        success = true,
        reply = "Tienes $percentage% de carga."
    )
}
}

    private fun setVolume(context: Context, raw: String?): DeviceActionResult = runCatching {
        val percentage = raw?.toIntOrNull()?.coerceIn(0, 100)
            ?: return DeviceActionResult(false, "El porcentaje de volumen no es válido.")
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val value = kotlin.math.round(max * percentage / 100.0).toInt().coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, AudioManager.FLAG_SHOW_UI)
        DeviceActionResult(true, "El volumen multimedia quedó aproximadamente al $percentage%.")
    }.getOrElse { DeviceActionResult(false, "No pude ajustar el volumen multimedia.") }
