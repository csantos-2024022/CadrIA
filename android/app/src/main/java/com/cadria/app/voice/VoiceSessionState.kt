package com.cadria.app.voice

enum class VoiceSessionState {
    IDLE,
    WAKE_WORD_LISTENING,
    RELEASING_WAKE_WORD,
    STARTING_STT,
    STT_LISTENING,
    TTS_SPEAKING,
    FOLLOW_UP_LISTENING,
    DESTROYED,
}

enum class VoiceActivationSource {
    MANUAL,
    WAKE_WORD,
}
