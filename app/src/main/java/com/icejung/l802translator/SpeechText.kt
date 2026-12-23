package com.icejung.l802translator

/**
 * Cleans markdown-like decorations (**bold**, # headings, backticks, bullet dashes, links)
 * so the TextToSpeech engine reads the text aloud naturally.
 */
internal fun sanitizeForSpeech(text: String): String {
    var s = text
    s = s.replace(Regex("```[a-zA-Z0-9+-]*"), " ")
    s = s.replace("`", "")
    s = s.replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), " ")
    s = s.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
    s = s.replace(Regex("(?m)^\\s{0,3}#{1,6}\\s*"), "")
    s = s.replace("**", "").replace("__", "").replace("~~", "")
    s = s.replace(Regex("(?m)^\\s*[-*•·]\\s+"), "")
    s = s.replace(Regex("(?m)^\\s*>\\s?"), "")
    s = s.lines().joinToString("\n") { line ->
        line.replace(Regex("[ \\t]+"), " ").trim()
    }
    s = s.replace(Regex("\\n{2,}"), "\n")
    return s.trim()
}
