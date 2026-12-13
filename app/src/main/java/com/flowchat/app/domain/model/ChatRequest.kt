package com.flowchat.app.domain.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray

data class ChatRequest(
    val model: String,
    val messages: List<ChatRequestMessage>,
    val temperature: Double,
    val topP: Double,
    val maxTokens: Int?,
    val enableThinking: Boolean = true,
    val tools: List<ChatToolDefinition> = emptyList(),
    val toolChoice: String? = null,
    val parallelToolCalls: Boolean? = null,
    val thinkingEffort: ThinkingEffort = ThinkingEffort.Auto,
    /** Local accounting attribution; never included in the provider payload. */
    val usageConversationId: String? = null,
    /** Enabled by the task runtime. Background summaries and other internal requests stay tool-free. */
    val allowNativeSearch: Boolean = false
)

/** Insert stable runtime instructions before history, leaving turn-specific evidence in place. */
internal fun List<ChatRequestMessage>.withSystemGuidance(content: String): List<ChatRequestMessage> {
    val index = indexOfFirst { it.role != "system" }.takeIf { it >= 0 } ?: size
    return toMutableList().apply { add(index, ChatRequestMessage("system", content)) }
}

data class ChatRequestMessage(
    val role: String,
    val content: String? = null,
    val reasoningContent: String? = null,
    val toolCallId: String? = null,
    val toolCalls: List<ChatToolCall> = emptyList(),
    val providerData: JsonArray? = null,
    val images: List<ChatImage> = emptyList(),
    /** Local linking metadata only; never serialized to a provider. */
    val localMessageId: String? = null,
    /** Stored text/checkpoint projection, not a native model message from the active tool chain. */
    val historical: Boolean = false,
    /** Ephemeral screen frame attribution; never persisted as a chat attachment. */
    val screenImageId: String? = null,
    /** Local, lossless source for repeated passive-control projection; never sent to a provider. */
    val screenControls: ScreenControlContext? = null
)

data class ScreenControlContext(
    val sourceMessageId: String,
    val screenId: String,
    val scopeKey: String,
    val prefix: String,
    val rows: List<String>,
    val controlIndices: List<Int>,
    val passiveRows: Set<Int>,
    val suffix: String,
    val hasScreenImage: Boolean = false
) {
    val originalContent: String get() = prefix + rows.joinToString("\n") + suffix
}

data class ChatImage(val mimeType: String, val base64: String) {
    val dataUrl: String get() = "data:$mimeType;base64,$base64"
}

data class ChatToolDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject
)

data class ChatToolCall(
    val id: String,
    val name: String,
    val arguments: String
)

data class ChatToolCallDelta(
    val index: Int,
    val id: String?,
    val name: String?,
    val argumentsDelta: String?
)

sealed interface ChatDelta {
    /** Some providers attach citation positions only to the completed response. */
    data class Content(val text: String, val replacesStreamedText: Boolean = false) : ChatDelta
    data class Reasoning(val text: String) : ChatDelta
    data class FullResponse(val reasoningText: String, val contentText: String) : ChatDelta
    data class ToolCallDelta(val calls: List<ChatToolCallDelta>) : ChatDelta
    data class ToolCalls(val calls: List<ChatToolCall>) : ChatDelta
    /** Opaque provider blocks needed to continue thinking across tool calls. Never display or log. */
    data class ProviderData(val blocks: JsonArray) : ChatDelta
    data object Done : ChatDelta
    data class Error(val message: String) : ChatDelta
}
