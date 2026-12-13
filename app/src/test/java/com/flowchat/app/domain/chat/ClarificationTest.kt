package com.flowchat.app.domain.chat

import org.junit.Assert.*
import org.junit.Test

class ClarificationTest {
    @Test fun multilingualFreeFormAndDefensiveNormalization() {
        val q = ClarificationTool.parse("""{"questions":[{"question":"地域？","options":[" 京 ","京",null,"",{"title":"西","recommended":true}]},{"title":"Other?","options":[]}]}""")!!
        assertEquals(listOf("京","西"), q.first().options.map { it.title })
        val initial = Clarification("a","run","id","provider",q)
        assertEquals(setOf(1), initial.answer.selected)
        assertFalse(initial.complete)
        val first = initial.toggle(1).change(ClarifyingAnswer(text = "São Paulo"))
        val done = first.copy(step = 1).change(ClarifyingAnswer(text = "日本語"))
        assertTrue(done.complete)
        assertTrue(done.result().contains("São Paulo"))
        assertTrue(done.result().contains("日本語"))
        assertEquals(done, TaskRunMetadata.decode(TaskRunMetadata(logicalTaskId = "a", pendingInput = done).encode())?.pendingInput)
        assertFalse(done.matches(done.copy(owner = "b")))
        assertFalse(done.change(ClarifyingAnswer(setOf(9))).complete)
    }

    @Test fun invalidDataCannotSubmitOrTriggerFromQuotedProse() {
        listOf("{}", "null", "{bad", """{"questions":[]}""", """{"question":true}""",
            """{"questions":[{},{"question":"ok"}]}""", """{"question":"${"x".repeat(513)}"}""",
            "x".repeat(33000)).forEach { assertNull(ClarificationTool.parse(it)) }
        assertNull(ClarificationTool.fallback("sample <request_user_input>{}</request_user_input>"))
        assertFalse(ClarificationTool.unsupported("Timeout"))
        assertTrue(ClarificationTool.unsupported("Model does not support tools"))
    }
}
