package com.flowchat.app.data.network

import com.flowchat.app.domain.chat.ReplyPolicy
import com.flowchat.app.domain.model.*
import com.flowchat.app.domain.provider.ProviderTemplates
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class NativeSearchTest {
    private val json = Json { explicitNulls = false }
    private val local = ChatToolDefinition("observe_screen", "Observe", buildJsonObject { put("type", "object") })
    private fun provider(id: String) = ProviderTemplates.popularPresets().single { it.id == "preset-$id" }.let {
        ProviderConfig(displayName = it.displayName, baseUrl = it.baseUrl, defaultModel = it.defaultModel)
    }
    private fun task(p: ProviderConfig) = ChatRequest(p.defaultModel, listOf(ChatRequestMessage("user", "Today?")),
        0.7, 1.0, null, tools = listOf(local), toolChoice = "auto", parallelToolCalls = false, allowNativeSearch = true)

    @Test fun hostedSearchAlongsideFunctionsIsOptionalInBothTransportModes() {
        for (id in listOf("chatgpt", "grok", "claude", "gemini", "qwen", "glm")) {
            val p = provider(id)
            for (stream in listOf(true, false)) {
                val body = task(p).toWireBody(p, stream, json)
                val tools = body.getValue("tools").jsonArray
                assertTrue(tools.first().toString().contains("observe_screen"))
                assertEquals(if (id == "qwen") 1 else 2, tools.size)
                val search = tools.last().jsonObject
                when (id) {
                    "chatgpt", "grok" -> {
                        assertEquals(ModelProtocol.Responses, task(p).protocolFor(p))
                        assertEquals(buildJsonObject { put("type", "web_search") }, search)
                        assertEquals(JsonPrimitive("auto"), body["tool_choice"])
                        assertEquals(JsonPrimitive(false), body["parallel_tool_calls"])
                    }
                    "gemini" -> {
                        assertTrue(search.containsKey("googleSearch"))
                        val config = body.getValue("toolConfig").jsonObject
                        assertEquals(JsonPrimitive(true), config["includeServerSideToolInvocations"])
                        assertEquals(JsonPrimitive("AUTO"), config.getValue("functionCallingConfig").jsonObject["mode"])
                    }
                    "claude" -> {
                        assertEquals(JsonPrimitive("web_search_20250305"), search["type"])
                        assertEquals(JsonPrimitive("auto"), body.getValue("tool_choice").jsonObject["type"])
                    }
                    "qwen" -> {
                        assertEquals(JsonPrimitive(true), body["enable_search"])
                        assertFalse("forced_search" in body.toString())
                    }
                    "glm" -> {
                        assertEquals(JsonPrimitive("web_search"), search["type"])
                        assertEquals(JsonPrimitive(true), search.getValue("web_search").jsonObject["enable"])
                        assertFalse("function" in search)
                    }
                }
            }
            assertNull(ReplyPolicy.finalization(task(p), "done").nativeSearch(p))
            assertNull(task(p).copy(toolChoice = "none").nativeSearch(p))
            assertNull(task(p).copy(toolChoice = "required").nativeSearch(p))
            assertNull(task(p).nativeSearch(p.copy(baseUrl = "https://proxy.example/${p.baseUrl}")))
        }
    }

    @Test fun incompatibleModelsAndGatewaysKeepTheirOriginalProtocol() {
        val p = provider("chatgpt")
        val proxy = p.copy(baseUrl = "https://api.openai.com.example.org/v1")
        assertEquals(ModelProtocol.ChatCompletions, task(p).protocolFor(proxy))
        assertEquals(task(p).copy(allowNativeSearch = false).toWireBody(proxy, true, json), task(p).toWireBody(proxy, true, json))
        assertNull(task(p).copy(model = "gpt-5", thinkingEffort = ThinkingEffort.Minimal).nativeSearch(p))
        assertNull(task(p).copy(model = "gpt-5-chat-latest").nativeSearch(p))
        assertNull(task(p).copy(tools = listOf(local.copy(name = "web_search"))).nativeSearch(p))
        val gemini = provider("gemini")
        val legacy = task(gemini).copy(model = "gemini-2.5-pro")
        assertNull(legacy.nativeSearch(gemini))
        assertEquals(NativeSearch.Google, legacy.copy(tools = emptyList()).nativeSearch(gemini))
        assertFalse(task(p).nativeSearchRejected(p, "HTTP 429: web_search quota"))
        assertFalse(task(p).nativeSearchRejected(p, "HTTP 400: invalid messages"))
        assertFalse(task(p).nativeSearchRejected(p, "HTTP 500: web search failed"))
    }

    @Test fun deepSeekUsesTheModelSpecificToolAndPreservesLimitsHistoryAndUsage() {
        val p = provider("deepseek")
        for ((model, type) in mapOf("deepseek-flash" to "deepseek_web_search", "deepseek-v4-pro" to "web_search")) {
            val request = task(p).copy(model = model, messages = listOf(
                ChatRequestMessage("assistant", "old reply", historical = true), ChatRequestMessage("user", "news")))
            val body = request.toWireBody(p, true, json)
            assertEquals(JsonPrimitive(type), body.getValue("tools").jsonArray.last().jsonObject["type"])
            assertEquals(JsonPrimitive(65536), body["max_output_tokens"])
            assertEquals(JsonPrimitive("user"), body.getValue("input").jsonArray.first().jsonObject["role"])
            assertFalse(body.containsKey("include"))
            val off = request.copy(enableThinking = false).toWireBody(p, false, json)
            assertEquals(JsonPrimitive("none"), off.getValue("reasoning").jsonObject["effort"])
            assertEquals(JsonPrimitive(8192), off["max_output_tokens"])
            assertEquals(ModelProtocol.ChatCompletions, request.copy(allowNativeSearch = false).protocolFor(p))
        }
        val usage = com.flowchat.app.data.usage.DeepSeekUsage.parse(
            """data: {"type":"response.completed","response":{"usage":{"input_tokens":42,"output_tokens":10,"input_tokens_details":{"cached_tokens":30}}}}""")
        assertEquals(com.flowchat.app.data.usage.TokenUsage(42, 10, 30), usage)
    }

    @Test fun onlyClientFunctionsAreDispatchedAndHostedOutputSurvivesTheNextTurn() {
        val p = provider("chatgpt")
        val parser = NativeModelStreamParser(ModelProtocol.Responses, json)
        parser.parseLine("""data: {"type":"response.web_search_call.searching"}""")
        assertTrue(parser.hasPartialOutput)
        parser.parseLine("""data: {"type":"response.output_text.delta","delta":"新🌍闻"}""")
        val output = """[{"type":"web_search_call","id":"ws_1"},{"type":"message","content":[{"type":"output_text","text":"新🌍闻","annotations":[{"type":"url_citation","end_index":2,"url":"https://example.org/news"},{"type":"url_citation","url":"javascript:foo"}]}]},{"type":"function_call","call_id":"a","name":"observe_screen","arguments":"{}"}]"""
        val result = parser.parseLine("""data: {"type":"response.completed","response":{"output":$output}}""")
        assertEquals(ChatDelta.Content("新🌍 [example.org](<https://example.org/news>)闻", true), result[1])
        assertEquals(ChatDelta.ToolCalls(listOf(ChatToolCall("a", "observe_screen", "{}"))), result.last())
        val blocks = (result.first() as ChatDelta.ProviderData).blocks
        val closing = task(p).copy(allowNativeSearch = false, tools = emptyList(), toolChoice = null, parallelToolCalls = null,
            messages = listOf(ChatRequestMessage("assistant", providerData = blocks), ChatRequestMessage("tool", "ok", toolCallId = "a")))
        val body = closing.toWireBody(p, true, json)
        assertEquals(blocks.first(), body.getValue("input").jsonArray.first())
        assertFalse("tools" in body)
    }

    @Test fun claudePreservesServerResultsAndCitationsWithoutCallingLocalSearch() {
        val parser = NativeModelStreamParser(ModelProtocol.Anthropic, json)
        fun event(data: String) = parser.parseLine("data: $data")
        event("""{"type":"content_block_start","index":0,"content_block":{"type":"server_tool_use","id":"s","name":"web_search","input":{}}}""")
        event("""{"type":"content_block_start","index":1,"content_block":{"type":"web_search_tool_result","tool_use_id":"s","content":[{"encrypted_content":"secret"}]}}""")
        event("""{"type":"content_block_start","index":2,"content_block":{"type":"text","text":""}}""")
        event("""{"type":"content_block_delta","index":2,"delta":{"type":"text_delta","text":"News"}}""")
        event("""{"type":"content_block_delta","index":2,"delta":{"type":"citations_delta","citation":{"type":"web_search_result_location","url":"https://example.org"}}}""")
        val result = event("""{"type":"message_stop"}""")
        assertTrue((result.first() as ChatDelta.ProviderData).blocks.last().jsonObject.containsKey("citations"))
        assertEquals(ChatDelta.Content("News [example.org](<https://example.org>)", true), result[1])
        assertEquals(ChatDelta.Done, result.last())
    }

    @Test fun geminiShowsSourceLinksWithoutExecutingServerToolCallsOrRenderingHtml() {
        val result = GeminiStreamParser(json).parseCompletion("""{"candidates":[{"content":{"parts":[{"toolCall":{"name":"google_search"}},{"text":"Answer"}]},"groundingMetadata":{"groundingChunks":[{"web":{"uri":"https://example.org/1"}},{"web":{"uri":"https://example.org/1"}}],"searchEntryPoint":{"renderedContent":"<script>secret</script>"}},"finishReason":"STOP"}]}""")
        assertEquals(listOf("Answer", "\n\n[example.org](<https://example.org/1>)"), result.filterIsInstance<ChatDelta.Content>().map { it.text })
        assertEquals(ChatDelta.Done, result.last())
    }
}
