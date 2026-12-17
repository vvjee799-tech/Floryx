@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.flowchat.app.data.chat

import com.flowchat.app.data.network.toWireBody
import com.flowchat.app.data.network.ModelProtocol
import com.flowchat.app.data.network.protocolFor
import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ContextBreakdown
import com.flowchat.app.domain.model.ProviderConfig
import com.flowchat.app.domain.model.ChatRequestMessage
import com.flowchat.app.domain.provider.DeepSeekContextProfile
import java.util.IdentityHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Conservative estimates, not a provider tokenizer or a claim about a model's exact context window. */
object ContextBudget {
    private const val BaseTokens = 1_024
    private const val ImageTokens = 1_024
    private val wireJson = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun text(text: String): Int = (text.toByteArray(Charsets.UTF_8).size + 2) / 3

    fun request(request: ChatRequest, provider: ProviderConfig? = null): Int {
        if (provider == null) return legacyRequest(request)
        val imageCount = request.messages.sumOf { it.images.size }
        val withoutImageBytes = request.copy(messages = request.messages.map { message ->
            if (message.images.isEmpty()) message else message.copy(
                images = message.images.map { image -> image.copy(base64 = "") }
            )
        })
        // The same serializer chooses what is actually replayed for each protocol. An invalid
        // configuration is still reported by the real send path, not by budget estimation.
        return try {
            BaseTokens + wireContent(withoutImageBytes.toWireBody(provider, stream = true, json = wireJson)) +
                imageCount * ImageTokens
        } catch (_: Exception) {
            legacyRequest(request)
        }
    }

    /** Count decoded string values once; JSON transport escaping is not part of model text. */
    private fun wireContent(element: JsonElement): Int = when (element) {
        is JsonObject -> 2 + element.entries.sumOf { (key, value) -> text(key) + 1 + wireContent(value) }
        is JsonArray -> 2 + element.sumOf { wireContent(it) }
        is JsonPrimitive -> text(element.content) + 1
    }

    private fun legacyMessage(message: ChatRequestMessage): Int =
        text(message.content.orEmpty() + message.reasoningContent.orEmpty() +
            message.toolCalls.joinToString { it.name + it.arguments } +
            message.providerData.orEmpty().toString()) + message.images.size * ImageTokens

    private fun legacyRequest(request: ChatRequest): Int = BaseTokens +
        request.tools.sumOf { text(it.name + it.description + it.parameters) } +
        request.messages.sumOf(::legacyMessage)

    private fun legacyBreakdown(request: ChatRequest): ContextBreakdown {
        val tools = request.tools.sumOf { text(it.name + it.description + it.parameters) }
        val system = BaseTokens + request.messages.filter { it.role == "system" }.sumOf(::legacyMessage)
        val messages = request.messages.filter { it.role != "system" }.sumOf(::legacyMessage)
        return ContextBreakdown(system, tools, messages)
    }

    /** Bounded identity caches retain only each window's latest immutable message objects.
     * Both DeepSeek wire formats are additive, including tool-generated images.
     * Reuse unchanged history across stream fragments without serializing that history again.
     */
    class Estimator {
        private data class Key(val owner: String?, val provider: String, val model: String,
            val thinking: Boolean, val effort: com.flowchat.app.domain.model.ThinkingEffort, val hasTools: Boolean,
            val protocol: ModelProtocol)
        private class Window {
            var request: java.lang.ref.WeakReference<ChatRequest>? = null
            var breakdown = ContextBreakdown(0, 0, 0)
            var messages = IdentityHashMap<ChatRequestMessage, Int>()
        }
        private val windows = LinkedHashMap<Key, Window>(8, 0.75f, true)

        fun request(request: ChatRequest, provider: ProviderConfig?): Int =
            if (DeepSeekContextProfile.resolve(provider, request) == null) ContextBudget.request(request, provider)
            else breakdown(request, requireNotNull(provider)).total

        @Synchronized
        fun breakdown(request: ChatRequest, provider: ProviderConfig): ContextBreakdown {
            return try {
                val key = Key(request.usageConversationId, provider.baseUrl, request.model,
                    request.enableThinking, request.thinkingEffort, request.tools.isNotEmpty(), request.protocolFor(provider))
                val window = windows.getOrPut(key) { Window() }
                if (window.request?.get() === request) return window.breakdown
                // The empty messages array's own cost is already in the envelope.
                val envelope = request.copy(messages = emptyList()).toWireBody(provider, true, wireJson, key.protocol)
                val tools = envelope["tools"]?.let { text("tools") + 1 + wireContent(it) } ?: 0
                // Include request framing and the fixed estimator allowance with the system prompt.
                var system = BaseTokens + wireContent(envelope) - tools
                var conversation = 0
                val input = if (key.protocol == ModelProtocol.Responses) "input" else "messages"
                val next = IdentityHashMap<ChatRequestMessage, Int>()
                request.messages.forEach { message ->
                    val cost = window.messages[message] ?: run {
                        val withoutPixels = if (message.images.isEmpty()) message else message.copy(
                            images = message.images.map { it.copy(base64 = "") })
                        val wire = request.copy(messages = listOf(withoutPixels)).toWireBody(provider, true, wireJson, key.protocol)
                        wireContent(wire.getValue(input)) - 2 + message.images.size * ImageTokens
                    }
                    // Never retain encoded image data just to reuse a small token estimate.
                    if (message.images.isEmpty()) next[message] = cost
                    if (message.role == "system") system += cost else conversation += cost
                }
                window.messages = next
                window.request = java.lang.ref.WeakReference(request)
                window.breakdown = ContextBreakdown(system, tools, conversation)
                while (windows.size > 4) windows.remove(windows.keys.first())
                window.breakdown
            } catch (_: Exception) {
                legacyBreakdown(request)
            }
        }
    }
}
