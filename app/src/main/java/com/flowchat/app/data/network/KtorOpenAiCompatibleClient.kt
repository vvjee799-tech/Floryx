package com.flowchat.app.data.network

import android.util.Log
import com.flowchat.app.BuildConfig
import com.flowchat.app.data.db.UsageRecord
import com.flowchat.app.domain.model.ChatDelta
import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ChatToolCall
import com.flowchat.app.domain.model.ChatToolCallDelta
import com.flowchat.app.domain.model.ProviderConfig
import com.flowchat.app.domain.provider.apiHost
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.http.contentType
import io.ktor.utils.io.readUTF8Line
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.contentOrNull

@Singleton
class KtorOpenAiCompatibleClient @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
    @com.flowchat.app.di.GeminiHttp private val geminiHttpClient: HttpClient? = null
) : ChatCompletionClient {
    @Inject lateinit var usageTracker: com.flowchat.app.data.usage.UsageTracker
    private val meter get() = if (::usageTracker.isInitialized) usageTracker else null

    override fun streamChat(request: ChatRequest, provider: ProviderConfig, apiKey: String?): Flow<ChatDelta> = flow {
        val protocol = request.protocolFor(provider)
        if (protocol == ModelProtocol.Gemini) {
            emitAll(KtorGeminiClient(geminiHttpClient ?: httpClient, json).streamChat(request, provider, apiKey))
            return@flow
        }
        if (protocol != ModelProtocol.ChatCompletions) {
            emitAll(streamNative(request, provider, apiKey, protocol))
            return@flow
        }
        var ticket: UsageRecord? = null
        var usageReported = false
        var completed = false
        var usageDeadline = 0L
        var sawOutput = false
        var sawError = false
        val toolCallAccumulator = OpenAiToolCallAccumulator()
        val reasoningMetadata = ChatReasoningMetadata(json)
        executeModelRequest(request, provider, prepare = { attempt ->
            ticket = meter?.begin(attempt, provider)
            prepareChatCompletions(attempt, provider, apiKey, stream = true, includeUsage = ticket != null)
        }) { response ->
            if (BuildConfig.DEBUG) {
                Log.i(TAG, "response status=${response.status.value}")
            }
            if (!response.status.isSuccess()) {
                sawError = true
                emit(response.modelError(apiKey))
                return@executeModelRequest
            }
            val channel = response.bodyAsChannel()
            while (!channel.isClosedForRead) {
                val line = if (completed) {
                    val remaining = (usageDeadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                    kotlinx.coroutines.withTimeoutOrNull(remaining) { channel.readUTF8Line() }
                } else channel.readUTF8Line()
                if (line == null) break
                usageReported = (meter?.report(ticket, line) == true) || usageReported
                if (BuildConfig.DEBUG) {
                    OpenAiStreamParser.summarizeLine(line)?.let { Log.i(TAG, "stream $it") }
                }
                reasoningMetadata.readLine(line)
                for (delta in OpenAiStreamParser.parseDeltas(line)) when (delta) {
                    ChatDelta.Done -> {
                        if (ticket != null && !usageReported && line.trim() != "data: [DONE]") {
                            if (!completed) usageDeadline = android.os.SystemClock.elapsedRealtime() + 1500L
                            completed = true
                            continue
                        }
                        reasoningMetadata.event()?.let { emit(it) }
                        val toolCalls = toolCallAccumulator.build()
                        if (toolCalls.isNotEmpty()) {
                            emit(ChatDelta.ToolCalls(toolCalls))
                        } else if (sawOutput) {
                            emit(delta)
                        }
                        return@executeModelRequest
                    }
                    is ChatDelta.Content -> {
                        sawOutput = true
                        emit(delta)
                    }
                    is ChatDelta.Reasoning -> {
                        sawOutput = true
                        emit(delta)
                    }
                    is ChatDelta.FullResponse -> {
                        sawOutput = true
                        emit(delta)
                    }
                    is ChatDelta.ToolCallDelta -> {
                        sawOutput = true
                        toolCallAccumulator.append(delta.calls)
                    }
                    is ChatDelta.ToolCalls -> {
                        emit(delta)
                        return@executeModelRequest
                    }
                    is ChatDelta.ProviderData -> emit(delta)
                    is ChatDelta.Error -> {
                        sawError = true
                        emit(delta.redactedProviderError(apiKey))
                        return@executeModelRequest
                    }
                }
            }
            if (completed) {
                reasoningMetadata.event()?.let { emit(it) }
                val calls = toolCallAccumulator.build()
                if (calls.isNotEmpty()) emit(ChatDelta.ToolCalls(calls)) else if (sawOutput) emit(ChatDelta.Done)
                return@executeModelRequest
            }
            channel.closedCause?.let { throw it }
            // EOF is not a successful finish: never execute a possibly truncated tool call.
            if (sawOutput || toolCallAccumulator.build().isNotEmpty()) {
                sawError = true
                emit(ChatDelta.Error("The model stream ended before the response completed. Please retry."))
            }
        }
        if (!sawOutput && !sawError && toolCallAccumulator.build().isEmpty()) {
            if (BuildConfig.DEBUG) {
                Log.i(TAG, "stream produced no content; retrying with non-streaming request")
            }
            val fallback = completeChat(request, provider, apiKey)
            fallback.forEach { delta ->
                if (delta is ChatDelta.FullResponse) {
                    emit(ChatDelta.Reasoning(delta.reasoningText))
                    emit(ChatDelta.Content(delta.contentText))
                } else emit(delta)
            }
            if (fallback.none { it is ChatDelta.ToolCalls || it is ChatDelta.Error }) emit(ChatDelta.Done)
        }
    }

    private fun streamNative(
        request: ChatRequest,
        provider: ProviderConfig,
        apiKey: String?,
        protocol: ModelProtocol
    ): Flow<ChatDelta> = flow {
        var ticket: UsageRecord? = null
        suspend fun statement(stream: Boolean, dispatchedRequest: ChatRequest) = httpClient.preparePost {
            url(provider.baseUrl.trimEnd('/') + protocol.path())
            timeout {
                requestTimeoutMillis = ChatRequestTimeoutMillis
                socketTimeoutMillis = ChatSocketTimeoutMillis
                connectTimeoutMillis = ChatConnectTimeoutMillis
            }
            contentType(ContentType.Application.Json)
            if (stream) header(HttpHeaders.Accept, "text/event-stream")
            if (protocol == ModelProtocol.Anthropic) {
                header("anthropic-version", "2023-06-01")
                if (!apiKey.isNullOrBlank()) header("x-api-key", apiKey)
            } else if (!apiKey.isNullOrBlank()) header(HttpHeaders.Authorization, "Bearer $apiKey")
            provider.parseCustomHeaders().forEach { (key, value) -> header(key, value) }
            setBody(dispatchedRequest.toWireBody(provider, stream, json, protocol))
        }
        if (BuildConfig.DEBUG) Log.i(TAG, "request host=${provider.apiHost()} model=${request.model} protocol=$protocol")
        var sawOutput = false
        var sawError = false
        var completed = false
        val parser = NativeModelStreamParser(protocol, json)
        executeModelRequest(request, provider, prepare = {
            ticket = meter?.begin(it, provider)
            statement(true, it)
        }) { response ->
            if (!response.status.isSuccess()) {
                sawError = true
                emit(response.modelError(apiKey))
                return@executeModelRequest
            }
            val channel = response.bodyAsChannel()
            while (!channel.isClosedForRead) {
                val line = channel.readUTF8Line() ?: break
                if (ticket != null && line.contains("\"usage\"")) meter?.report(ticket, line)
                val deltas = parser.parseLine(line)
                deltas.forEach { delta ->
                    if (delta is ChatDelta.Content || delta is ChatDelta.Reasoning || delta is ChatDelta.ToolCalls) sawOutput = true
                    if (delta is ChatDelta.Error) sawError = true
                    if (delta is ChatDelta.Done || delta is ChatDelta.ToolCalls) completed = true
                    emit(delta.redactedProviderError(apiKey))
                }
                if (completed || sawError) return@executeModelRequest
            }
            channel.closedCause?.let { throw it }
        }
        val hadOutput = sawOutput || parser.hasPartialOutput
        if (hadOutput && !completed && !sawError) {
            emit(ChatDelta.Error("The model stream ended before the response completed. Please retry."))
        } else if (!hadOutput && !sawError) {
            val prepared = prepareTaskModelRequest(request, provider)
            executeModelRequest(prepared, provider, prepare = {
                ticket = meter?.begin(it, provider)
                statement(false, it)
            }) { response ->
                if (!response.status.isSuccess()) emit(response.modelError(apiKey))
                else {
                    val body = response.bodyAsText()
                    meter?.report(ticket, body)
                    NativeModelStreamParser(protocol, json).parseCompletion(body).forEach {
                        emit(it.redactedProviderError(apiKey))
                    }
                }
            }
        }
    }

    private suspend fun completeChat(request: ChatRequest, provider: ProviderConfig, apiKey: String?): List<ChatDelta> {
        // An empty stream may already have consumed input/output allowance. Its fallback
        // is another model dispatch and needs its own durable reservation before I/O.
        val prepared = prepareTaskModelRequest(request, provider)
        var ticket: UsageRecord? = null
        return executeModelRequest(prepared, provider, prepare = { attempt ->
            ticket = meter?.begin(attempt, provider)
            prepareChatCompletions(attempt, provider, apiKey, stream = false)
        }) { response ->
            if (BuildConfig.DEBUG) Log.i(TAG, "fallback response status=${response.status.value}")
            if (!response.status.isSuccess()) return@executeModelRequest listOf(response.modelError(apiKey))

            val body = response.bodyAsText()
            meter?.report(ticket, body)
            val parsed = OpenAiStreamParser.parseCompletionBody(body)
            buildList {
                ChatReasoningMetadata.fromCompletion(body, json)?.let { add(it) }
                if (parsed is ChatDelta.ToolCalls) {
                    val message = json.parseToJsonElement(body).jsonObject["choices"]!!.jsonArray.first().jsonObject["message"]!!.jsonObject
                    (message["reasoning_content"] ?: message["reasoning"])?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { add(ChatDelta.Reasoning(it)) }
                    message["content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { add(ChatDelta.Content(it)) }
                }
                add(parsed.redactedProviderError(apiKey))
            }
        }
    }

    private suspend fun prepareChatCompletions(
        request: ChatRequest,
        provider: ProviderConfig,
        apiKey: String?,
        stream: Boolean,
        includeUsage: Boolean = false
    ) = httpClient.preparePost {
        val payload = request.toOpenAiRequest(provider, stream).let {
            if (!includeUsage) it else it.copy(streamOptions = kotlinx.serialization.json.buildJsonObject {
                put("include_usage", kotlinx.serialization.json.JsonPrimitive(true))
            })
        }
        if (stream && BuildConfig.DEBUG) {
            Log.i(
                TAG,
                "request host=${provider.apiHost()} model=${request.model} messages=${request.messages.size} " +
                    "hasApiKey=${!apiKey.isNullOrBlank()} stream=${payload.stream} thinking=${payload.thinking?.type}"
            )
        }
        url(provider.baseUrl.trimEnd('/') + "/chat/completions")
        timeout {
            requestTimeoutMillis = ChatRequestTimeoutMillis
            socketTimeoutMillis = ChatSocketTimeoutMillis
            connectTimeoutMillis = ChatConnectTimeoutMillis
        }
        contentType(ContentType.Application.Json)
        if (stream) header(HttpHeaders.Accept, "text/event-stream")
        if (!apiKey.isNullOrBlank()) {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
        }
        provider.parseCustomHeaders().forEach { (key, value) ->
            header(key, value)
        }
        setBody(payload)
    }

    private fun ProviderConfig.parseCustomHeaders(): Map<String, String> {
        if (customHeadersJson.isBlank() || customHeadersJson.trim() == "{}") return emptyMap()
        return runCatching {
            json.parseToJsonElement(customHeadersJson).jsonObject.mapValues { it.value.jsonPrimitive.content }
        }.getOrDefault(emptyMap())
    }

    private suspend fun HttpResponse.modelError(apiKey: String?): ChatDelta.Error {
        val text = try {
            body<String>()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ""
        }
        // The status comes from the transport; only scrub the accompanying detail.
        val detail = text.ifBlank { status.description }.redactConfiguredValue(apiKey)
        return ChatDelta.Error("HTTP ${status.value}: $detail")
    }

    private fun ChatDelta.redactedProviderError(apiKey: String?): ChatDelta =
        if (this is ChatDelta.Error) copy(message = message.redactConfiguredValue(apiKey)) else this

    private fun String.redactConfiguredValue(apiKey: String?): String =
        if (apiKey.isNullOrBlank()) this else replace(apiKey, "[REDACTED]")

    private companion object {
        const val TAG = "FlowChatNetwork"
        const val ChatConnectTimeoutMillis = 30_000L
        const val ChatSocketTimeoutMillis = 5 * 60 * 1000L
        const val ChatRequestTimeoutMillis = 10 * 60 * 1000L
    }
}

private class OpenAiToolCallAccumulator {
    private val calls = linkedMapOf<Int, MutableToolCall>()

    fun append(deltas: List<ChatToolCallDelta>) {
        deltas.forEach { delta ->
            val call = calls.getOrPut(delta.index) { MutableToolCall() }
            delta.id?.let { call.id = it }
            delta.name?.let { call.name = it }
            delta.argumentsDelta?.let { call.arguments.append(it) }
        }
    }

    fun build(): List<ChatToolCall> =
        calls.values.mapNotNull { call ->
            val id = call.id ?: return@mapNotNull null
            val name = call.name ?: return@mapNotNull null
            ChatToolCall(id = id, name = name, arguments = call.arguments.toString())
        }

    private class MutableToolCall {
        var id: String? = null
        var name: String? = null
        val arguments = StringBuilder()
    }
}
