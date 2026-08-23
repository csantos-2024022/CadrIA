package com.cadria.app.assistant

import android.content.Context
import com.cadria.app.device.DeviceActionExecutor
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.device.DeviceActionExecutionMode
import com.cadria.app.network.BackendClient
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction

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
) {
    companion object {
        fun create(
            context: Context,
            canExecuteAction: (DeviceAction) -> Boolean = { true },
            executionMode: DeviceActionExecutionMode = DeviceActionExecutionMode.DIRECT,
        ): AssistantTurnProcessor = AssistantTurnProcessor(
            sendMessage = BackendClient::sendMessage,
            executeAction = { DeviceActionExecutor.execute(context, it, executionMode) },
            canExecuteAction = canExecuteAction,
        )
    }

    suspend fun process(message: String): Result<AssistantTurnResult> {
        val text = message.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("La orden está vacía"))

        return sendMessage(text).mapCatching { response -> processResponse(response) }
    }

    private fun processResponse(response: ChatResponse): AssistantTurnResult {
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
