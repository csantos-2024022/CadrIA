package com.cadria.app.assistant

object AssistantFollowUpPolicy {
    fun inForeground(awaitingFollowUp: Boolean, voiceEnabled: Boolean, activityVisible: Boolean): Boolean =
        awaitingFollowUp && voiceEnabled && activityVisible

    fun inBackground(awaitingFollowUp: Boolean, modeEnabled: Boolean, activityVisible: Boolean): Boolean =
        awaitingFollowUp && modeEnabled && !activityVisible
}
