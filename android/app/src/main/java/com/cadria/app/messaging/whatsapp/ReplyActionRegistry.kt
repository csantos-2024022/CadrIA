package com.cadria.app.messaging.whatsapp

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import com.cadria.app.messaging.ParsedMessagingNotification
import java.util.concurrent.atomic.AtomicLong

enum class ReplyDispatchOutcome { SENT, CANCELED, FAILED }

data class ReplyActionReference(
    val notificationKey: String,
    val packageName: String,
    val conversationId: String,
    val generation: Long,
)

interface ReplyActionTarget {
    val reference: ReplyActionReference
    fun dispatch(text: String): ReplyDispatchOutcome
}

interface ReplyActionSource {
    fun current(notificationKey: String): ReplyActionTarget?
}

class ReplyActionRegistry : ReplyActionSource {
    private val lock = Any()
    private val generation = AtomicLong()
    private val targets = mutableMapOf<String, ReplyActionTarget>()

    fun update(context: Context, notification: Notification, parsed: ParsedMessagingNotification) {
        val action = selectReplyAction(notification)
        synchronized(lock) {
            if (action == null || parsed.isGroupSummary || parsed.messages.isEmpty()) {
                targets.remove(parsed.notificationKey)
            } else {
                val remoteInputs = action.remoteInputs.orEmpty().filter { it.allowFreeFormInput }.toTypedArray()
                val reference = ReplyActionReference(
                    parsed.notificationKey,
                    parsed.packageName,
                    parsed.messages.first().conversationId,
                    generation.incrementAndGet(),
                )
                targets[parsed.notificationKey] = AndroidReplyActionTarget(
                    context.applicationContext,
                    reference,
                    action,
                    remoteInputs,
                )
            }
        }
    }

    fun remove(notificationKey: String) = synchronized(lock) {
        targets.remove(notificationKey)
    }

    fun replaceActive(entries: List<Triple<Context, Notification, ParsedMessagingNotification>>) = synchronized(lock) {
        targets.clear()
        entries.forEach { (context, notification, parsed) -> update(context, notification, parsed) }
    }

    override fun current(notificationKey: String): ReplyActionTarget? = synchronized(lock) {
        targets[notificationKey]
    }

    private fun selectReplyAction(notification: Notification): Notification.Action? {
        val candidates = notification.actions.orEmpty().filter { action ->
            action.remoteInputs.orEmpty().any { it.allowFreeFormInput }
        }
        if (candidates.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            candidates.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY }?.let { return it }
        }
        return candidates.first()
    }

    private class AndroidReplyActionTarget(
        private val context: Context,
        override val reference: ReplyActionReference,
        private val action: Notification.Action,
        private val remoteInputs: Array<RemoteInput>,
    ) : ReplyActionTarget {
        override fun dispatch(text: String): ReplyDispatchOutcome = try {
            val fillInIntent = Intent()
            val results = Bundle().apply {
                remoteInputs.forEach { putCharSequence(it.resultKey, text) }
            }
            RemoteInput.addResultsToIntent(remoteInputs, fillInIntent, results)
            action.actionIntent.send(context, 0, fillInIntent)
            ReplyDispatchOutcome.SENT
        } catch (_: android.app.PendingIntent.CanceledException) {
            ReplyDispatchOutcome.CANCELED
        } catch (_: Exception) {
            ReplyDispatchOutcome.FAILED
        }
    }
}

object WhatsAppReplyStore {
    val actions = ReplyActionRegistry()
}
