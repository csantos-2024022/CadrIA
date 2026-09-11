package com.cadria.app.voice

import android.content.Context

data class ContinuousConversationConfig(val enabled: Boolean = false, val followUpSeconds: Int = 10) {
    init { require(followUpSeconds in ALLOWED_SECONDS) }
    companion object { val ALLOWED_SECONDS = setOf(5, 10, 15) }
}

class ContinuousConversationPreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    fun read() = ContinuousConversationConfig(
        enabled = preferences.getBoolean(KEY_ENABLED, false),
        followUpSeconds = preferences.getInt(KEY_SECONDS, 10).takeIf { it in ContinuousConversationConfig.ALLOWED_SECONDS } ?: 10,
    )
    fun setEnabled(enabled: Boolean) = preferences.edit().putBoolean(KEY_ENABLED, enabled).apply()
    fun setFollowUpSeconds(seconds: Int) {
        require(seconds in ContinuousConversationConfig.ALLOWED_SECONDS)
        preferences.edit().putInt(KEY_SECONDS, seconds).apply()
    }
    companion object {
        private const val NAME = "continuous_conversation_v1"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_SECONDS = "follow_up_seconds"
    }
}
