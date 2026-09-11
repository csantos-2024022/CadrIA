package com.cadria.app.assistant

object AssistantFollowUpPolicy {
    fun shouldListen(
        awaitingFollowUp: Boolean,
        continuousEnabled: Boolean,
        originatedFromVoice: Boolean,
        voiceEnabled: Boolean,
        compatible: Boolean,
    ): Boolean = com.cadria.app.voice.ContinuousConversationPolicy.shouldListenAgain(
        awaitingFollowUp, continuousEnabled, originatedFromVoice, voiceEnabled, compatible,
    )
    fun inForeground(awaitingFollowUp: Boolean, voiceEnabled: Boolean, activityVisible: Boolean): Boolean =
        awaitingFollowUp && voiceEnabled && activityVisible

    fun inBackground(awaitingFollowUp: Boolean, modeEnabled: Boolean, activityVisible: Boolean): Boolean =
        awaitingFollowUp && modeEnabled && !activityVisible
}
