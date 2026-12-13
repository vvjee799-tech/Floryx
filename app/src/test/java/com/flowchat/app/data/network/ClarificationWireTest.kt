package com.flowchat.app.data.network

import com.flowchat.app.domain.chat.*
import com.flowchat.app.domain.model.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ClarificationWireTest {
    @Test fun schemaAndLinkedAnswersAcrossProtocols() {
        val json = Json { explicitNulls = false }
        val args = """{"questions":[{"question":"Style?","options":[{"title":"Quiet"}]}]}"""
        val answer = Clarification("owner", "run", "message", "destination",
            requireNotNull(ClarificationTool.parse(args))).toggle(0)
        val ask = ChatToolCall("call-1", ClarificationTool.Name, args)
        val tool = ClarificationTool.definition
        val providers = listOf(
            Triple("api.deepseek.com", "deepseek-v4-flash", "tool_call_id"),
            Triple("api.anthropic.com", "claude-sonnet-4-6", "tool_result"),
            Triple("api.openai.com", "gpt-6", "function_call_output"),
            Triple("generativelanguage.googleapis.com", "gemini-2.5-flash", "functionResponse")
        )
        for ((host, model, key) in providers) {
            val provider = ProviderConfig(displayName = "fixture", baseUrl = "https://$host/v1", defaultModel = model)
            val start = ChatRequest(model, listOf(ChatRequestMessage("user", "Plan")), 0.7, 1.0, 4096, tools = listOf(tool))
            val schema = start.toWireBody(provider, true, json).toString()
            assertTrue(host, listOf(tool.name, "questions", "recommended", "multiple").all { it in schema })
            val next = start.copy(tools = emptyList(), messages = start.messages +
                ChatRequestMessage("assistant", "", "prior reasoning", toolCalls = listOf(ask)) +
                ChatRequestMessage("tool", answer.result(), toolCallId = ask.id))
            val wire = next.toWireBody(provider, true, json)
            assertTrue(host, key in wire.toString() && "Quiet" in wire.toString())
            if (host == "api.deepseek.com") {
                val messages = wire.getValue("messages").jsonArray
                assertEquals(ask.id, messages.last().jsonObject.getValue(key).jsonPrimitive.content)
                assertEquals("prior reasoning", messages[1].jsonObject.getValue("reasoning_content").jsonPrimitive.content)
            }
        }
    }
}
