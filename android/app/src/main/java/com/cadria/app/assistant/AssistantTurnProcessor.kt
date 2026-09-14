package com.cadria.app.assistant

import android.content.Context
import com.cadria.app.device.DeviceActionExecutor
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.device.DeviceActionExecutionMode
import com.cadria.app.network.BackendClient
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction
import com.cadria.app.contacts.AndroidContactRepository
import com.cadria.app.conversation.ContactConversationController
import com.cadria.app.routines.RoutineSummaryController
import com.cadria.app.apps.AppActionController
import com.cadria.app.device.state.AndroidDeviceStateProvider
import com.cadria.app.device.state.DeviceStateController
import com.cadria.app.capabilities.CapabilityController
import com.cadria.app.conversation.ContextEntity
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.InteractionDomain

enum class AssistantActionStatus {
    NOT_REQUESTED,
    EXECUTED,
    FAILED,
    BLOCKED,
}

data class AssistantTurnResult(
    val reply: String,
    val action: DeviceAction?,
    val actionStatus: AssistantActionStatus,
    val actionResult: DeviceActionResult? = null,
    val awaitingFollowUp: Boolean = false,
)

class AssistantTurnProcessor(
    private val sendMessage: suspend (String) -> Result<ChatResponse>,
    private val executeAction: (DeviceAction) -> DeviceActionResult,
    private val canExecuteAction: (DeviceAction) -> Boolean = { true },
    private val processLocalTurn: suspend (String) -> ChatResponse? = { null },
) {
    companion object {
        fun create(
            context: Context,
            canExecuteAction: (DeviceAction) -> Boolean = { true },
            executionMode: DeviceActionExecutionMode = DeviceActionExecutionMode.DIRECT,
        ): AssistantTurnProcessor {
            val localContacts = ContactConversationController(AndroidContactRepository(context))
            val personalizationStore = com.cadria.app.personalization.AndroidPersonalizationStore.get(context)
            val personalization = com.cadria.app.personalization.PersonalizationController(
                personalizationStore, AndroidContactRepository(context, useAliases = false),
                currentDestination = { com.cadria.app.conversation.ConversationContextServices.store.current()?.lastDestination },
                onContactSelected = { com.cadria.app.conversation.ConversationContextServices.store.select(it, action = "WHATSAPP") },
            )
            com.cadria.app.messaging.whatsapp.WhatsAppVoiceServices.configureAliases(context.applicationContext)
            val routines = RoutineSummaryController.create(context)
            val deviceState = DeviceStateController(AndroidDeviceStateProvider(context))
            val apps = AppActionController()
            val capabilities = CapabilityController()
            val scheduledActions = com.cadria.app.scheduled.ScheduledActionConversationController()
            val smartReplies = com.cadria.app.messaging.smartreply.SmartReplyController()
            return AssistantTurnProcessor(
            sendMessage = BackendClient::sendMessage,
            executeAction = { DeviceActionExecutor.execute(context, it, executionMode) },
            canExecuteAction = canExecuteAction,
            processLocalTurn = { message ->
                val personalResponse = personalization.handle(message)
                val confirmed = personalization.takeConfirmedProfile()
                if (confirmed != null) BackendClient.sendMessage("Recuerda que $confirmed").getOrElse { ChatResponse("No pude guardar tu perfil ahora.") }
                else personalResponse ?: smartReplies.handle(message) ?: scheduledActions.handle(message) ?: routines.handle(message) ?: deviceState.handle(message) ?: apps.handle(message) ?: capabilities.handle(message) ?: localContacts.handle(message)
            },
            )
        }
    }

    suspend fun process(message: String): Result<AssistantTurnResult> {
        val text = message.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("La orden está vacía"))

        processLocalTurn(text)?.let { return runCatching { processResponse(it) } }
        return sendMessage(text).mapCatching { response -> processResponse(response) }
    }

    private fun processResponse(response: ChatResponse): AssistantTurnResult {
        response.context?.let { remote ->
            val domain = runCatching { InteractionDomain.valueOf(remote.domain) }.getOrNull()
            if (domain != null) {
                ConversationContextServices.store.rememberEntities(
                    domain,
                    remote.options.map { ContextEntity(it.id, it.label, it.detail, it.type) },
                )
                remote.selected?.let { ConversationContextServices.store.selectEntity(it.id) }
            }
        }
        val action = response.action
            ?: return AssistantTurnResult(
                reply = response.reply,
                action = null,
                actionStatus = AssistantActionStatus.NOT_REQUESTED,
                awaitingFollowUp = response.awaitingFollowUp,
            )

        if (!canExecuteAction(action)) {
            return AssistantTurnResult(
                reply = "Necesito que abras CadrIA para realizar esa acción.",
                action = action,
                actionStatus = AssistantActionStatus.BLOCKED,
                awaitingFollowUp = response.awaitingFollowUp,
            )
        }

        val actionResult = runCatching { executeAction(action) }
            .getOrElse { DeviceActionResult(success = false) }
        return AssistantTurnResult(
            reply = actionResult.reply ?: response.reply,
            action = action,
            actionStatus = if (actionResult.success) {
                AssistantActionStatus.EXECUTED
            } else {
                AssistantActionStatus.FAILED
            },
            actionResult = actionResult,
            awaitingFollowUp = response.awaitingFollowUp,
        )
    }
}
