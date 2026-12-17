package com.flowchat.app.device

import androidx.activity.ComponentActivity
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.flowchat.app.domain.model.*
import com.flowchat.app.presentation.chat.MessageComposer
import com.flowchat.app.presentation.chat.MessageList
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Local fixtures only. Advance Compose's clock explicitly to check intermediate frames. */
class StreamMotionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val reply = mutableStateOf(Message("reply", "fixture", MessageRole.Assistant, "",
        status = MessageStatus.Streaming))
    private val question = Message("question", "fixture", MessageRole.User, "测试换行和工具切换。\n".repeat(45))

    private fun render() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FlowChatTheme(AppAppearance.Light) {
                MessageList(listOf(question, reply.value), null, null, false, Modifier.fillMaxSize())
            }
        }
        advance(320)
    }

    private fun advance(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun show(vararg blocks: MessageBlock, done: Boolean = false) {
        compose.runOnUiThread {
            reply.value = reply.value.copy(blocks = blocks.toList(),
                status = if (done) MessageStatus.Complete else MessageStatus.Streaming)
        }
    }

    private fun sample(prefix: String) = compose.onAllNodes(hasText(prefix, substring = true), useUnmergedTree = true)
        .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }
        .first { it.text.startsWith(prefix) }

    private fun scroll() = compose.onNodeWithTag("chat-message-list").fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test fun burstIncludingFinalSnapshotRevealsProgressivelyAndTracksBottom() {
        render()
        val answer = "新文字会逐渐显现，换行时保持平稳。".repeat(15)
        val initial = scroll()
        show(MessageBlock.Text("answer", answer), done = true)
        advance(96)
        val early = sample("新文")
        assertTrue(early.length in 2 until answer.length)
        assertTrue(early.spanStyles.any { it.item.color.alpha < 1f })
        advance(128)
        val middle = sample("新文")
        assertTrue(middle.length > early.length)
        val intermediate = scroll()
        advance(1500)
        assertEquals(answer, sample("新文").text)
        assertTrue("Expected continuous movement: $initial, $intermediate, ${scroll()}",
            initial < intermediate && intermediate < scroll())
        compose.onNodeWithText(answer).assertIsDisplayed()
    }

    @Test fun thinkingStaysCappedThroughToolHandoffAndMarkdownFinishes() {
        render()
        val thought = MessageBlock.Thinking("thinking", "分析现有信息，确定下一步。".repeat(28))
        show(thought)
        advance(112)
        assertTrue(sample("分析").length in 2 until thought.text.length)
        advance(1100)
        val before = scroll()
        val tool = MessageBlock.ToolStep("tool", "fixture", "web_search", "正在搜索…")
        show(thought.copy(isClosed = true), tool)
        advance(32)
        val transitioning = scroll()
        advance(680)
        val after = scroll()
        assertTrue("Abrupt collapse: $before, $transitioning, $after", transitioning > after && before > after)
        compose.onNodeWithText(tool.summary).assertIsDisplayed()
        show(thought.copy(isClosed = true), tool.copy(status = ToolStepStatus.Success, summary = "已搜索"),
            MessageBlock.Text("result", "答复 **完成**\n\n- 结果一\n- 结果二\n\n```kt\nval x = 1\n```"), done = true)
        advance(1400)
        compose.onNodeWithText("答复 完成").assertIsDisplayed()
        compose.onNodeWithText("结果二").assertIsDisplayed()
        compose.onNodeWithText("val x = 1").assertIsDisplayed()
    }

    @Test fun consecutiveBurstsKeepThePrefixAndStopRevealsAllRemainingText() {
        render()
        val cluster = "👩‍💻"
        val prefix = "连续输出"
        var previous = ""
        repeat(8) { index ->
            val target = prefix + cluster.repeat((index + 1) * 5)
            show(MessageBlock.Text("answer", target))
            advance(if (index == 0) 96 else 48)
            val visible = sample("连续").text
            assertTrue(visible.startsWith(previous))
            assertTrue(target.startsWith(visible))
            assertEquals(0, (visible.length - prefix.length) % cluster.length)
            previous = visible
        }
        compose.runOnUiThread { reply.value = reply.value.copy(status = MessageStatus.Stopped) }
        advance(64)
        assertEquals(prefix + cluster.repeat(40), sample("连续").text)
    }

    /** Optional deterministic playback. Capture just this test surface, never the device display. */
    @Test fun captureLocalPlayback() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("captureStream") == "true")
        val dir = File(compose.activity.cacheDir, "stream").apply { mkdirs() }
        val user = question.copy(content = "翻翻我的旅行笔记，写一段雨天的苏州。")
        val conversation = Conversation(id = "fixture", providerId = "local", modelName = "Floryx")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FlowChatTheme(AppAppearance.Light) {
                Scaffold(bottomBar = {
                    MessageComposer("", emptyList(), false, true, reply.value.status == MessageStatus.Streaming,
                        emptyList(), conversation, {}, {}, {}, {}, {}, onPickAttachment = {},
                        onRemoveAttachment = {}, onSelectModel = { _, _ -> })
                }) { padding ->
                    MessageList(listOf(user, reply.value), null, null, false,
                        Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp))
                }
            }
        }
        var frame = 0
        fun record(count: Int) = repeat(count) {
            advance(32)
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "frame-${frame++}.jpg").outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
        fun stream(text: String, update: (String) -> Unit) {
            var end = 0
            val chunks = listOf(9, 5, 16, 3, 11)
            var index = 0
            while (end < text.length) {
                val count = chunks[index++ % chunks.size]
                end = minOf(end + count, text.length)
                update(text.take(end))
                record((count + 1) / 2)
            }
        }
        record(8)
        val thought = MessageBlock.Thinking("idea", "在旅行笔记里找找苏州的片段。可以从一把伞、一碗面写起，沿着河边走到傍晚，把雨声和街巷里的细节串起来。")
        stream(thought.text) { show(thought.copy(text = it)) }
        record(9)
        val closed = thought.copy(isClosed = true, durationMillis = 1200L)
        val tool = MessageBlock.ToolStep("read", "local", "workspace_read", "正在阅读旅行笔记…")
        show(closed, tool)
        record(25)
        val read = tool.copy(status = ToolStepStatus.Success, summary = "已阅读旅行笔记")
        show(closed, read)
        record(12)
        val prose = "雨是从一碗面吃到一半的时候落下来的。\n\n面馆的门敞着，正对着一座小石桥。起先只是桥面上多了几点深色，等我把最后一口汤喝完，对岸的白墙已经被雨洗得发亮。老板娘从柜台底下摸出一把伞，说，拿去用吧，回来的时候搁在门口就好。\n\n我撑着伞沿河往东走。屋檐低，伞沿时不时擦过瓦片，积在上面的水就哗啦一声，全落在肩膀上。有个小孩蹲在台阶上看鱼，手里紧紧攥着半块没舍得吃的桂花糕。\n\n后来雨小了。河上的船慢慢多起来，摇橹的人把一首歌唱得断断续续。每过一座桥，歌声就消失一会儿，再从桥的另一头冒出来。\n\n傍晚回去还伞，面馆门口已经挨挨挤挤地靠了七八把。我把自己的那把也放进去，忽然想起，早上出门时，我根本没带伞。"
        stream(prose) { show(closed, read, MessageBlock.Text("answer", it)) }
        show(closed, read, MessageBlock.Text("answer", prose), done = true)
        record(32)
    }
}
