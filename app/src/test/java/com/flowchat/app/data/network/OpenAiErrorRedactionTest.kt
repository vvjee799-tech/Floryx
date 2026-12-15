package com.flowchat.app.data.network

import com.flowchat.app.domain.model.ChatDelta
import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ChatRequestMessage
import com.flowchat.app.domain.model.ProviderConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpenAiErrorRedactionTest {
    private val key = "fixture.[opaque]+"
    private val providers = listOf(
        ProviderConfig(displayName = "Mock", baseUrl = "https://example.test/v1", defaultModel = "test"),
        ProviderConfig(displayName = "Mock", baseUrl = "https://api.openai.com/v1", defaultModel = "gpt-6-astra"),
        ProviderConfig(displayName = "Mock", baseUrl = "https://api.anthropic.com/v1", defaultModel = "claude-sonnet-4-6")
    )

    private suspend fun events(provider: ProviderConfig, apiKey: String?, engine: MockEngine): List<ChatDelta> {
        val format = Json { explicitNulls = false }
        val request = ChatRequest(provider.defaultModel, listOf(ChatRequestMessage("user", "hello")), 0.7, 1.0, null)
        return HttpClient(engine) {
            install(ContentNegotiation) { json(format) }
            install(HttpTimeout)
        }.use { client -> KtorOpenAiCompatibleClient(client, format).streamChat(request, provider, apiKey).toList() }
    }

    @Test fun redactsOnlyTheExactConfiguredValueInHttpStreamAndFallbackErrors() = runTest {
        val error = """{"error":{"message":"invalid $key / $key"}}"""
        val masked = ChatDelta.Error("invalid [REDACTED] / [REDACTED]")
        for (provider in providers) {
            val http = events(provider, key, MockEngine { respond("invalid $key", HttpStatusCode.Unauthorized) })
            assertEquals(ChatDelta.Error("HTTP 401: invalid [REDACTED]"), http.single())
            val stream = events(provider, key, MockEngine {
                respond("data: $error\n\n", headers = headersOf(HttpHeaders.ContentType, "text/event-stream"))
            })
            assertEquals(masked, stream.single())
            var calls = 0
            val fallback = events(provider, key, MockEngine {
                respond(if (++calls == 1) "" else error)
            })
            assertEquals(2, calls)
            assertEquals(masked, fallback.single())
        }
    }

    @Test fun httpStatusIsPreservedButProviderTextThatLooksLikeAStatusIsRedacted() = runTest {
        val numericPlaceholder = "401"
        val detail = "HTTP 401: denied"
        val error = """{"error":{"message":"$detail"}}"""
        for (provider in providers) {
            val http = events(provider, numericPlaceholder, MockEngine {
                respond(detail, HttpStatusCode.Unauthorized)
            })
            val transportError = ChatDelta.Error("HTTP 401: HTTP [REDACTED]: denied")
            assertEquals(transportError, http.single())
            var calls = 0
            val fallbackHttp = events(provider, numericPlaceholder, MockEngine {
                if (++calls == 1) respond("") else respond(detail, HttpStatusCode.Unauthorized)
            })
            assertEquals(2, calls)
            assertEquals(transportError, fallbackHttp.single())
            val stream = events(provider, numericPlaceholder, MockEngine { respond("data: $error\n\n") })
            assertEquals(ChatDelta.Error("HTTP [REDACTED]: denied"), stream.single())
        }
    }

    @Test fun geminiRetainsItsOwnSingleRedactionPass() = runTest {
        val gemini = ProviderConfig(
            displayName = "Mock", baseUrl = "https://generativelanguage.googleapis.com/v1beta", defaultModel = "gemini-test"
        )
        val result = events(gemini, "REDACTED", MockEngine {
            respond("""{"error":{"message":"invalid REDACTED"}}""", HttpStatusCode.BadRequest)
        })
        assertTrue((result.single() as ChatDelta.Error).message.endsWith("invalid [REDACTED]"))
    }

    @Test fun successfulContentAndErrorsWithoutAConfiguredKeyPassThrough() = runTest {
        val content = events(providers.first(), key, MockEngine {
            respond("""data: {"choices":[{"delta":{"content":"$key"},"finish_reason":"stop"}]}""" + "\n\n")
        })
        assertEquals(listOf(ChatDelta.Content(key), ChatDelta.Done), content)
        for (missing in listOf(null, "", " ")) {
            val error = events(providers.first(), missing, MockEngine { respond("not found", HttpStatusCode.NotFound) })
            assertEquals(ChatDelta.Error("HTTP 404: not found"), error.single())
        }
    }

    @Test fun cancellationDoesNotBecomeAModeledError() = runTest {
        val started = CompletableDeferred<Unit>()
        val job = launch {
            events(providers.first(), key, MockEngine {
                started.complete(Unit)
                awaitCancellation()
            })
            error("Stream should have been cancelled")
        }
        started.await()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }
}
