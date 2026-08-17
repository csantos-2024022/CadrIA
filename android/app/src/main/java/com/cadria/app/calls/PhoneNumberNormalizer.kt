package com.cadria.app.calls

object PhoneNumberNormalizer {
    fun normalize(value: String?): String? {
        val source = value?.trim().orEmpty()
        if (source.isBlank()) return null
        val hasInternationalPrefix = source.startsWith('+')
        val digits = source.filter(Char::isDigit)
        if (digits.length !in 4..15) return null
        return if (hasInternationalPrefix) "+$digits" else digits
    }
}
