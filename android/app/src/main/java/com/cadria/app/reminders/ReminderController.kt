package com.cadria.app.reminders

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.network.DeviceAction
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ReminderController(
    private val context: Context?,
    private val repository: ReminderRepository = SharedPreferencesReminderRepository(requireNotNull(context)),
    private val scheduler: ReminderScheduler = AlarmManagerReminderScheduler(requireNotNull(context)),
    private val now: () -> Long = System::currentTimeMillis,
    private val notificationsAllowed: () -> Boolean = {
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(requireNotNull(context), Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    },
) {
    fun execute(action: DeviceAction): DeviceActionResult = when (action.type) {
        "CREATE_REMINDER" -> create(action)
        "LIST_REMINDERS" -> list()
        "CANCEL_REMINDER" -> cancel(action.query)
        else -> DeviceActionResult(false, "La acción de recordatorio no es válida.")
    }

    private fun create(action: DeviceAction): DeviceActionResult {
        if (!notificationsAllowed()) {
            return DeviceActionResult(false, "Necesito permiso para mostrar el recordatorio.", Manifest.permission.POST_NOTIFICATIONS)
        }
        val text = action.text?.trim()?.takeIf { it.isNotEmpty() && it.length <= 200 }
            ?: return DeviceActionResult(false, "No entendí qué quieres que te recuerde.")
        val trigger = runCatching { Instant.parse(action.triggerAt).toEpochMilli() }.getOrNull()
            ?: return DeviceActionResult(false, "La fecha del recordatorio no es válida.")
        if (trigger <= now()) return DeviceActionResult(false, "Esa hora ya pasó. No creé el recordatorio.")
        val reminder = repository.create(text, trigger, now())
        val result = scheduler.schedule(reminder)
        if (!result.scheduled) { repository.updateStatus(reminder.id, ReminderStatus.CANCELLED); return DeviceActionResult(false, "No pude programar el recordatorio.") }
        val precision = if (result.exact) "" else " Android podría retrasarlo unos minutos."
        return DeviceActionResult(true, "Listo. Te lo recordaré ${format(trigger)}.$precision")
    }

    private fun list(): DeviceActionResult {
        val reminders = repository.listScheduled().filter { it.triggerAt > now() }
        if (reminders.isEmpty()) return DeviceActionResult(true, "No tienes recordatorios pendientes.")
        val shown = reminders.take(5).joinToString(". ") { "${it.text}, ${format(it.triggerAt)}" }
        val more = reminders.size - 5
        return DeviceActionResult(true, "Tus próximos recordatorios son: $shown.${if (more > 0) " También tienes $more más." else ""}")
    }

    private fun cancel(query: String?): DeviceActionResult {
        val normalized = normalize(query.orEmpty())
        if (normalized.isBlank()) return DeviceActionResult(false, "Dime qué recordatorio quieres cancelar.")
        val matches = repository.listScheduled().filter { normalize(it.text) == normalized || normalize(it.text).contains(normalized) }
        if (matches.isEmpty()) return DeviceActionResult(false, "No encontré ese recordatorio.")
        if (matches.size > 1) return DeviceActionResult(false, "Encontré varios recordatorios parecidos. Dime cuál quieres cancelar.")
        scheduler.cancel(matches.single().id)
        repository.updateStatus(matches.single().id, ReminderStatus.CANCELLED)
        return DeviceActionResult(true, "Listo, cancelé ese recordatorio.")
    }

    private fun format(value: Long): String = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'a las' HH:mm")
        .withLocale(java.util.Locale.forLanguageTag("es-GT")).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(value))
    private fun normalize(value: String) = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace("\\p{M}+".toRegex(), "").trim()
}
