package com.flowchat.app.presentation.chat

import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.domain.model.ReplyPhase
import com.flowchat.app.domain.model.ToolStepStatus

/** Old messages can lack a finish time or contain timestamps from different clocks. */
internal fun MessageBlock.ToolStep.elapsedLabel(): String? {
    val end = finishedAt ?: return null
    if (status == ToolStepStatus.Running || startedAt <= 0L || end <= startedAt) return null
    val elapsed = end - startedAt
    return if (elapsed < 100L) "<0.1s" else formatThinkingDuration(elapsed)
}

internal sealed interface TimelineSegment {
    val stableId: String

    data class TextBlock(val block: MessageBlock.Text) : TimelineSegment {
        override val stableId: String get() = block.id
    }

    data class ActivityGroup(
        override val stableId: String,
        val blocks: List<MessageBlock>
    ) : TimelineSegment {
        val toolSteps: List<MessageBlock.ToolStep>
            get() = blocks.filterIsInstance<MessageBlock.ToolStep>()

        val thinkingBlocks: List<MessageBlock.Thinking>
            get() = blocks.filterIsInstance<MessageBlock.Thinking>()

        val lastToolStep: MessageBlock.ToolStep?
            get() = toolSteps.lastOrNull()

        val activeToolStep: MessageBlock.ToolStep?
            get() = toolSteps.lastOrNull { it.status == ToolStepStatus.Running }

        val activeThinking: MessageBlock.Thinking?
            get() = thinkingBlocks.lastOrNull { !it.isClosed }

        val isActive: Boolean
            get() = activeToolStep != null || activeThinking != null
    }
}

internal data class DisplayChatMessage(
    val message: Message,
    val reasoning: Message? = null,
    val activity: List<Message> = emptyList(),
    val timelineBlocks: List<MessageBlock> = emptyList(),
    val timelineSegments: List<TimelineSegment> = emptyList(),
    val isTurnStreaming: Boolean = false,
    val stableKey: String = message.id
)

internal fun buildTimelineSegments(blocks: List<MessageBlock>): List<TimelineSegment> {
    if (blocks.isEmpty()) return emptyList()
    val firstTextIndex = blocks.indexOfFirst { it is MessageBlock.Text }
    val working = if (firstTextIndex > 0) {
        val prefix = blocks.subList(0, firstTextIndex)
        val firstText = blocks[firstTextIndex] as MessageBlock.Text
        val nextTextOffset = blocks.drop(firstTextIndex + 1).indexOfFirst { it is MessageBlock.Text }
        val postCommentarySlice = if (nextTextOffset >= 0) {
            blocks.subList(firstTextIndex + 1, firstTextIndex + 1 + nextTextOffset)
        } else {
            blocks.drop(firstTextIndex + 1)
        }
        val shouldFoldLeadingThinking =
            prefix.all { it is MessageBlock.Thinking && it.isClosed } &&
                firstText.phase == ReplyPhase.Commentary &&
                postCommentarySlice.any { it is MessageBlock.ToolStep }
        if (shouldFoldLeadingThinking) {
            listOf(firstText) + prefix + blocks.drop(firstTextIndex + 1)
        } else {
            blocks
        }
    } else {
        blocks
    }
    return buildList {
        val buffer = mutableListOf<MessageBlock>()
        fun flushBuffer() {
            if (buffer.isEmpty()) return
            add(TimelineSegment.ActivityGroup(stableId = buffer.first().id, blocks = buffer.toList()))
            buffer.clear()
        }
        working.forEach { block ->
            if (block is MessageBlock.Text) {
                flushBuffer()
                add(TimelineSegment.TextBlock(block))
            } else {
                buffer += block
            }
        }
        flushBuffer()
    }
}

/** A display-only projection. Stored messages and provider reasoning/signatures stay untouched. */
internal fun groupChatMessages(messages: List<Message>): List<DisplayChatMessage> = buildList {
    val turn = mutableListOf<Message>()
    fun flush() {
        if (turn.isEmpty()) return
        val assistantBuffer = mutableListOf<Message>()
        fun flushAssistantBuffer() {
            if (assistantBuffer.isEmpty()) return
            val rawBlocks = assistantBuffer.flatMap { it.resolvedBlocks() }
            val turnIsStreaming = assistantBuffer.any { it.status == MessageStatus.Streaming }
            val normalizedBlocks = rawBlocks.mapIndexed { index, block ->
                if (block is MessageBlock.Thinking && !block.isClosed && (index < rawBlocks.lastIndex || !turnIsStreaming)) {
                    block.copy(isClosed = true)
                } else {
                    block
                }
            }
            val answerAnchor = assistantBuffer.lastOrNull {
                it.role == MessageRole.Assistant && it.replyPhase == ReplyPhase.Answer && it.content.isNotBlank()
            } ?: assistantBuffer.lastOrNull { it.role == MessageRole.Assistant } ?: assistantBuffer.last()
            val stableId = assistantBuffer.first().id
            if (normalizedBlocks.isNotEmpty() || turnIsStreaming || answerAnchor.status == MessageStatus.Failed) {
                add(
                    DisplayChatMessage(
                        message = answerAnchor,
                        timelineBlocks = normalizedBlocks,
                        timelineSegments = buildTimelineSegments(normalizedBlocks),
                        isTurnStreaming = turnIsStreaming,
                        stableKey = stableId
                    )
                )
            }
            assistantBuffer.clear()
        }
        turn.forEach { message ->
            if (message.role == MessageRole.Assistant || message.role == MessageRole.Tool) {
                assistantBuffer += message
            } else {
                flushAssistantBuffer()
                add(DisplayChatMessage(message = message, stableKey = message.id))
            }
        }
        flushAssistantBuffer()
        turn.clear()
    }
    messages.forEach { message ->
        if (message.role == MessageRole.User || (turn.isNotEmpty() && turn.first().conversationId != message.conversationId)) {
            flush()
        }
        turn += message
    }
    flush()
}
