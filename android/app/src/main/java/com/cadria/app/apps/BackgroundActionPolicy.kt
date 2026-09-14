package com.cadria.app.apps

enum class BackgroundActionClass { A_BACKGROUND_DIRECT, B_DESTINATION_DIRECT, C_USER_INTERACTION, D_UNSUPPORTED }

/** Clasificación central documentable; no concede permisos ni evade BAL. */
object BackgroundActionPolicy {
    private val direct = setOf(
        "CREATE_REMINDER", "LIST_REMINDERS", "CANCEL_REMINDER",
        "CREATE_SCHEDULED_ACTION", "LIST_SCHEDULED_ACTIONS", "CANCEL_SCHEDULED_ACTION", "PREPARE_SMART_REPLY",
        "MEDIA_PLAY", "MEDIA_PAUSE", "MEDIA_PLAY_PAUSE", "MEDIA_NEXT", "MEDIA_PREVIOUS",
        "TORCH_ON", "TORCH_OFF", "VOLUME_UP", "VOLUME_DOWN", "VOLUME_MUTE", "VOLUME_SET", "GET_BATTERY", "GET_BLUETOOTH",
    )
    private val visual = setOf(
        "OPEN_APP", "MAP_SEARCH", "MAP_NAVIGATE", "YOUTUBE_SEARCH", "OPEN_URL", "OPEN_SETTINGS", "OPEN_SYSTEM_PANEL",
        "MEDIA_SEARCH_AND_PLAY", "MEDIA_SEARCH", "MEDIA_PLAY_ARTIST", "MEDIA_PLAY_PLAYLIST",
        "CALL_CONTACT", "CALL_NUMBER", "SET_ALARM", "SET_TIMER",
    )

    fun classify(actionType: String, background: Boolean): BackgroundActionClass = when {
        actionType in direct -> BackgroundActionClass.A_BACKGROUND_DIRECT
        actionType in visual && background -> BackgroundActionClass.C_USER_INTERACTION
        actionType in visual -> BackgroundActionClass.B_DESTINATION_DIRECT
        else -> BackgroundActionClass.D_UNSUPPORTED
    }
}
