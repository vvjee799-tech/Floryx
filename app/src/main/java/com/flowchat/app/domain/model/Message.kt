package com.flowchat.app.domain.model

import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
data class MessageAttachment(
    val name: String,
    val text: String? = null,
    val imagePath: String? = null,
    val mimeType: String? = null
) {
    val readable get() = imagePath == null && !text.isNullOrBlank()
}

enum class MessageRole(val apiRole: String) {
    System("system"),
    User("user"),
    Assistant("assistant"),
    Tool("tool"),
    Error("error")
}

enum class MessageStatus {
    Pending,
    Sent,
    Streaming,
    Stopped,
    Cancelled,
    Complete,
    Failed
}

enum class ReplyPhase { Answer, Commentary }

data class Message(
    val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val attachmentName: String? = null,
    val attachmentText: String? = null,
    val reasoningContent: String = "",
    val reasoningDurationMillis: Long = 0L,
    val status: MessageStatus = MessageStatus.Complete,
    val modelName: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val attachmentImagePath: String? = null,
    val attachmentMimeType: String? = null,
    val replyPhase: ReplyPhase = ReplyPhase.Answer,
    val executionContext: String? = null,
    val blocks: List<MessageBlock> = emptyList(),
    val additionalAttachments: List<MessageAttachment> = emptyList()
) {
    val attachments: List<MessageAttachment> = if (attachmentName == null && attachmentText == null && attachmentImagePath == null)
        additionalAttachments
    else listOf(MessageAttachment(attachmentName.orEmpty(), attachmentText, attachmentImagePath, attachmentMimeType)) + additionalAttachments

    fun resolvedBlocks(): List<MessageBlock> {
        if (blocks.isNotEmpty()) return blocks
        return when (role) {
            MessageRole.Assistant -> buildList {
                if (reasoningContent.isNotBlank()) {
                    add(
                        MessageBlock.Thinking(
                            id = "$id:thinking",
                            text = reasoningContent,
                            durationMillis = reasoningDurationMillis,
                            isClosed = status != MessageStatus.Streaming || content.isNotBlank()
                        )
                    )
                }
                if (content.isNotBlank()) {
                    add(
                        MessageBlock.Text(
                            id = "$id:text",
                            text = content,
                            phase = replyPhase
                        )
                    )
                }
            }
            MessageRole.Tool -> {
                val lines = content.lines()
                val toolName = lines.firstOrNull().orEmpty()
                val detail = lines.drop(1).joinToString("\n").takeIf { it.isNotBlank() }
                listOf(
                    MessageBlock.ToolStep(
                        id = "$id:tool",
                        callId = id,
                        toolName = toolName,
                        summary = "",
                        detail = detail,
                        status = status.toToolStepStatus(),
                        startedAt = createdAt
                    )
                )
            }
            else -> emptyList()
        }
    }
}
