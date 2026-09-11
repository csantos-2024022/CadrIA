package com.cadria.app.wakeword

enum class BackgroundWakeWordState {
    STOPPED,
    PAUSED_FOR_FOREGROUND,
    STARTING,
    LISTENING,
    RELEASING,
    STT_STARTING,
    STT_LISTENING,
    STT_RESULT,
    STT_ERROR,
    TURN_PROCESSING,
    TTS_SPEAKING,
    RESTORING_WAKE,
    AWAITING_USER,
    FOLLOW_UP_LISTENING,
}

data class BackgroundWakeWordStatus(
    val modeEnabled: Boolean = false,
    val state: BackgroundWakeWordState = BackgroundWakeWordState.STOPPED,
) {
    val ownsMicrophone: Boolean
        get() = state == BackgroundWakeWordState.STARTING ||
            state == BackgroundWakeWordState.LISTENING ||
            state == BackgroundWakeWordState.RELEASING ||
            state == BackgroundWakeWordState.STT_STARTING ||
            state == BackgroundWakeWordState.STT_LISTENING ||
            state == BackgroundWakeWordState.STT_RESULT ||
            state == BackgroundWakeWordState.STT_ERROR ||
            state == BackgroundWakeWordState.TURN_PROCESSING ||
            state == BackgroundWakeWordState.TTS_SPEAKING ||
            state == BackgroundWakeWordState.RESTORING_WAKE ||
            state == BackgroundWakeWordState.AWAITING_USER
            || state == BackgroundWakeWordState.FOLLOW_UP_LISTENING
}
