package com.cadria.app.scheduled

import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.conversation.InteractionDomain
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction
import java.time.Instant

class ScheduledActionConversationController(
    private val context: ConversationContextStore = ConversationContextServices.store,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun handle(input: String): ChatResponse? {
        val normalized = ContactNormalizer.normalize(input)
        if (normalized.startsWith("recuerdame")) return null
        ScheduledActionCommandParser.parse(input)?.let { parsed ->
            return ChatResponse(
                "Programando la acción.",
                DeviceAction(
                    type = "CREATE_SCHEDULED_ACTION", target = parsed.action.target, query = parsed.action.query,
                    videoId = parsed.action.videoId, triggerAt = Instant.ofEpochMilli(now() + parsed.delayMillis).toString(),
                    scheduledActionType = parsed.action.type,
                ),
            )
        }
        if (normalized in LIST_COMMANDS || normalized.startsWith("cuando vas a ")) {
            return ChatResponse("Consultando acciones programadas.", DeviceAction("LIST_SCHEDULED_ACTIONS"))
        }
        if (normalized in CANCEL_ALL) return ChatResponse("Cancelando acciones programadas.", DeviceAction("CANCEL_SCHEDULED_ACTION", query = "ALL"))
        if (normalized.startsWith("cancela ")) {
            val reference = normalized.removePrefix("cancela ").removePrefix("la accion de ").removePrefix("lo de ")
            resolveOrdinal(reference)?.let { return ChatResponse("Cancelando la acción.", DeviceAction("CANCEL_SCHEDULED_ACTION", query = "ID:$it")) }
            return ChatResponse("Cancelando la acción.", DeviceAction("CANCEL_SCHEDULED_ACTION", query = reference))
        }
        if (context.current()?.currentDomain == InteractionDomain.SCHEDULED_ACTIONS) {
            ordinalIndex(normalized)?.let { index ->
                val selected = context.selectEntity(index) ?: return ChatResponse("No existe esa opción.")
                return ChatResponse("${selected.label}, ${selected.detail}.")
            }
            if (normalized in setOf("esa", "esa accion")) context.current()?.selectedEntity?.let { return ChatResponse("${it.label}, ${it.detail}.") }
            if (normalized == "la otra") selectOther()?.let { return ChatResponse("${it.label}, ${it.detail}.") }
        }
        return null
    }

    private fun resolveOrdinal(value: String): Int? {
        if (value == "la otra") return selectOther()?.id?.removePrefix("scheduled:")?.toIntOrNull()
        val index = ordinalIndex(value) ?: return null
        val selected = context.selectEntity(index) ?: return null
        return selected.id.removePrefix("scheduled:").toIntOrNull()
    }

    private fun selectOther() = context.current()?.let { current ->
        if (current.recentEntities.size != 2 || current.selectedEntity == null) null
        else current.recentEntities.singleOrNull { it.id != current.selectedEntity.id }?.let { context.selectEntity(it.id) }
    }

    private fun ordinalIndex(value: String): Int? = when (value) {
        "la primera", "primera", "el primero", "primero" -> 0
        "la segunda", "segunda", "el segundo", "segundo" -> 1
        "la tercera", "tercera", "el tercero", "tercero" -> 2
        "la ultima", "ultima", "el ultimo", "ultimo" -> context.current()?.recentEntities?.lastIndex
        else -> null
    }

    private companion object {
        val LIST_COMMANDS = setOf("que acciones tengo programadas", "que tengo programado", "que programe para despues")
        val CANCEL_ALL = setOf("cancela todas las acciones programadas", "cancela todas mis acciones programadas")
    }
}
