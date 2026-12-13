package com.flowchat.app.data.network

import com.flowchat.app.domain.chat.ChatRequestFactory
import com.flowchat.app.domain.model.*
import com.flowchat.app.domain.terminal.TerminalToolDefinitions
import com.flowchat.app.domain.tools.AgentToolDefinitions
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PromptPrefixTest {
    private val providers = listOf(
        "https://api.deepseek.com" to "deepseek-flash",
        "https://gateway.example/v1" to "deepseek-ai/DeepSeek-V4-Flash",
        "https://openrouter.ai/api/v1" to "deepseek/deepseek-v4-flash"
    )
    private val first = Message("one", "c", MessageRole.User, "请概括这份资料。", attachmentName = "note.txt",
        attachmentText = "山间的气温下降了。".repeat(500))
    private val followUp = listOf(first, Message("answer", "c", MessageRole.Assistant, "气温下降。"),
        Message("two", "c", MessageRole.User, "再精简一些。"))

    private fun wire(host: String, model: String, history: List<Message>, search: Boolean, stream: Boolean,
                     target: String? = null, memories: List<String> = emptyList()): JsonObject {
        val provider = ProviderConfig(displayName = "Fixture", baseUrl = host, defaultModel = model)
        val conversation = Conversation("c", providerId = "p", modelName = model, systemPrompt = "简洁")
        val chat = ChatRequestFactory.create(conversation, history, thinkingFormat = "简短", relevantMemories = memories)
        val tools = AgentToolDefinitions.withLifestyleTools(chat, includeWebSearch = false, exactLaunchTarget = target)
        val request = TerminalToolDefinitions.attach(tools, true).copy(allowNativeSearch = search)
        val body = request.toWireBody(provider, stream, Json)
        assertEquals(model, body.getValue("model").jsonPrimitive.content)
        assertEquals(search && host == "https://api.deepseek.com", "input" in body)
        return body
    }

    private fun JsonObject.inputs() = (get("input") ?: getValue("messages")).jsonArray

    @Test fun unchangedConfigurationKeepsAllPreviousInputMessagesAcrossFlashRoutes() {
        for ((host, model) in providers) for (search in listOf(false, true)) for (stream in listOf(false, true)) {
            val initial = wire(host, model, listOf(first), search, stream)
            val next = wire(host, model, followUp, search, stream)
            assertEquals(initial.getValue("tools").toString(), next.getValue("tools").toString())
            val prefix = JsonArray(next.inputs().take(initial.inputs().size))
            assertEquals(initial.inputs().toString(), prefix.toString())
            assertTrue(initial.inputs().last().toString().contains("山间的气温"))
            assertEquals("再精简一些。", next.inputs().last().jsonObject.getValue("content").jsonPrimitive.content)
        }
    }

    @Test fun changingAppAndMemoryOnlyChangesTheTailAndNeverReplaysStaleHints() {
        for ((host, model) in providers) {
            val initial = wire(host, model, listOf(first), true, true, "地图", listOf("旧偏好"))
            val next = wire(host, model, followUp, true, true, "相册", listOf("新偏好"))
            assertEquals(initial.getValue("tools").toString(), next.getValue("tools").toString())
            val index = initial.inputs().lastIndex
            assertEquals(initial.inputs().dropLast(1), next.inputs().take(index))
            val original = initial.inputs().last().jsonObject.getValue("content").jsonPrimitive.content
            val retained = next.inputs()[index].jsonObject.getValue("content").jsonPrimitive.content
            assertTrue(retained.length > 4000 && original.startsWith(retained))
            assertTrue(original.contains("地图") && original.contains("旧偏好"))
            assertFalse(next.toString().contains("地图") || next.toString().contains("旧偏好"))
            assertTrue(next.inputs().last().toString().contains("新偏好"))
            assertTrue(next.inputs().last().toString().contains("相册"))
        }
    }
}
