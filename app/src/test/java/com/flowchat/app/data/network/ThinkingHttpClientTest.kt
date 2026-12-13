package com.flowchat.app.data.network

import com.flowchat.app.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.serialization.kotlinx.json.json
import java.io.EOFException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThinkingHttpClientTest {
    private val json = Json { explicitNulls = false; ignoreUnknownKeys = true }
    private fun request(model: String) = ChatRequest(model, listOf(ChatRequestMessage("user", "hello")), 0.7, 1.0, null,
        enableThinking = true, thinkingEffort = ThinkingEffort.High)
    private fun http(engine: MockEngine) = HttpClient(engine) {
        install(ContentNegotiation) { json(this@ThinkingHttpClientTest.json) }
        install(HttpTimeout)
    }

    private val testProvider = ProviderConfig(displayName = "Test", baseUrl = "https://example.test/v1", defaultModel = "test")
    private val sseHeaders = headersOf(HttpHeaders.ContentType, "text/event-stream")

    @Test fun searchTasksDispatchToResponsesAndKeepTheOriginalTools() = runTest {
        for ((host, model, tool) in listOf(Triple("api.deepseek.com", "deepseek-flash", "deepseek_web_search"),
            Triple("api.openai.com/v1", "gpt-5.4-mini", "web_search"))) {
            val engine = MockEngine { sent ->
                assertEquals("/" + host.substringAfter('/', "").let { if (it.isEmpty()) "" else "$it/" } + "responses", sent.url.encodedPath)
                val body = json.parseToJsonElement((sent.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
                assertEquals(listOf("function", tool), body.getValue("tools").jsonArray.map { it.jsonObject.getValue("type").jsonPrimitive.content })
                respond("""data: {"type":"response.completed","response":{"output":[{"type":"message","content":[{"type":"output_text","text":"ok"}]}]}}""" + "\n\n", headers = sseHeaders)
            }
            http(engine).use { client ->
                val task = request(model).copy(allowNativeSearch = true, tools = listOf(ChatToolDefinition("read", "Read", buildJsonObject {})))
                val provider = testProvider.copy(baseUrl = "https://$host", defaultModel = model)
                val events = KtorOpenAiCompatibleClient(client, json).streamChat(task, provider, null).toList()
                assertTrue(ChatDelta.Content("ok") in events)
                assertEquals(ChatDelta.Done, events.last())
            }
        }
    }

    @Test fun earlyConnectionFailuresCreateFreshBudgetedAttempts() = runTest {
        val maxTokens = mutableListOf<Int>()
        var reservations = 0
        val budget = TaskModelRequestBudget { request, _ -> request.copy(maxTokens = ++reservations * 10) }
        val engine = MockEngine { sent ->
            val payload = json.parseToJsonElement((sent.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
            maxTokens += payload.getValue("max_tokens").jsonPrimitive.int
            when (maxTokens.size) {
                1 -> throw SocketException("Software caused connection abort")
                2 -> throw UnknownHostException("Network is changing")
                else -> respond("data: {\"choices\":[{\"delta\":{\"content\":\"recovered\"},\"finish_reason\":\"stop\"}]}\n\n", headers = sseHeaders)
            }
        }
        http(engine).use { client ->
            val deltas = withContext(budget) {
                KtorOpenAiCompatibleClient(client, json).budgetedStreamChat(request("test"), testProvider, null).toList()
            }
            assertEquals(listOf(ChatDelta.Content("recovered"), ChatDelta.Done), deltas)
        }
        assertEquals(listOf(10, 20, 30), maxTokens)
        assertEquals(3, reservations)
    }

    @Test fun repeatedConnectionFailuresStopAfterTwoRetriesAndTlsErrorsAreNotRetried() = runTest {
        val failures = listOf(EOFException("No response headers") to 3, SSLHandshakeException("Untrusted certificate") to 1)
        for ((failure, expectedCalls) in failures) {
            var calls = 0
            val engine = MockEngine { calls++; throw failure }
            http(engine).use { client ->
                val error = runCatching {
                    KtorOpenAiCompatibleClient(client, json).streamChat(request("test"), testProvider, null).toList()
                }.exceptionOrNull()
                assertEquals(failure.javaClass, error?.javaClass)
            }
            assertEquals(expectedCalls, calls)
        }
    }

    @Test fun cancellationAndBudgetRefusalDuringRetryPreventAnAdditionalDispatch() = runTest {
        var calls = 0
        val firstDispatch = CompletableDeferred<Unit>()
        val engine = MockEngine {
            calls++
            firstDispatch.complete(Unit)
            throw SocketException("Connection reset")
        }
        http(engine).use { client ->
            val chat = KtorOpenAiCompatibleClient(client, json)
            val cancelled = launch { chat.streamChat(request("test"), testProvider, null).toList() }
            firstDispatch.await()
            cancelled.cancelAndJoin()
            assertEquals(1, calls)

            var reservations = 0
            val budget = TaskModelRequestBudget { request, _ ->
                check(++reservations == 1) { "Model request budget exhausted" }
                request
            }
            val failure = runCatching {
                withContext(budget) { chat.budgetedStreamChat(request("test"), testProvider, null).toList() }
            }.exceptionOrNull()
            assertEquals("Model request budget exhausted", failure?.message)
            assertEquals(2, calls)
        }
    }

    @Test fun resetAfterHttpHeadersDoesNotRetryEvenWithNoContent() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls++
            val reset = io.ktor.utils.io.ByteChannel().apply { close(SocketException("Connection reset")) }
            respond(reset, headers = sseHeaders)
        }
        http(engine).use { client ->
            val failure = runCatching {
                KtorOpenAiCompatibleClient(client, json).streamChat(request("test"), testProvider, null).toList()
            }.exceptionOrNull()
            assertTrue(failure?.isModelConnectionFailure() == true)
        }
        assertEquals(1, calls)
    }

    @Test fun nativeStreamsRetryBeforeHeadersButNeverFallBackAfterPartialTools() = runTest {
        val fixtures = listOf(
            testProvider.copy(baseUrl = "https://api.openai.com/v1", defaultModel = "gpt-6-astra") to
                """{"type":"response.output_item.added","item":{"type":"function_call","name":"observe_screen"}}""",
            testProvider.copy(baseUrl = "https://api.anthropic.com/v1", defaultModel = "claude-sonnet-4-6") to
                """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","name":"observe_screen"}}"""
        )
        for ((provider, toolStart) in fixtures) {
            var calls = 0
            val engine = MockEngine {
                if (++calls == 1) throw SocketException("Software caused connection abort")
                respond("data: $toolStart\n\n", headers = sseHeaders)
            }
            http(engine).use { client ->
                val deltas = KtorOpenAiCompatibleClient(client, json).streamChat(request(provider.defaultModel), provider, null).toList()
                assertTrue(deltas.single() is ChatDelta.Error)
            }
            assertEquals(2, calls)
        }
    }

    @Test fun truncatedStreamsNeverCompleteRetryOrExecutePartialTools() = runTest {
        val partials = listOf(
            """{"choices":[{"delta":{"content":"partial"}}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call","function":{"name":"run_command","arguments":"{}"}}]}}]}""",
            """{"choices":[{"delta":{"content":"partial"},"finish_reason":"length"}]}""")
        for (partial in partials) {
            var calls = 0
            val engine = MockEngine { calls++; respond("data: $partial\n\n", headers = headersOf(HttpHeaders.ContentType, "text/event-stream")) }
            http(engine).use { client ->
                val provider = ProviderConfig(displayName = "Test", baseUrl = "https://example.test/v1", defaultModel = "test")
                val deltas = KtorOpenAiCompatibleClient(client, json).streamChat(request("test"), provider, null).toList()
                assertEquals(1, calls)
                assertTrue(deltas.last() is ChatDelta.Error)
                assertTrue(deltas.none { it is ChatDelta.ToolCalls || it is ChatDelta.Done })
            }
        }
    }

    @Test fun aRejectedParameterDoesNotTriggerAnotherPaidRequest() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls++
            respond("""{"error":{"message":"unsupported parameter"}}""", HttpStatusCode.BadRequest,
                headersOf(HttpHeaders.ContentType, "application/json"))
        }
        http(engine).use { client ->
            val p = ProviderConfig(displayName = "Test", baseUrl = "https://example.test/v1", defaultModel = "deepseek-v4-pro")
            val deltas = KtorOpenAiCompatibleClient(client, json).streamChat(request(p.defaultModel), p, "test-only-key").toList()
            assertEquals(1, deltas.filterIsInstance<ChatDelta.Error>().size)
            assertEquals(1, calls)
        }
    }

    @Test fun chatFallbackKeepsTheSameThinkingSettings() = runTest {
        val sent = mutableListOf<JsonObject>()
        val engine = MockEngine { request ->
            assertEquals("/chat/completions", request.url.encodedPath)
            sent += json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
            if (sent.size == 1) respond("data: [DONE]\n\n", headers = headersOf(HttpHeaders.ContentType, "text/event-stream"))
            else respond("""{"choices":[{"message":{"content":"hello"}}]}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        http(engine).use { client ->
            val provider = ProviderConfig(displayName = "DeepSeek", baseUrl = "https://api.deepseek.com", defaultModel = "deepseek-v4-pro")
            val deltas = KtorOpenAiCompatibleClient(client, json).streamChat(request(provider.defaultModel).copy(enableThinking = false), provider, "test-only-key").toList()
            assertTrue(deltas.contains(ChatDelta.Content("hello")))
        }
        assertEquals(listOf(true, false), sent.map { it["stream"]!!.jsonPrimitive.boolean })
        assertTrue(sent.all { it["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content == "disabled" })
        assertTrue(sent.none { it.containsKey("reasoning_effort") })
    }

    @Test fun claudeUsesNativeAuthAndParsesThinkingAndText() = runTest {
        val engine = MockEngine { request ->
            assertEquals("/v1/messages", request.url.encodedPath)
            assertEquals("test-only-key", request.headers["x-api-key"])
            assertEquals("2023-06-01", request.headers["anthropic-version"])
            assertNull(request.headers[HttpHeaders.Authorization])
            val payload = json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
            assertEquals("adaptive", payload["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            assertEquals("high", payload["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
            respond(listOf(
                """{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":"","signature":""}}""",
                """{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"summary"}}""",
                """{"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"opaque"}}""",
                """{"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}""",
                """{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"answer"}}""",
                """{"type":"message_stop"}"""
            ).joinToString("\n\n") { "data: $it" } + "\n\n", headers = headersOf(HttpHeaders.ContentType, "text/event-stream"))
        }
        http(engine).use { client ->
            val provider = ProviderConfig(displayName = "Claude", baseUrl = "https://api.anthropic.com/v1", defaultModel = "claude-sonnet-4-6")
            val deltas = KtorOpenAiCompatibleClient(client, json).streamChat(request(provider.defaultModel), provider, "test-only-key").toList()
            assertEquals(listOf(ChatDelta.Reasoning("summary")), deltas.filterIsInstance<ChatDelta.Reasoning>())
            assertEquals(listOf(ChatDelta.Content("answer")), deltas.filterIsInstance<ChatDelta.Content>())
            assertEquals("opaque", deltas.filterIsInstance<ChatDelta.ProviderData>().single().blocks[0].jsonObject["signature"]!!.jsonPrimitive.content)
        }
    }

    @Test fun gpt6UsesResponsesAndEmitsToolCallsOnlyAfterCompletedReasoning() = runTest {
        val engine = MockEngine { request ->
            assertEquals("/v1/responses", request.url.encodedPath)
            val payload = json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
            assertEquals("high", payload["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
            assertEquals(false, payload["store"]!!.jsonPrimitive.boolean)
            respond("""data: {"type":"response.completed","response":{"output":[{"type":"reasoning","id":"rs_1","encrypted_content":"opaque"},{"type":"function_call","call_id":"call_1","name":"observe_screen","arguments":"{}"}]}}

""", headers = headersOf(HttpHeaders.ContentType, "text/event-stream"))
        }
        http(engine).use { client ->
            val provider = ProviderConfig(displayName = "GPT", baseUrl = "https://api.openai.com/v1", defaultModel = "gpt-6-astra")
            val deltas = KtorOpenAiCompatibleClient(client, json).streamChat(request(provider.defaultModel), provider, "test-only-key").toList()
            assertTrue(deltas.first() is ChatDelta.ProviderData)
            assertEquals(ChatDelta.ToolCalls(listOf(ChatToolCall("call_1", "observe_screen", "{}"))), deltas.last())
        }
    }
}
