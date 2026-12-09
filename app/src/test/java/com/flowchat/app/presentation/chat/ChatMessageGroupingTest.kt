package com.flowchat.app.presentation.chat

import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.domain.model.ReplyPhase
import com.flowchat.app.domain.model.ToolStepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMessageGroupingTest {
    private fun assistant(
        content: String = "",
        reasoning: String = "",
        status: MessageStatus = MessageStatus.Complete,
        duration: Long = 100,
        blocks: List<MessageBlock> = emptyList()
    ) = Message(
        conversationId = "chat",
        role = MessageRole.Assistant,
        content = content,
        reasoningContent = reasoning,
        status = status,
        reasoningDurationMillis = duration,
        blocks = blocks
    )

    private fun user(content: String) = Message(conversationId = "chat", role = MessageRole.User, content = content)

    @Test
    fun multiRoundTurnProducesInterleavedChronologicalBlocksInsteadOfMergingThoughtsAtTop() {
        val round1 = assistant(
            content = "先尝试打开目标应用",
            reasoning = "思考1",
            blocks = listOf(
                MessageBlock.Thinking("r1:t", "思考1", 1200L, isClosed = true),
                MessageBlock.Text("r1:p", "先尝试打开目标应用", ReplyPhase.Commentary),
                MessageBlock.ToolStep("r1:s", "c1", "open_app", "未能打开「旧笔记」", status = ToolStepStatus.Failed)
            )
        ).copy(replyPhase = ReplyPhase.Commentary)
        val round2 = assistant(
            content = "已改用原子笔记完成记录。",
            reasoning = "思考2",
            blocks = listOf(
                MessageBlock.Thinking("r2:t", "思考2", 800L, isClosed = true),
                MessageBlock.ToolStep("r2:s", "c2", "open_app", "已打开「原子笔记」", status = ToolStepStatus.Success),
                MessageBlock.Text("r2:a", "已改用原子笔记完成记录。", ReplyPhase.Answer)
            )
        )
        val grouped = groupChatMessages(listOf(user("帮我记笔记"), round1, round2))
        assertEquals(2, grouped.size)
        val timeline = grouped[1].timelineBlocks
        assertEquals(6, timeline.size)
        assertEquals(
            listOf("思考1", "先尝试打开目标应用", "未能打开「旧笔记」", "思考2", "已打开「原子笔记」", "已改用原子笔记完成记录。"),
            timeline.map {
                when (it) {
                    is MessageBlock.Thinking -> it.text
                    is MessageBlock.ToolStep -> it.summary
                    is MessageBlock.Text -> it.text
                }
            }
        )
        assertEquals(round1.id, grouped[1].stableKey)
        assertEquals(round2.id, grouped[1].message.id)
        assertFalse(grouped[1].isTurnStreaming)
    }

    @Test
    fun legacyRowsWithoutBlocksJsonAssembleChronologicallyAtReadTime() {
        val first = assistant("开始安装", "检查环境").copy(replyPhase = ReplyPhase.Commentary)
        val tool = Message(conversationId = "chat", role = MessageRole.Tool, content = "run_command\nok")
        val final = assistant("安装完成", "核对退出码")
        val grouped = groupChatMessages(listOf(user("安装"), first, tool, final))
        assertEquals(2, grouped.size)
        val blocks = grouped[1].timelineBlocks
        assertEquals(5, blocks.size)
        assertEquals("检查环境", (blocks[0] as MessageBlock.Thinking).text)
        assertEquals("开始安装", (blocks[1] as MessageBlock.Text).text)
        assertEquals("run_command", (blocks[2] as MessageBlock.ToolStep).toolName)
        assertEquals("核对退出码", (blocks[3] as MessageBlock.Thinking).text)
        assertEquals("安装完成", (blocks[4] as MessageBlock.Text).text)
    }

    @Test
    fun aNewUserTurnOrConversationStartsANewTimelineEntry() {
        val first = assistant(reasoning = "第一轮")
        val second = assistant(reasoning = "第二轮")
        val third = assistant(reasoning = "其他会话").copy(conversationId = "other")
        val grouped = groupChatMessages(listOf(user("一"), first, user("二"), second, third))
        assertEquals(5, grouped.size)
        assertEquals("第一轮", (grouped[1].timelineBlocks.single() as MessageBlock.Thinking).text)
        assertEquals("第二轮", (grouped[3].timelineBlocks.single() as MessageBlock.Thinking).text)
        assertEquals("其他会话", (grouped[4].timelineBlocks.single() as MessageBlock.Thinking).text)
    }

    @Test
    fun activeTrailingThinkingRemainsOpenWhileEarlierThinkingIsClosed() {
        val round1 = assistant(
            content = "",
            reasoning = "第一步",
            blocks = listOf(
                MessageBlock.Thinking("r1:t", "第一步", 500L, isClosed = true),
                MessageBlock.ToolStep("r1:s", "c1", "observe_screen", "已读取页面", status = ToolStepStatus.Success)
            )
        )
        val active = assistant(
            reasoning = "接着思考",
            status = MessageStatus.Streaming,
            blocks = listOf(MessageBlock.Thinking("r2:t", "接着思考", 300L, isClosed = false))
        )
        val grouped = groupChatMessages(listOf(user("执行"), round1, active))
        assertEquals(2, grouped.size)
        assertTrue(grouped[1].isTurnStreaming)
        val blocks = grouped[1].timelineBlocks
        assertTrue((blocks[0] as MessageBlock.Thinking).isClosed)
        assertFalse((blocks[2] as MessageBlock.Thinking).isClosed)
    }

    @Test
    fun pendingFirstResponseAndErrorsRemainVisible() {
        val pending = groupChatMessages(listOf(assistant(status = MessageStatus.Streaming)))
        assertEquals(1, pending.size)
        assertTrue(pending[0].isTurnStreaming)
        assertTrue(pending[0].timelineBlocks.isEmpty())

        val failed = groupChatMessages(listOf(assistant(status = MessageStatus.Failed)))
        assertEquals(1, failed.size)
    }

    @Test
    fun stoppedTurnsPreserveOnlyActualBlocksAndSkipEmptyStoppedPlaceholders() {
        val stoppedWithTool = assistant(
            content = "",
            status = MessageStatus.Stopped,
            blocks = listOf(
                MessageBlock.Thinking("t1", "分析原因", 400L, isClosed = true),
                MessageBlock.ToolStep("s1", "c1", "force_stop_app", "已取消停止「com.wan.tools」", status = ToolStepStatus.Cancelled)
            )
        )
        val withToolGrouped = groupChatMessages(listOf(user("停止工具"), stoppedWithTool))
        assertEquals(2, withToolGrouped.size)
        assertEquals(2, withToolGrouped[1].timelineBlocks.size)

        val emptyStopped = assistant(content = "", reasoning = "", status = MessageStatus.Stopped, blocks = emptyList())
        val emptyGrouped = groupChatMessages(listOf(user("测试"), emptyStopped))
        assertEquals(1, emptyGrouped.size)
    }

    @Test
    fun codexInterleavedFlowFoldsLeadingThinkingAndGroupsActivityBetweenText() {
        val round1 = assistant(
            content = "我会先只读检查项目结构。",
            reasoning = "先理清检查范围",
            blocks = listOf(
                MessageBlock.Thinking("t0", "先理清检查范围", 400L, isClosed = true),
                MessageBlock.Text("c1", "我会先只读检查项目结构。", ReplyPhase.Commentary),
                MessageBlock.ToolStep("s1", "call1", "run_command", "已运行命令「ls」", status = ToolStepStatus.Success)
            )
        ).copy(replyPhase = ReplyPhase.Commentary)
        val round2 = assistant(
            content = "",
            reasoning = "接着查看核心目录",
            blocks = listOf(
                MessageBlock.Thinking("t1", "接着查看核心目录", 300L, isClosed = true),
                MessageBlock.ToolStep("s2", "call2", "run_command", "已运行命令「rg」", status = ToolStepStatus.Success)
            )
        ).copy(replyPhase = ReplyPhase.Commentary)
        val round3 = assistant(
            content = "已定位核心目录，接下来检查安全边界。",
            reasoning = "总结发现并准备下一批",
            blocks = listOf(
                MessageBlock.Thinking("t2", "总结发现并准备下一批", 200L, isClosed = true),
                MessageBlock.Text("c2", "已定位核心目录，接下来检查安全边界。", ReplyPhase.Commentary),
                MessageBlock.ToolStep("s3", "call3", "run_command", "已运行命令「git status」", status = ToolStepStatus.Success)
            )
        ).copy(replyPhase = ReplyPhase.Commentary)
        val round4 = assistant(
            content = "检查完成。",
            reasoning = "汇总结论",
            blocks = listOf(
                MessageBlock.Thinking("t3", "汇总结论", 150L, isClosed = true),
                MessageBlock.ToolStep("s4", "call4", "run_command", "已运行命令「git diff」", status = ToolStepStatus.Success),
                MessageBlock.Text("a1", "检查完成。", ReplyPhase.Answer)
            )
        )

        val grouped = groupChatMessages(listOf(user("看一下项目代码"), round1, round2, round3, round4))
        assertEquals(2, grouped.size)
        val segments = grouped[1].timelineSegments
        assertEquals(5, segments.size)

        val firstText = segments[0] as TimelineSegment.TextBlock
        assertEquals("我会先只读检查项目结构。", firstText.block.text)

        val firstGroup = segments[1] as TimelineSegment.ActivityGroup
        assertEquals(listOf("t0", "s1", "t1", "s2", "t2"), firstGroup.blocks.map { it.id })
        assertEquals("s2", firstGroup.lastToolStep?.id)
        assertFalse(firstGroup.isActive)

        val secondText = segments[2] as TimelineSegment.TextBlock
        assertEquals("已定位核心目录，接下来检查安全边界。", secondText.block.text)

        val secondGroup = segments[3] as TimelineSegment.ActivityGroup
        assertEquals(listOf("s3", "t3", "s4"), secondGroup.blocks.map { it.id })
        assertEquals("s4", secondGroup.lastToolStep?.id)

        val answer = segments[4] as TimelineSegment.TextBlock
        assertEquals("检查完成。", answer.block.text)
    }

    @Test
    fun pureChatThinkingDoesNotFoldBehindAnswer() {
        val segments = buildTimelineSegments(
            listOf(
                MessageBlock.Thinking("t0", "思考问题", 500L, isClosed = true),
                MessageBlock.Text("a1", "直接给出回答。", ReplyPhase.Answer)
            )
        )
        assertEquals(2, segments.size)
        assertTrue(segments[0] is TimelineSegment.ActivityGroup)
        assertTrue(segments[1] is TimelineSegment.TextBlock)
    }

    @Test
    fun liveRoundOneThinkingStaysActiveBeforeCommentaryArrives() {
        val segments = buildTimelineSegments(
            listOf(MessageBlock.Thinking("t0", "正在分析", 100L, isClosed = false))
        )
        assertEquals(1, segments.size)
        val group = segments[0] as TimelineSegment.ActivityGroup
        assertTrue(group.isActive)
        assertEquals("t0", group.activeThinking?.id)
    }

    @Test
    fun toolFirstTurnWithoutOpeningCommentaryPreservesInitialActivityGroup() {
        val segments = buildTimelineSegments(
            listOf(
                MessageBlock.Thinking("t0", "直接查", 200L, isClosed = true),
                MessageBlock.ToolStep("s1", "c1", "run_command", "已运行命令「ls」", status = ToolStepStatus.Success),
                MessageBlock.Thinking("t1", "整理中", 150L, isClosed = true),
                MessageBlock.Text("c1", "拿到目录结构了，继续排查。", ReplyPhase.Commentary),
                MessageBlock.ToolStep("s2", "c2", "force_stop_app", "已取消停止「com.wan.tools」", status = ToolStepStatus.Cancelled)
            )
        )
        assertEquals(3, segments.size)
        val g1 = segments[0] as TimelineSegment.ActivityGroup
        assertEquals(listOf("t0", "s1", "t1"), g1.blocks.map { it.id })
        assertEquals("s1", g1.lastToolStep?.id)
        val midText = segments[1] as TimelineSegment.TextBlock
        assertEquals("拿到目录结构了，继续排查。", midText.block.text)
        val g2 = segments[2] as TimelineSegment.ActivityGroup
        assertEquals(listOf("s2"), g2.blocks.map { it.id })
        assertEquals("s2", g2.lastToolStep?.id)
    }
}
