package com.flowchat.app.presentation.chat

import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.ReplyPhase
import com.flowchat.app.domain.model.ToolStepStatus

internal class MessageBlockReducer(
    private val idPrefix: String = "blk",
    initialBlocks: List<MessageBlock> = emptyList(),
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    private val blocks = initialBlocks.toMutableList()
    private var activeThinkingStartedAt: Long? = null
    private var activeThinkingUpdatedAt: Long? = null
    private var nextIndex = initialBlocks.size

    fun currentBlocks(now: Long = clock()): List<MessageBlock> = synchronized(blocks) {
        blocks.map { block ->
            if (block is MessageBlock.Thinking && !block.isClosed && activeThinkingStartedAt != null) {
                val updatedAt = activeThinkingUpdatedAt ?: now
                val elapsed = (updatedAt - requireNotNull(activeThinkingStartedAt)).coerceAtLeast(block.durationMillis)
                block.copy(durationMillis = elapsed)
            } else {
                block
            }
        }
    }

    fun onReasoningDelta(delta: String, now: Long = clock()): List<MessageBlock> = synchronized(blocks) {
        if (delta.isEmpty()) return currentBlocks(now)
        val tail = blocks.lastOrNull()
        if (tail is MessageBlock.Thinking && !tail.isClosed) {
            val startedAt = activeThinkingStartedAt ?: now.also { activeThinkingStartedAt = it }
            activeThinkingUpdatedAt = now
            val elapsed = (now - startedAt).coerceAtLeast(tail.durationMillis)
            blocks[blocks.lastIndex] = tail.copy(text = tail.text + delta, durationMillis = elapsed)
        } else {
            activeThinkingStartedAt = now
            activeThinkingUpdatedAt = now
            blocks += MessageBlock.Thinking(
                id = nextBlockId("think"),
                text = delta,
                durationMillis = 0L,
                isClosed = false
            )
        }
        currentBlocks(now)
    }

    fun onTextDelta(delta: String, phase: ReplyPhase = ReplyPhase.Answer, now: Long = clock()): List<MessageBlock> =
        synchronized(blocks) {
            if (delta.isEmpty()) return currentBlocks(now)
            sealTailThinkingLocked(now)
            val tail = blocks.lastOrNull()
            if (tail is MessageBlock.Text && tail.phase == phase) {
                blocks[blocks.lastIndex] = tail.copy(text = tail.text + delta)
            } else {
                blocks += MessageBlock.Text(
                    id = nextBlockId("text"),
                    text = delta,
                    phase = phase
                )
            }
            currentBlocks(now)
        }

    fun onToolCallStarted(
        callId: String,
        toolName: String,
        runningSummary: String,
        detail: String? = null,
        now: Long = clock()
    ): List<MessageBlock> = synchronized(blocks) {
        sealTailThinkingLocked(now)
        val existingIndex = blocks.indexOfFirst { it is MessageBlock.ToolStep && it.callId == callId }
        if (existingIndex >= 0) {
            val existing = blocks[existingIndex] as MessageBlock.ToolStep
            blocks[existingIndex] = existing.copy(
                toolName = toolName,
                summary = runningSummary,
                detail = detail ?: existing.detail,
                status = ToolStepStatus.Running
            )
        } else {
            blocks += MessageBlock.ToolStep(
                id = nextBlockId("tool"),
                callId = callId,
                toolName = toolName,
                summary = runningSummary,
                detail = detail,
                status = ToolStepStatus.Running,
                startedAt = now
            )
        }
        currentBlocks(now)
    }

    fun onToolCallProgress(
        callId: String,
        summary: String? = null,
        detail: String? = null
    ): List<MessageBlock> = synchronized(blocks) {
        val index = blocks.indexOfFirst { it is MessageBlock.ToolStep && it.callId == callId }
        if (index >= 0) {
            val existing = blocks[index] as MessageBlock.ToolStep
            blocks[index] = existing.copy(
                summary = summary ?: existing.summary,
                detail = detail ?: existing.detail
            )
        }
        currentBlocks()
    }

    fun onToolCallFinished(
        callId: String,
        status: ToolStepStatus,
        finalSummary: String,
        detail: String? = null,
        now: Long = clock()
    ): List<MessageBlock> = synchronized(blocks) {
        val index = blocks.indexOfFirst { it is MessageBlock.ToolStep && it.callId == callId }
        if (index >= 0) {
            val existing = blocks[index] as MessageBlock.ToolStep
            blocks[index] = existing.copy(
                summary = finalSummary,
                detail = detail,
                status = status,
                finishedAt = now
            )
        }
        currentBlocks(now)
    }

    fun sealTailThinking(now: Long = clock()): List<MessageBlock> = synchronized(blocks) {
        sealTailThinkingLocked(now)
        currentBlocks(now)
    }

    fun setTextPhase(phase: ReplyPhase): List<MessageBlock> = synchronized(blocks) {
        for (i in blocks.indices) {
            val block = blocks[i]
            if (block is MessageBlock.Text && block.phase != phase) {
                blocks[i] = block.copy(phase = phase)
            }
        }
        currentBlocks()
    }

    fun clearTrailingUnpublishedText(): List<MessageBlock> = synchronized(blocks) {
        val lastToolIndex = blocks.indexOfLast { it is MessageBlock.ToolStep }
        if (lastToolIndex < blocks.lastIndex) {
            val suffix = blocks.subList(lastToolIndex + 1, blocks.size)
            suffix.removeAll { it is MessageBlock.Text }
        }
        currentBlocks()
    }

    fun replaceFinalText(
        text: String,
        phase: ReplyPhase = ReplyPhase.Answer,
        now: Long = clock()
    ): List<MessageBlock> = synchronized(blocks) {
        sealTailThinkingLocked(now)
        if (text.isBlank()) {
            if (blocks.lastOrNull() is MessageBlock.Text) {
                blocks.removeAt(blocks.lastIndex)
            }
            return currentBlocks(now)
        }
        val tail = blocks.lastOrNull()
        if (tail is MessageBlock.Text) {
            blocks[blocks.lastIndex] = tail.copy(text = text, phase = phase)
        } else {
            blocks += MessageBlock.Text(
                id = nextBlockId("text"),
                text = text,
                phase = phase
            )
        }
        currentBlocks(now)
    }

    fun snapshot(now: Long = clock()): ReplySnapshot {
        val current = currentBlocks(now)
        val contentText = current.filterIsInstance<MessageBlock.Text>()
            .map { it.text }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
        val thinkingBlocks = current.filterIsInstance<MessageBlock.Thinking>()
        val reasoningText = thinkingBlocks
            .map { it.text }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
        val reasoningMillis = thinkingBlocks.sumOf { it.durationMillis.coerceAtLeast(0L) }
        return ReplySnapshot(
            content = contentText,
            reasoning = reasoningText,
            reasoningMillis = reasoningMillis,
            blocks = current
        )
    }

    private fun sealTailThinkingLocked(now: Long) {
        for (i in blocks.indices) {
            val block = blocks[i]
            if (block is MessageBlock.Thinking && !block.isClosed) {
                val endAt = activeThinkingUpdatedAt ?: now
                val elapsed = activeThinkingStartedAt?.let { (endAt - it).coerceAtLeast(block.durationMillis) }
                    ?: block.durationMillis
                blocks[i] = block.copy(durationMillis = elapsed, isClosed = true)
            }
        }
        activeThinkingStartedAt = null
        activeThinkingUpdatedAt = null
    }

    private fun nextBlockId(kind: String): String {
        val idx = nextIndex++
        return "$idPrefix:$kind:$idx"
    }
}
