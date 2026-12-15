package com.flowchat.app.presentation.chat

import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.ReplyPhase
import com.flowchat.app.domain.model.ToolStepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageBlockReducerTest {
    @Test
    fun finalizingInterleavedTextTwiceKeepsOrderIdsAndThinkingDuration() {
        for (withTail in listOf(false, true)) {
            val reducer = MessageBlockReducer()
            reducer.onTextDelta("甲")
            reducer.onReasoningDelta("中", now = 10L)
            reducer.onReasoningDelta("间", now = 65L)
            if (withTail) reducer.onTextDelta("乙", now = 100L)

            val before = reducer.snapshot()
            val expected = if (withTail) "甲\n\n乙" else "甲"
            repeat(2) {
                reducer.replaceFinalText(before.content, ReplyPhase.Commentary)
                val after = reducer.snapshot()
                assertEquals(expected, after.content)
                assertEquals(before.blocks.map { it.id }, after.blocks.map { it.id })
                assertTrue(after.blocks.filterIsInstance<MessageBlock.Text>().all { it.phase == ReplyPhase.Commentary })
                assertTrue((after.blocks[1] as MessageBlock.Thinking).isClosed)
                assertEquals("中间", after.reasoning)
                assertEquals(55L, after.reasoningMillis)
            }
        }
    }

    @Test
    fun newAnswerAfterToolCanRepeatPriorCommentaryWithoutLosingText() {
        for (answer in listOf("甲", "甲\n\n乙")) {
            for (withThinking in listOf(false, true)) {
                val reducer = MessageBlockReducer()
                reducer.onTextDelta("甲", ReplyPhase.Commentary)
                reducer.onToolCallStarted("clock", "read_clock", "reading")
                val history = reducer.onToolCallFinished("clock", ToolStepStatus.Success, "done")
                if (withThinking) reducer.onReasoningDelta("想")

                val finalized = reducer.replaceFinalText(answer)
                assertEquals(history, finalized.take(history.size))
                val afterTool = finalized.drop(history.size)
                assertEquals(if (withThinking) 2 else 1, afterTool.size)
                if (withThinking) assertTrue((afterTool.first() as MessageBlock.Thinking).isClosed)
                val block = afterTool.last() as MessageBlock.Text
                assertEquals(answer, block.text)
                assertEquals(ReplyPhase.Answer, block.phase)

                // Both per-round completion and the aggregate
                // snapshot must be safe to replay after the answer has been published.
                assertEquals(finalized, reducer.replaceFinalText(answer))
                assertEquals(finalized, reducer.replaceFinalText(reducer.snapshot().content))
            }
        }
    }

    @Test
    fun replacingOrSuppressingARoundLeavesPriorToolCommentaryIntact() {
        val reducer = MessageBlockReducer()
        reducer.onTextDelta("甲", ReplyPhase.Commentary)
        reducer.onToolCallStarted("clock", "read_clock", "reading")
        val history = reducer.onToolCallFinished("clock", ToolStepStatus.Success, "done")
        reducer.onTextDelta("甲")
        reducer.onReasoningDelta("思考")
        reducer.onTextDelta("乙")
        val streamed = reducer.snapshot()
        assertEquals(streamed.blocks, reducer.replaceFinalText(streamed.content))
        val interrupted = "甲\n\n乙\n\n中断"
        repeat(2) {
            val blocks = reducer.replaceFinalText(interrupted)
            assertEquals(history, blocks.take(history.size))
            assertEquals(interrupted, blocks.filterIsInstance<MessageBlock.Text>()
                .filter { it.phase == ReplyPhase.Answer }.joinToString("\n\n") { it.text })
        }
        reducer.replaceFinalText("替代提示")
        assertEquals("甲\n\n替代提示", reducer.snapshot().content)
        reducer.onReasoningDelta("继续")
        reducer.onTextDelta("隐藏内容")
        val cleared = reducer.replaceFinalText("")
        assertEquals(history, cleared.take(history.size))
        assertEquals("甲", reducer.snapshot().content)
        assertEquals("思考\n\n继续", reducer.snapshot().reasoning)
    }

    @Test
    fun multiRoundInterleavedStreamBuildsChronologicalBlocksAndSealsThinkingPerTurn() {
        var now = 1_000L
        val reducer = MessageBlockReducer(idPrefix = "msg-1", clock = { now })

        // Round 1 thinking arrives in chunks
        reducer.onReasoningDelta("分析目标", now = 1_000L)
        now = 2_800L
        reducer.onReasoningDelta("，尝试打开App", now = 2_800L)

        val liveRound1 = reducer.currentBlocks(now = 2_800L)
        assertEquals(1, liveRound1.size)
        val think1Live = liveRound1[0] as MessageBlock.Thinking
        assertFalse(think1Live.isClosed)
        assertEquals("分析目标，尝试打开App", think1Live.text)
        assertEquals(1_800L, think1Live.durationMillis)

        // Tool call 1 starts: seals Thinking 1 with recorded duration and appends ToolStep(Running)
        now = 2_850L
        reducer.onToolCallStarted("call-1", "open_app", "正在打开「不存在的笔记」…", now = 2_850L)
        val afterToolStart = reducer.currentBlocks(now = 2_800L)
        assertEquals(2, afterToolStart.size)
        val think1Closed = afterToolStart[0] as MessageBlock.Thinking
        assertTrue(think1Closed.isClosed)
        assertEquals(1_800L, think1Closed.durationMillis)
        val step1Running = afterToolStart[1] as MessageBlock.ToolStep
        assertEquals("call-1", step1Running.callId)
        assertEquals(ToolStepStatus.Running, step1Running.status)
        assertEquals("正在打开「不存在的笔记」…", step1Running.summary)

        // Tool call 1 fails: updates in place without altering order
        now = 3_100L
        reducer.onToolCallFinished(
            callId = "call-1",
            status = ToolStepStatus.Failed,
            finalSummary = "未能打开「不存在的笔记」",
            detail = "No launchable app",
            now = 3_100L
        )

        // Round 2 thinking starts AFTER ToolStep 1 (never merged back into Thinking 1)
        now = 3_200L
        reducer.onReasoningDelta("找不到该应用，", now = 3_200L)
        now = 4_000L
        reducer.onReasoningDelta("改用原子笔记", now = 4_000L)
        reducer.onTextDelta("未找到该应用，改用原子笔记。", phase = ReplyPhase.Commentary, now = 4_000L)
        reducer.onToolCallStarted("call-2", "open_app", "正在打开「原子笔记」…", now = 4_050L)
        reducer.onToolCallFinished("call-2", ToolStepStatus.Success, "已打开「原子笔记」", now = 4_400L)

        // Final thinking + answer
        reducer.onReasoningDelta("确认页面已就绪", now = 4_500L)
        reducer.onTextDelta("已帮你记录到原子笔记。", phase = ReplyPhase.Answer, now = 4_900L)

        val snapshot = reducer.snapshot(now = 4_900L)
        val blocks = snapshot.blocks
        assertEquals(7, blocks.size)
        assertTrue(blocks[0] is MessageBlock.Thinking)
        assertTrue(blocks[1] is MessageBlock.ToolStep)
        assertTrue(blocks[2] is MessageBlock.Thinking)
        assertTrue(blocks[3] is MessageBlock.Text)
        assertTrue(blocks[4] is MessageBlock.ToolStep)
        assertTrue(blocks[5] is MessageBlock.Thinking)
        assertTrue(blocks[6] is MessageBlock.Text)

        assertEquals(listOf("think", "tool", "think", "text", "tool", "think", "text"), blocks.map {
            when (it) {
                is MessageBlock.Thinking -> "think"
                is MessageBlock.ToolStep -> "tool"
                is MessageBlock.Text -> "text"
            }
        })
        assertEquals("分析目标，尝试打开App", (blocks[0] as MessageBlock.Thinking).text)
        assertEquals(ToolStepStatus.Failed, (blocks[1] as MessageBlock.ToolStep).status)
        assertEquals("找不到该应用，改用原子笔记", (blocks[2] as MessageBlock.Thinking).text)
        assertEquals(800L, (blocks[2] as MessageBlock.Thinking).durationMillis)
        assertEquals(ReplyPhase.Commentary, (blocks[3] as MessageBlock.Text).phase)
        assertEquals(ToolStepStatus.Success, (blocks[4] as MessageBlock.ToolStep).status)
        assertEquals("确认页面已就绪", (blocks[5] as MessageBlock.Thinking).text)
        assertTrue((blocks[5] as MessageBlock.Thinking).isClosed)
        assertEquals(ReplyPhase.Answer, (blocks[6] as MessageBlock.Text).phase)
        assertEquals(blocks.map { it.id }.distinct().size, blocks.size)
    }

    @Test
    fun updatingToolStepByCallIdPreservesOrderWithMultipleToolSteps() {
        val reducer = MessageBlockReducer(idPrefix = "r", clock = { 100L })
        reducer.onToolCallStarted("c1", "observe_screen", "正在读取当前页面…", now = 100L)
        reducer.onToolCallStarted("c2", "tap_ui_element", "正在点击「保存」…", now = 120L)

        reducer.onToolCallFinished("c1", ToolStepStatus.Success, "已读取当前页面", now = 150L)
        val blocks = reducer.currentBlocks()
        assertEquals(2, blocks.size)
        assertEquals("c1", (blocks[0] as MessageBlock.ToolStep).callId)
        assertEquals(ToolStepStatus.Success, (blocks[0] as MessageBlock.ToolStep).status)
        assertEquals("c2", (blocks[1] as MessageBlock.ToolStep).callId)
        assertEquals(ToolStepStatus.Running, (blocks[1] as MessageBlock.ToolStep).status)
    }
}
