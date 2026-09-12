package com.cadria.app.ui.chat

/** El chat usa texto plano: elimina solo markup Markdown decorativo conocido. */
object ChatDisplayTextSanitizer {
    fun sanitize(value: String): String = value
        .replace(Regex("(?<!\\*)\\*{1,2}([^*\\n]+?)\\*{1,2}(?!\\*)"), "$1")
        .replace(Regex("(?<!_)_{1,2}([^_\\n]+?)_{1,2}(?!_)"), "$1")
        .replace(Regex("(?m)^#{1,6}\\s+"), "")
}
