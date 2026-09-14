package com.cadria.app.scheduled

import android.content.Context
import com.cadria.app.conversation.ContextEntity
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.conversation.InteractionDomain
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ScheduledActionController(
    context: Context? = null,
    private val repository: ScheduledActionRepository = SharedPreferencesScheduledActionRepository(requireNotNull(context)),
    private val scheduler: ScheduledActionScheduler = AlarmManagerScheduledActionScheduler(requireNotNull(context)),
    private val conversationContext: ConversationContextStore = ConversationContextServices.store,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun execute(action: DeviceAction): DeviceActionResult = when (action.type) {
        "CREATE_SCHEDULED_ACTION" -> create(action)
        "LIST_SCHEDULED_ACTIONS" -> list()
        "CANCEL_SCHEDULED_ACTION" -> cancel(action.query)
        else -> DeviceActionResult(false, "La acción programada no es válida.")
    }

    private fun create(request: DeviceAction): DeviceActionResult {
        val type = request.scheduledActionType?.takeIf { it in SUPPORTED }
            ?: return DeviceActionResult(false, "Esa acción no se puede programar.")
        val executeAt = runCatching { Instant.parse(request.triggerAt).toEpochMilli() }.getOrNull()
            ?: return DeviceActionResult(false, "No entendí cuándo debo ejecutar la acción.")
        if (executeAt <= now()) return DeviceActionResult(false, "Ese momento ya pasó.")
        val payload = DeviceAction(type, target = request.target, query = request.query, videoId = request.videoId)
        val record = repository.create(payload, executeAt, now())
        if (!scheduler.schedule(record)) {
            repository.updateStatus(record.id, ScheduledActionStatus.FAILED)
            return DeviceActionResult(false, "No pude programar esa acción.")
        }
        return DeviceActionResult(true, "Listo. ${description(payload)} ${format(executeAt)}.")
    }

    private fun list(): DeviceActionResult {
        val pending = repository.listPending().filter { it.executeAt > now() }
        if (pending.isEmpty()) return DeviceActionResult(true, "No tienes acciones programadas pendientes.")
        conversationContext.rememberEntities(InteractionDomain.SCHEDULED_ACTIONS, pending.take(5).map {
            ContextEntity("scheduled:${it.id}", description(it.action), format(it.executeAt), "SCHEDULED_ACTION")
        })
        return DeviceActionResult(true, "Tus acciones programadas son: " + pending.take(5).mapIndexed { index, item ->
            "${index + 1}. ${description(item.action)} ${format(item.executeAt)}"
        }.joinToString(". ") + ".")
    }

    private fun cancel(query: String?): DeviceActionResult {
        val pending = repository.listPending()
        val normalized = query.orEmpty().trim()
        val matches = when {
            normalized == "ALL" -> pending
            normalized.startsWith("ID:") -> pending.filter { it.id == normalized.removePrefix("ID:").toIntOrNull() }
            CLOCK_QUERY.matches(normalized) -> {
                val match = CLOCK_QUERY.matchEntire(normalized)!!
                val hour = match.groupValues[1].toInt()
                val minute = match.groupValues[2].takeIf(String::isNotBlank)?.toInt() ?: 0
                pending.filter {
                    val time = Instant.ofEpochMilli(it.executeAt).atZone(ZoneId.systemDefault())
                    time.hour == hour && time.minute == minute
                }
            }
            else -> pending.filter { description(it.action).contains(normalized, ignoreCase = true) }
        }
        if (matches.isEmpty()) return DeviceActionResult(false, "No encontré esa acción programada.")
        if (matches.size > 1 && normalized != "ALL") {
            conversationContext.rememberEntities(InteractionDomain.SCHEDULED_ACTIONS, matches.take(5).map {
                ContextEntity("scheduled:${it.id}", description(it.action), format(it.executeAt), "SCHEDULED_ACTION")
            })
            return DeviceActionResult(false, "Encontré varias acciones. Dime cuál quieres cancelar.")
        }
        matches.forEach { scheduler.cancel(it.id); repository.updateStatus(it.id, ScheduledActionStatus.CANCELLED) }
        return DeviceActionResult(true, if (matches.size == 1) "Listo, cancelé esa acción programada." else "Listo, cancelé todas las acciones programadas.")
    }

    private fun description(action: DeviceAction): String = when (action.type) {
        "MEDIA_PLAY" -> "Reanudar la música"
        "MEDIA_PAUSE" -> "Pausar la música"
        "MEDIA_NEXT" -> "Poner la siguiente canción"
        "MEDIA_PREVIOUS" -> "Poner la canción anterior"
        "MEDIA_SEARCH_AND_PLAY" -> "Reproducir ${action.query.orEmpty()}"
        "VOLUME_SET" -> "Poner el volumen al ${action.target}%"
        "VOLUME_MUTE" -> "Silenciar el volumen"
        else -> "Acción"
    }

    private fun format(value: Long) = DateTimeFormatter.ofPattern("EEEE d 'a las' HH:mm")
        .withLocale(java.util.Locale.forLanguageTag("es-GT")).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(value))

    companion object {
        val SUPPORTED = setOf("MEDIA_PLAY", "MEDIA_PAUSE", "MEDIA_NEXT", "MEDIA_PREVIOUS", "MEDIA_SEARCH_AND_PLAY", "VOLUME_SET", "VOLUME_MUTE")
        private val CLOCK_QUERY = Regex("(?:accion )?(?:de )?las (\\d{1,2})(?::(\\d{2}))?")
    }
}
