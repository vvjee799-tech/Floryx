package com.flowchat.app.device

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.flowchat.app.R
import com.flowchat.app.domain.chat.TaskEffectRegistry
import com.flowchat.app.domain.model.*
import com.flowchat.app.presentation.chat.ConversationHeaderTitle
import com.flowchat.app.presentation.chat.MessageComposer
import com.flowchat.app.presentation.chat.MessageList
import com.flowchat.app.presentation.overlay.ExpandedAssistantPanel
import com.flowchat.app.presentation.overlay.FloatingAssistantState
import com.flowchat.app.presentation.overlay.FloatingTaskPhase
import com.flowchat.app.presentation.overlay.FloatingTaskProgress
import com.flowchat.app.presentation.overlay.ScreenQuestionState
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import java.io.File
import org.junit.Rule
import org.junit.Test

/** A single local turn. No account, model call, or device action is involved. */
class TaskTimelineInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val theme = mutableStateOf(AppAppearance.Light)
    private val fontScale = mutableStateOf(1f)
    private val conversation = Conversation(id = "timeline", providerId = "fixture", modelName = "deepseek-v4-flash")
    private val question = Message("user", conversation.id, MessageRole.User, "查一下周末市集的时间，帮我记到日历里。")
    private val thinking = MessageBlock.Thinking("thinking", "先核对活动时间，再检查日历里的安排。", 1250L, true)
    private val actions = listOf(
        "web_search" to "搜索「周末市集」",
        "open_app:日历" to "打开「日历」",
        "observe_screen" to "读取日历页面",
        "tap_ui_element" to "点击「新建日程」",
        "input_text" to "填写活动信息",
        TaskEffectRegistry.VerifyToolName to "核对日程"
    )
    private val steps = mutableStateOf<List<MessageBlock>>(emptyList())
    private val running = mutableStateOf(true)

    private fun showSteps(count: Int, live: Boolean) {
        running.value = live
        steps.value = buildList {
            add(thinking)
            actions.take(count).forEachIndexed { index, (tool, label) ->
                val active = live && index == count - 1
                val start = 10_000L + index * 2000L
                add(MessageBlock.ToolStep(
                    id = "action-$index", callId = "call-$index", toolName = tool,
                    summary = if (active) "正在$label…" else "已$label",
                    detail = if (index == 0) "周六 10:00 至 16:00，河畔公园" else null,
                    status = if (active) ToolStepStatus.Running else ToolStepStatus.Success,
                    startedAt = start, finishedAt = if (active) null else start + 600L + index * 165L
                ))
            }
            if (!live) add(MessageBlock.Text("answer", "已记到日历。周六上午 10 点，河畔公园见。"))
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    private fun render(request: Message = question) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale.value)) {
                FlowChatTheme(theme.value) {
                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = { ConversationHeaderTitle(null, "Floryx") },
                                navigationIcon = { IconButton({}) { Icon(Icons.Outlined.Menu, null) } },
                                actions = { IconButton({}) { Icon(Icons.Outlined.MoreHoriz, null) } },
                                expandedHeight = 56.dp
                            )
                        },
                        bottomBar = {
                            MessageComposer("", emptyList(), false, true, running.value, emptyList(), conversation,
                                {}, {}, {}, {}, {}, onPickAttachment = {}, onRemoveAttachment = {}, onSelectModel = { _, _ -> })
                        }
                    ) { padding ->
                        val reply = Message("reply", conversation.id, MessageRole.Assistant, "",
                            status = if (running.value) MessageStatus.Streaming else MessageStatus.Complete,
                            blocks = steps.value)
                        MessageList(listOf(request, reply), null, null, false,
                            Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp))
                    }
                }
            }
        }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureTimeline") != "true") return
        val file = File(compose.activity.cacheDir, "timeline-$name.png")
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun expandingWhileRunningPreservesHistoryAndNestedDetails() {
        showSteps(3, true)
        render()
        compose.onNodeWithText("正在读取日历页面…").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            .assert(hasStateDescription(compose.activity.getString(R.string.timeline_collapsed)))
        capture("01-running")
        compose.onNodeWithText("正在读取日历页面…").performClick()
        compose.onNodeWithText("已搜索「周末市集」").assertIsDisplayed().performClick()
        compose.onNodeWithText("周六 10:00 至 16:00，河畔公园").assertIsDisplayed()
        compose.runOnIdle { showSteps(4, true) }
        compose.onAllNodesWithText("正在点击「新建日程」…").assertCountEquals(1)
        compose.onNodeWithText("周六 10:00 至 16:00，河畔公园").assertIsDisplayed()
        compose.onNodeWithText("已搜索「周末市集」").performClick()
        capture("02-expanded")
        compose.runOnIdle { showSteps(actions.size, false) }
        compose.onNodeWithText("已填写活动信息").assertIsDisplayed()
        compose.onNodeWithText("0.6s").assertDoesNotExist()
        compose.onNodeWithText("1.3s").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.timeline_thought)).assertIsDisplayed()
        capture("03-complete")
        compose.runOnIdle { theme.value = AppAppearance.Dark }
        capture("04-dark")
        compose.runOnIdle { fontScale.value = 1.5f }
        compose.onNodeWithText("已填写活动信息").assertIsDisplayed()
        capture("05-large")
    }

    /** Optional frame capture uses only the fixture's Compose surface, never the device display. */
    @Test fun captureTimelinePlayback() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("capturePlayback") == "true")
        val folder = File(compose.activity.cacheDir, "playback").apply { mkdirs() }
        compose.mainClock.autoAdvance = false
        showSteps(1, true)
        render()
        compose.mainClock.advanceTimeBy(160L)
        var frame = 0
        fun record(count: Int) {
            repeat(count) {
                compose.mainClock.advanceTimeBy(48L)
                File(folder, "frame-${frame++}.png").outputStream().use {
                    compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        record(26)
        for (step in 2..actions.size) {
            compose.runOnUiThread { showSteps(step, true) }
            record(22)
            if (step == 3) {
                compose.onNodeWithText("正在读取日历页面…").performClick()
                record(13)
            }
        }
        compose.runOnUiThread { showSteps(actions.size, false) }
        record(32)
        compose.onNodeWithText("已核对日程").assertIsDisplayed()
    }

    @Test fun failedStepRemainsDiscoverableAfterNextActionSucceeds() {
        running.value = false
        val failure = MessageBlock.ToolStep("read", "read", "workspace_read", "未能读取文件",
            detail = "文件已移动", status = ToolStepStatus.Failed)
        val next = MessageBlock.ToolStep("find", "find", "workspace_search", "已搜索工作区",
            status = ToolStepStatus.Success)
        steps.value = listOf(thinking, failure)
        render(question.copy(content = "帮我找一下上周的会议纪要。"))
        compose.onNodeWithText(failure.summary).assert(hasTextExactly(failure.summary))
        compose.runOnIdle { steps.value = List(4) { failure.copy(id = "read-$it", callId = "read-$it") } }
        compose.onNodeWithText(failure.summary).assert(hasTextExactly(failure.summary))
        compose.runOnIdle { steps.value = listOf(failure, next) }
        compose.onNodeWithText(next.summary).assert(hasTextExactly(next.summary)).performClick()
        compose.onNodeWithText(failure.summary).performClick()
        compose.onNodeWithText("文件已移动").assertIsDisplayed()
        capture("06-failure")
        compose.onNodeWithText(compose.activity.getString(R.string.reply_activity))
            .assert(hasStateDescription(compose.activity.getString(R.string.timeline_expanded))).performClick()
        compose.onNodeWithText("文件已移动").assertDoesNotExist()
        compose.runOnIdle { steps.value = listOf(failure.copy(
            status = ToolStepStatus.Cancelled, summary = "已取消读取文件", detail = null), next) }
        compose.onNodeWithText("1 步取消").assertDoesNotExist()
        compose.onNodeWithText("1 cancellation").assertDoesNotExist()
        compose.onNodeWithText(next.summary).performClick()
        compose.onNodeWithText("已取消读取文件").assertHasNoClickAction()
    }

    @Test fun unfinishedHistoricalActionDoesNotPretendToBeLive() {
        running.value = false
        steps.value = listOf(MessageBlock.ToolStep("read", "read", "observe_screen", "正在读取页面…"))
        render()
        compose.onNodeWithText("正在读取页面…").assertDoesNotExist()
        val title = compose.activity.getString(R.string.timeline_unconfirmed,
            compose.activity.getString(R.string.tool_action_observe_screen))
        compose.onNodeWithText(title).assertIsDisplayed().assertHasNoClickAction()
    }

    @Test fun floatingPanelShowsLiveToolAndYieldsToWaitingState() {
        val progress = mutableStateOf(FloatingTaskProgress(FloatingTaskPhase.UsingTool, statusDetail = "正在搜索周末市集"))
        compose.setContent {
            FlowChatTheme(AppAppearance.Dark) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.padding(20.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        ExpandedAssistantPanel(
                            FloatingAssistantState(isStreaming = true, activeToolName = "web_search",
                                assistantText = "我先查一下活动时间。", progress = progress.value),
                            ScreenQuestionState(), watching = false, onCollapse = {}, onSend = {}, onStop = {},
                            onConfirmationResponse = { _, _, _ -> }
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("正在搜索周末市集").assertIsDisplayed()
        capture("07-overlay")
        compose.runOnIdle { progress.value = FloatingTaskProgress(FloatingTaskPhase.WaitingForUser) }
        compose.onNodeWithText("正在搜索周末市集").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.floating_status_confirmation)).assertIsDisplayed()
    }
}
