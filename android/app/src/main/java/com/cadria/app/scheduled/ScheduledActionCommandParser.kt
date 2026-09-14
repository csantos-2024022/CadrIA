package com.cadria.app.scheduled

import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.network.DeviceAction

data class ParsedScheduledAction(val action: DeviceAction, val delayMillis: Long)

object ScheduledActionCommandParser {
    fun parse(input: String): ParsedScheduledAction? {
        val text = ContactNormalizer.normalize(input)
        if (text.startsWith("recuerdame") || text.startsWith("recordarme")) return null
        val timing = extractDelay(text) ?: return null
        val command = (text.removeRange(timing.range)).replace(Regex("\\s+"), " ").trim()
        val action = parseAction(command) ?: return null
        return ParsedScheduledAction(action, timing.delayMillis)
    }

    private fun parseAction(text: String): DeviceAction? = when {
        text.matches(Regex("(?:pon|reanuda|continua|sigue)(?: la)? musica")) -> DeviceAction("MEDIA_PLAY")
        text.matches(Regex("pausa(?: la)? musica")) -> DeviceAction("MEDIA_PAUSE")
        text.matches(Regex("(?:pon )?(?:la )?siguiente cancion")) -> DeviceAction("MEDIA_NEXT")
        text.matches(Regex("(?:pon )?(?:la )?(?:cancion )?anterior")) -> DeviceAction("MEDIA_PREVIOUS")
        text.matches(Regex("(?:silencia|mutea)(?: la musica| el volumen)?")) -> DeviceAction("VOLUME_MUTE")
        Regex("(?:pon )?(?:el )?volumen (?:al|a) (\\d{1,3}) ?%?").matchEntire(text) != null -> {
            val value = Regex("(\\d{1,3})").find(text)!!.value.toInt().coerceIn(0, 100)
            DeviceAction("VOLUME_SET", target = value.toString())
        }
        Regex("(?:pon|ponme|reproduce) (.+)").matchEntire(text) != null -> {
            val query = Regex("(?:pon|ponme|reproduce) (.+)").matchEntire(text)!!.groupValues[1]
            if (query == "musica") DeviceAction("MEDIA_PLAY") else DeviceAction("MEDIA_SEARCH_AND_PLAY", query = query)
        }
        else -> null
    }

    private data class Timing(val range: IntRange, val delayMillis: Long)

    private fun extractDelay(text: String): Timing? {
        val match = Regex("(?:^| )en (media hora|(?:\\d+|un|una|dos|tres|cuatro|cinco|diez|quince|veinte|treinta) (?:segundos?|minutos?|horas?))(?:$| )").find(text) ?: return null
        val expression = match.groupValues[1]
        val millis = if (expression == "media hora") 30 * 60_000L else {
            val parts = expression.split(" ")
            val amount = number(parts[0]) ?: return null
            when {
                parts[1].startsWith("segundo") -> amount * 1_000L
                parts[1].startsWith("hora") -> amount * 60 * 60_000L
                else -> amount * 60_000L
            }
        }
        return Timing(match.range, millis)
    }

    private fun number(value: String): Long? = value.toLongOrNull() ?: mapOf(
        "un" to 1L, "una" to 1L, "dos" to 2L, "tres" to 3L, "cuatro" to 4L, "cinco" to 5L,
        "diez" to 10L, "quince" to 15L, "veinte" to 20L, "treinta" to 30L,
    )[value]
}
