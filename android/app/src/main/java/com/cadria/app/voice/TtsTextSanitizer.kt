package com.cadria.app.voice

object TtsTextSanitizer {
    private val fencedCode = Regex("```[\\s\\S]*?```")
    private val markdownImage = Regex("""!\[([^]]*)]\([^)]*\)""")
    private val markdownLink = Regex("\\[([^]]+)]\\((?:https?://)[^)]*\\)", RegexOption.IGNORE_CASE)
    private val url = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

    fun sanitize(input: String): String {
        val original = input.trim()
        if (original.isEmpty()) return ""
        if ((original.startsWith("{") && original.endsWith("}")) ||
            (original.startsWith("[") && original.endsWith("]") && original.contains(":"))
        ) return "Te mostré los detalles en pantalla."
        val hadUrl = url.containsMatchIn(original)
        var hadCode = false
        var value = fencedCode.replace(original) {
            hadCode = true
            " Te mostré el código en pantalla. "
        }
        value = markdownImage.replace(value) { it.groupValues[1] }
        value = markdownLink.replace(value) { it.groupValues[1] }
        value = url.replace(value, " ")
        value = value.lineSequence().joinToString("\n") { line ->
            line
                .replace(Regex("^\\s{0,3}#{1,6}\\s+"), "")
                .replace(Regex("^\\s*>+\\s?"), "")
                .replace(Regex("^\\s*[-+*]\\s+"), "")
                .replace(Regex("^\\s*\\d+[.)]\\s+"), "")
                .replace(Regex("^\\s*(?:[-*_]\\s*){3,}$"), "")
        }
        value = value
            .replace(Regex("`([^`]+)`"), "$1")
            .replace("`", "")
            .replace(Regex("(\\*\\*|__)(.*?)\\1"), "$2")
            .replace(Regex("(?<!\\w)[*_]([^*_\\n]+)[*_](?!\\w)"), "$1")
            .replace(Regex("[\\[\\](){}]"), " ")
            .replace(Regex("[/\\\\]+"), " ")
            .replace(Regex("[\\p{So}\\p{Sk}\\p{Cf}]"), " ")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\s*\\n+\\s*"), ". ")
            .replace(Regex("(?:\\.\\s*){2,}"), ". ")
            .replace(Regex("\\s+([.,:;!?])"), "$1")
            .trim(' ', '.', '\n', '\t')
        if (value.isEmpty()) return when {
            hadCode -> "Te mostré el código en pantalla."
            hadUrl -> "Te dejé el enlace en pantalla."
            else -> ""
        }
        return value
    }
}
