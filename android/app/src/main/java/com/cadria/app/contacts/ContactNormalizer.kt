package com.cadria.app.contacts

import java.text.Normalizer
import java.util.Locale

object ContactNormalizer {
    private val combiningMarks = Regex("\\p{M}+")
    private val decorations = Regex("[^\\p{L}\\p{N}\\s]")
    private val spaces = Regex("\\s+")

    fun normalize(value: String): String = spaces.replace(
        decorations.replace(
            combiningMarks.replace(
                Normalizer.normalize(value, Normalizer.Form.NFD).lowercase(Locale.ROOT),
                "",
            ),
            " ",
        ),
        " ",
    ).trim()

    fun tokens(value: String): Set<String> = normalize(value)
        .split(' ')
        .filterTo(linkedSetOf()) { it.isNotBlank() }

    fun normalizeLabel(value: String?): String = when (normalize(value.orEmpty())) {
        "movil", "mobile", "celular", "cell" -> "movil"
        "trabajo", "work", "oficina" -> "trabajo"
        "casa", "home", "hogar" -> "casa"
        else -> normalize(value.orEmpty())
    }
}
