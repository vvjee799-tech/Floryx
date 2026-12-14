package com.flowchat.app.domain.chat

object ConversationTitle {
    private val prefix = Regex("^(?:标题|title)\\s*[:：]\\s*", RegexOption.IGNORE_CASE)
    private val whitespace = Regex("\\s+")

    fun from(message: String, attachmentName: String?): String {
        val text = message.trim().replace(whitespace, " ")
        if (text.isNotEmpty()) {
            val sentenceEnd = text.indexOfFirst { it in setOf('。', '！', '？', '.', '!', '?') }
            val sentence = if (sentenceEnd >= 0) text.take(sentenceEnd + 1) else text
            return sentence.shortened()
        }
        return attachmentName?.trim()?.takeIf { it.isNotEmpty() }?.shortened() ?: "新聊天"
    }

    fun generated(output: String): String? {
        val line = output.trim()
        if (line.any { it.isISOControl() || it in "\u2028\u2029\u202e" }) return null
        val title = line.replaceFirst(prefix, "").trim(' ', '"', '\'', '“', '”', '「', '」', '`', '*')
            .trimEnd('。', '.', '!', '！', '?', '？').trim().replace(whitespace, " ")
        return title.takeIf {
            it.length in 2..56 && it.any(Char::isLetterOrDigit) &&
                it.none { c -> c in "<>{}\u0060" } && !it.startsWith("#") && !it.startsWith("- ")
        }
    }

    private fun String.shortened() = take(MaxLength).dropLastWhile { it.isHighSurrogate() }.trimEnd()

    private const val MaxLength = 24
}
