package com.flowchat.app.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class ToolStepStatus {
    Running,
    Success,
    Failed,
    Cancelled
}

@Serializable
sealed interface MessageBlock {
    val id: String

    @Serializable
    @SerialName("thinking")
    data class Thinking(
        override val id: String,
        val text: String,
        val durationMillis: Long = 0L,
        val isClosed: Boolean = false
    ) : MessageBlock

    @Serializable
    @SerialName("tool_step")
    data class ToolStep(
        override val id: String,
        val callId: String,
        val toolName: String,
        val summary: String,
        val detail: String? = null,
        val status: ToolStepStatus = ToolStepStatus.Running,
        val startedAt: Long = 0L,
        val finishedAt: Long? = null
    ) : MessageBlock

    @Serializable
    @SerialName("text")
    data class Text(
        override val id: String,
        val text: String,
        val phase: ReplyPhase = ReplyPhase.Answer
    ) : MessageBlock
}

object MessageBlocksCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(blocks: List<MessageBlock>): String? =
        blocks.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }

    fun decode(raw: String?): List<MessageBlock> =
        raw?.takeIf { it.isNotBlank() }?.let {
            runCatching { json.decodeFromString<List<MessageBlock>>(it) }.getOrNull()
        }.orEmpty()
}

fun MessageStatus.toToolStepStatus(): ToolStepStatus = when (this) {
    MessageStatus.Streaming, MessageStatus.Pending -> ToolStepStatus.Running
    MessageStatus.Complete, MessageStatus.Sent -> ToolStepStatus.Success
    MessageStatus.Failed -> ToolStepStatus.Failed
    MessageStatus.Cancelled, MessageStatus.Stopped -> ToolStepStatus.Cancelled
}

fun ToolStepStatus.toMessageStatus(): MessageStatus = when (this) {
    ToolStepStatus.Running -> MessageStatus.Streaming
    ToolStepStatus.Success -> MessageStatus.Complete
    ToolStepStatus.Failed -> MessageStatus.Failed
    ToolStepStatus.Cancelled -> MessageStatus.Cancelled
}
