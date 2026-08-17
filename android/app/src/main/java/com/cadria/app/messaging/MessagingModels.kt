package com.cadria.app.messaging

data class RecentMessage(
    val id: String,
    val notificationKey: String,
    val packageName: String,
    val conversationId: String,
    val conversationTitle: String?,
    val sender: String?,
    val text: String,
    val timestamp: Long,
    val isGroup: Boolean?,
    val canReply: Boolean,
    val fromExtraMessages: Boolean,
    val isMessagingStyle: Boolean,
)

data class RecentConversation(
    val id: String,
    val packageName: String,
    val title: String?,
    val messages: List<RecentMessage>,
    val lastUpdated: Long,
    val activeNotificationKey: String?,
    val canReply: Boolean,
)

data class ParsedMessagingNotification(
    val notificationKey: String,
    val packageName: String,
    val groupKey: String?,
    val postTime: Long,
    val title: String?,
    val text: String?,
    val bigText: String?,
    val conversationTitle: String?,
    val isGroup: Boolean?,
    val isGroupSummary: Boolean,
    val actionCount: Int,
    val canReply: Boolean,
    val messages: List<RecentMessage>,
)
