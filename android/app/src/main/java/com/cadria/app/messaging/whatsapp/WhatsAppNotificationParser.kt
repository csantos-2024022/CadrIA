package com.cadria.app.messaging.whatsapp

import android.app.Notification
import android.os.Build
import android.os.Parcelable
import android.service.notification.StatusBarNotification
import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.messaging.ParsedMessagingNotification
import com.cadria.app.messaging.RecentMessage
import java.security.MessageDigest

data class WhatsAppMessageSnapshot(val sender: String?, val text: String, val timestamp: Long)

data class WhatsAppNotificationSnapshot(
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
    val extraMessages: List<WhatsAppMessageSnapshot>,
    val isMessagingStyle: Boolean,
)

object WhatsAppNotificationParser {
    private val packages = setOf("com.whatsapp", "com.whatsapp.w4b")

    fun isWhatsApp(packageName: String): Boolean = packageName in packages

    fun parse(sbn: StatusBarNotification): ParsedMessagingNotification? {
        if (!isWhatsApp(sbn.packageName)) return null
        return runCatching {
        val notification = sbn.notification
        val extras = notification.extras
        val parcelables = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }
        val styleMessages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            parcelables?.let(Notification.MessagingStyle.Message::getMessagesFromBundleArray).orEmpty()
        } else emptyList()
        val messages = styleMessages.mapNotNull { message ->
            val content = message.text?.toString()?.trim().orEmpty()
            if (content.isBlank()) null else WhatsAppMessageSnapshot(
                sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    message.senderPerson?.name?.toString()
                } else {
                    @Suppress("DEPRECATION") message.sender?.toString()
                },
                text = content,
                timestamp = message.timestamp.takeIf { it > 0 } ?: sbn.postTime,
            )
        }
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val explicitGroup = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)
        ) extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) else null
        val canReply = notification.actions.orEmpty().any { action ->
            action.remoteInputs.orEmpty().any { it.allowFreeFormInput }
        }
        parse(
            WhatsAppNotificationSnapshot(
                notificationKey = sbn.key,
                packageName = sbn.packageName,
                groupKey = sbn.groupKey,
                postTime = sbn.postTime,
                title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
                conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
                isGroup = explicitGroup,
                isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                actionCount = notification.actions?.size ?: 0,
                canReply = canReply,
                extraMessages = messages,
                isMessagingStyle = styleMessages.isNotEmpty() || template.contains("MessagingStyle"),
            )
        )
        }.getOrNull()
    }

    fun parse(snapshot: WhatsAppNotificationSnapshot): ParsedMessagingNotification {
        val title = snapshot.title.clean()
        val conversationTitle = snapshot.conversationTitle.clean() ?: title
        val conversationId = "${snapshot.packageName}:${ContactNormalizer.normalize(conversationTitle.orEmpty())}"
            .takeUnless { it.endsWith(':') } ?: "${snapshot.packageName}:${snapshot.notificationKey}"
        val source = if (snapshot.extraMessages.isNotEmpty()) snapshot.extraMessages else {
            val visible = snapshot.bigText.clean() ?: snapshot.text.clean()
            if (visible == null || snapshot.isGroupSummary) emptyList()
            else listOf(WhatsAppMessageSnapshot(sender = if (snapshot.isGroup == true) null else title, visible, snapshot.postTime))
        }
        val messages = source.map { message ->
            val id = stableId(snapshot.packageName, conversationId, message.sender, message.text, message.timestamp)
            RecentMessage(
                id = id,
                notificationKey = snapshot.notificationKey,
                packageName = snapshot.packageName,
                conversationId = conversationId,
                conversationTitle = conversationTitle,
                sender = message.sender.clean(),
                text = message.text,
                timestamp = message.timestamp,
                isGroup = snapshot.isGroup,
                canReply = snapshot.canReply,
                fromExtraMessages = snapshot.extraMessages.isNotEmpty(),
                isMessagingStyle = snapshot.isMessagingStyle,
            )
        }
        return ParsedMessagingNotification(
            snapshot.notificationKey, snapshot.packageName, snapshot.groupKey, snapshot.postTime,
            title, snapshot.text.clean(), snapshot.bigText.clean(), conversationTitle,
            snapshot.isGroup, snapshot.isGroupSummary, snapshot.actionCount, snapshot.canReply, messages,
        )
    }

    private fun stableId(vararg parts: Any?): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(parts.joinToString("\u0000") { it?.toString().orEmpty() }.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun String?.clean(): String? = this?.trim()?.takeIf(String::isNotBlank)
}
