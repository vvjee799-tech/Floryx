package com.flowchat.app.domain.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversationTitleTest {
    @Test
    fun createsCompactTitleFromFirstMessageOrAttachment() {
        assertEquals("今天适合去哪里玩？", ConversationTitle.from("今天适合去哪里玩？请结合天气回答", null))
        assertEquals("travel-notes.txt", ConversationTitle.from("", "travel-notes.txt"))
        assertEquals("新聊天", ConversationTitle.from("", null))
        assertEquals("a".repeat(23), ConversationTitle.from("a".repeat(23) + "🚀", null))
    }

    @Test fun acceptsOnlyCompactSingleLineTitles() {
        assertEquals("修复登录超时", ConversationTitle.generated(" 标题：“修复登录超时” "))
        assertEquals("Fix Android login", ConversationTitle.generated("Title: Fix  Android login."))
        for (bad in listOf("", "。", "标题：", "解释\n标题", "a".repeat(57), "<think>秘密</think>", "{\"title\":\"test\"}")) {
            assertNull(bad, ConversationTitle.generated(bad))
        }
    }
}
