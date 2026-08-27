package com.cadria.app.routines

import android.content.Context
import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.messaging.MessagingStore
import com.cadria.app.messaging.RecentConversation
import com.cadria.app.network.ChatResponse
import com.cadria.app.reminders.Reminder
import com.cadria.app.reminders.ReminderRepository
import com.cadria.app.reminders.SharedPreferencesReminderRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class RoutineSummaryController(
    private val reminders: () -> List<Reminder>,
    private val conversations: () -> List<RecentConversation>,
    private val context: ConversationContextStore = ConversationContextServices.store,
    private val now: () -> Long = System::currentTimeMillis,
    private val zoneId: ZoneId = ZoneId.of("America/Guatemala"),
    private val calendarSummary: suspend (Long) -> String? = { null },
) {
    companion object {
        fun create(context: Context): RoutineSummaryController {
            val repository: ReminderRepository = SharedPreferencesReminderRepository(context)
            return RoutineSummaryController(
                repository::listScheduled,
                MessagingStore.conversations::conversations,
                calendarSummary = { dayOffset ->
                    com.cadria.app.network.BackendClient.sendMessage(
                        if (dayOffset == 0L) "Consulta mi calendario hoy" else "Consulta mi calendario mañana"
                    ).getOrNull()?.reply
                },
            )
        }
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.forLanguageTag("es-GT"))
        private val MORNING = setOf("buenos dias", "buenos dias cadria", "cuentame mi dia", "dame mi resumen de hoy", "dame mi resumen del dia")
        private val TODAY = setOf("que tengo para hoy", "que tengo hoy", "que tengo pendiente hoy")
        private val TOMORROW = setOf("que tengo manana", "que tengo para manana")
        private val NIGHT = setOf("buenas noches", "buenas noches cadria", "me voy a dormir", "antes de dormir que tengo pendiente")
        private val FOLLOW_UP = setOf("cuales", "cuales son", "que recordatorios", "leemelos")
    }

    suspend fun handle(input: String): ChatResponse? {
        val message = ContactNormalizer.normalize(input).removePrefix("cadria ").trim()
        return when {
            message in MORNING -> summary(0, "Buenos días.", "ROUTINE_TODAY")
            message in TODAY -> summary(0, null, "ROUTINE_TODAY")
            message in TOMORROW -> summary(1, null, "ROUTINE_TOMORROW")
            message in NIGHT -> summary(1, "Buenas noches.", "ROUTINE_TOMORROW")
            message in FOLLOW_UP -> followUp()
            else -> null
        }
    }

    private suspend fun summary(dayOffset: Long, greeting: String?, action: String): ChatResponse {
        val date = Instant.ofEpochMilli(now()).atZone(zoneId).toLocalDate().plusDays(dayOffset)
        val dayReminders = runCatching { reminders() }.getOrDefault(emptyList())
            .filter { Instant.ofEpochMilli(it.triggerAt).atZone(zoneId).toLocalDate() == date && it.triggerAt > now() }
            .sortedBy { it.triggerAt }
        val recent = if (dayOffset == 0L) {
            runCatching { conversations() }.getOrDefault(emptyList()).filter { it.messages.isNotEmpty() }
        } else emptyList()
        context.rememberRoutine(dayReminders.map { it.id }, recent.map { it.id }, action)

        val parts = mutableListOf<String>()
        greeting?.let(parts::add)
        if (dayOffset == 0L && greeting != null) parts += "Son las ${TIME.format(Instant.ofEpochMilli(now()).atZone(zoneId))}."
        parts += reminderSummary(dayReminders, dayOffset)
        calendarSummary(dayOffset)?.takeIf { it.isNotBlank() }?.let(parts::add)

        if (dayOffset == 0L) {
            if (recent.isNotEmpty()) {
                val names = recent.take(3).mapNotNull { it.title?.takeIf(String::isNotBlank) }
                parts += if (names.isEmpty()) {
                    "También tienes mensajes recientes en ${recent.size} conversaciones."
                } else {
                    "También tienes mensajes recientes de ${joinNaturally(names)}."
                }
            }
        }
        return ChatResponse(parts.joinToString(" "))
    }

    private fun followUp(): ChatResponse? {
        val snapshot = context.current() ?: return null
        if (snapshot.lastAction !in setOf("ROUTINE_TODAY", "ROUTINE_TOMORROW")) return null
        val ids = snapshot.recentReminderIds
        if (ids.isEmpty()) return ChatResponse("No mencioné recordatorios pendientes.")
        val current = runCatching { reminders() }.getOrDefault(emptyList()).associateBy { it.id }
        val selected = ids.mapNotNull(current::get).sortedBy { it.triggerAt }
        if (selected.isEmpty()) return ChatResponse("Esos recordatorios ya no están pendientes.")
        return ChatResponse("Los recordatorios son: " + selected.take(5).joinToString(". ") { reminderDetail(it) } + ".")
    }

    private fun reminderSummary(values: List<Reminder>, dayOffset: Long): String {
        val day = if (dayOffset == 0L) "hoy" else "mañana"
        if (values.isEmpty()) return "No tienes recordatorios pendientes para $day."
        val shown = values.take(5)
        val details = shown.joinToString(". ") { reminderDetail(it) }
        val more = values.size - shown.size
        return "Tienes ${values.size} recordatorio${if (values.size == 1) "" else "s"} para $day: $details." +
            if (more > 0) " También tienes $more más." else ""
    }

    private fun reminderDetail(reminder: Reminder) =
        "${reminder.text}, a las ${TIME.format(Instant.ofEpochMilli(reminder.triggerAt).atZone(zoneId))}"

    private fun joinNaturally(values: List<String>) = when (values.size) {
        1 -> values.single()
        2 -> values.joinToString(" y ")
        else -> values.dropLast(1).joinToString(", ") + " y " + values.last()
    }

}
