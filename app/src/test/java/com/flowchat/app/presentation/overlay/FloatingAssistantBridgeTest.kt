package com.flowchat.app.presentation.overlay

import com.flowchat.app.domain.model.Conversation
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.MessageStatus
import com.flowchat.app.domain.model.ToolStepStatus
import com.flowchat.app.presentation.chat.ChatUiState
import com.flowchat.app.presentation.chat.DeviceActionConfirmationUi
import com.flowchat.app.domain.terminal.CommandSnapshot
import com.flowchat.app.domain.terminal.CommandEnvironment
import com.flowchat.app.domain.terminal.CommandStatus
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingAssistantBridgeTest {
    @Test fun aQueuedConfirmationTouchDoesNotCancelTheJustApprovedTask() {
        var now = 100L
        val control = com.flowchat.app.domain.device.DeviceTaskControl()
        val bridge = FloatingAssistantBridge(control) { now }
        val task = control.begin()
        control.arm(task)
        bridge.publish(FloatingAssistantState(pendingDeviceActionConfirmation = DeviceActionConfirmationUi("test", "Approval", "Details")))
        assertEquals(false, bridge.onOutsideTouch(100))
        now = 120
        bridge.respondToConfirmation("c", "r", true)
        bridge.publish(FloatingAssistantState())
        assertEquals(false, bridge.onOutsideTouch(100))
        assertEquals(false, task.interrupted)
        assertEquals(true, bridge.onOutsideTouch(121))
    }

    @Test fun queuedAutomationTouchesAreIgnoredButANewTouchTakesOver() = runTest {
        var now = 100L
        val control = com.flowchat.app.domain.device.DeviceTaskControl()
        val bridge = FloatingAssistantBridge(control) { now }
        val task = control.begin()
        control.arm(task)
        bridge.withExternalUiAction {
            assertEquals(false, bridge.onOutsideTouch(110))
            now = 120
        }
        assertEquals(false, bridge.onOutsideTouch(110))
        assertEquals(false, task.interrupted)
        assertEquals(true, bridge.onOutsideTouch(121))
        assertEquals(true, task.interrupted)
    }


    @Test fun cancellingScreenCaptureRestoresOverlayVisibilityState() = runTest {
        val bridge = FloatingAssistantBridge()
        val gate = CompletableDeferred<Unit>()
        val capture = async(start = CoroutineStart.UNDISPATCHED) { bridge.withScreenCapture { gate.await() } }
        assertEquals(1, bridge.screenCaptureCount.value)
        capture.cancelAndJoin()
        assertEquals(0, bridge.screenCaptureCount.value)
        assertEquals(0, bridge.uiInteractionCount.value)
    }

    private fun commandState() = ChatUiState(isStreaming = true, messages = listOf(
        Message(conversationId = "c", role = MessageRole.User, content = "run", createdAt = 1000),
        Message(conversationId = "c", role = MessageRole.Assistant, content = "Starting now", createdAt = 1100),
        Message(conversationId = "c", role = MessageRole.Tool, content = "run_command\nsleep 30", status = MessageStatus.Streaming, createdAt = 1200)))

    private fun command() = CommandSnapshot("cmd", "sleep 30", CommandEnvironment.Linux, "/workspace", createdAt = 1300)

    @Test fun silentCommandUsesItsActualStartTimeInsteadOfOldAssistantText() {
        val progress = FloatingAssistantState.from(commandState(), listOf(command())).progress!!
        assertEquals(FloatingTaskPhase.RunningCommand, progress.phase)
        assertEquals(1300L, progress.startedAt)
        assertEquals(progress, FloatingAssistantState.from(commandState(), listOf(command().copy(output = "new output"))).progress)
    }

    @Test fun oldAndExitedCommandsDoNotLookLikeAnActiveCommand() {
        assertEquals(FloatingTaskPhase.PreparingCommand,
            FloatingAssistantState.from(commandState(), listOf(command().copy(createdAt = 900))).progress!!.phase)
        val finishedTool = commandState().copy(messages = commandState().messages.map {
            if (it.role == MessageRole.Tool) it.copy(status = MessageStatus.Complete) else it
        })
        assertEquals(FloatingTaskPhase.Thinking,
            FloatingAssistantState.from(finishedTool, listOf(command().copy(status = CommandStatus.Exited))).progress!!.phase)
    }

    @Test fun approvalAndStopTakePriorityOverAStaleRunningTool() {
        val approval = commandState().copy(pendingDeviceActionConfirmation = DeviceActionConfirmationUi("run_command", "Approve", "Details"))
        assertEquals(FloatingTaskPhase.WaitingForUser, FloatingAssistantState.from(approval, listOf(command())).progress!!.phase)
        val stopped = commandState().copy(isStreaming = false, messages = commandState().messages +
            Message(conversationId = "c", role = MessageRole.Assistant, content = "Stopped", status = MessageStatus.Stopped))
        val result = FloatingAssistantState.from(stopped, listOf(command()))
        assertEquals(FloatingTaskPhase.Stopped, result.progress!!.phase)
        assertEquals(null, result.progress.startedAt)
        assertEquals(null, result.activeToolName)
    }

    @Test fun completedAnswerClearsStaleInterruptionButPreservesRealPauses() {
        val state = ChatUiState(taskRunId = "run", taskRunState = "Completed", interruptedTask = true,
            messages = listOf(Message(conversationId = "c", role = MessageRole.Assistant,
                content = "Done", status = MessageStatus.Complete)))
        assertEquals(FloatingTaskPhase.Finished, FloatingAssistantState.from(state).progress!!.phase)
        for (paused in listOf(state.copy(taskRunState = "Paused"), state.copy(deviceTaskPaused = true),
            state.copy(taskBudgetPaused = true))) {
            assertEquals(FloatingTaskPhase.Paused, FloatingAssistantState.from(paused).progress!!.phase)
        }
    }

    @Test fun aRecoveredToolFailureDoesNotMarkTheFinalTurnAsFailed() {
        val messages = commandState().messages + listOf(
            Message(conversationId = "c", role = MessageRole.Tool, content = "expected error", status = MessageStatus.Failed),
            Message(conversationId = "c", role = MessageRole.Assistant, content = "Recovered", status = MessageStatus.Complete))
        assertEquals(FloatingTaskPhase.Finished, FloatingAssistantState.from(ChatUiState(messages = messages)).progress!!.phase)
    }

    @Test fun aNewTurnDoesNotShowThePreviousAnswerOrFinishedToolAsActive() {
        val state = ChatUiState(isStreaming = true, messages = listOf(
            Message(conversationId = "c", role = MessageRole.Tool, content = "observe_screen"),
            Message(conversationId = "c", role = MessageRole.Assistant, content = "Previous answer"),
            Message(conversationId = "c", role = MessageRole.User, content = "New task"),
            Message(conversationId = "c", role = MessageRole.Assistant, content = "", status = MessageStatus.Streaming)))
        val output = FloatingAssistantState.from(state)
        assertEquals("", output.assistantText)
        assertEquals(null, output.activeToolName)
    }

    @Test
    fun mapsTheActiveConversationAndLatestAssistantSegment() {
        val conversation = Conversation(
            id = "conversation-1",
            providerId = "provider-1",
            modelName = "deepseek-chat",
            assistantName = "Anny"
        )
        val state = ChatUiState(
            currentConversation = conversation,
            messages = listOf(
                Message(
                    id = "user-1",
                    conversationId = conversation.id,
                    role = MessageRole.User,
                    content = "刷会儿抖音"
                ),
                Message(
                    id = "assistant-1",
                    conversationId = conversation.id,
                    role = MessageRole.Assistant,
                    content = "我先看看你最近在刷什么。"
                ),
                Message(
                    id = "tool-1",
                    conversationId = conversation.id,
                    role = MessageRole.Tool,
                    content = "observe_screen",
                    status = MessageStatus.Streaming
                )
            ),
            isStreaming = true
        )

        val overlay = FloatingAssistantState.from(state)

        assertEquals("Anny", overlay.assistantName)
        assertEquals("deepseek-chat", overlay.modelName)
        assertEquals("我先看看你最近在刷什么。", overlay.assistantText)
        assertEquals("observe_screen", overlay.activeToolName)
        assertTrue(overlay.isStreaming)
        assertTrue(overlay.canChat)
    }

    @Test
    fun emitsSendAndStopCommands() = runTest {
        val bridge = FloatingAssistantBridge()
        val send = async(start = CoroutineStart.UNDISPATCHED) { bridge.commands.first() }
        bridge.send("继续看看")
        assertEquals(FloatingAssistantCommand.Send("继续看看"), send.await())

        val stop = async(start = CoroutineStart.UNDISPATCHED) { bridge.commands.first() }
        bridge.stop()
        assertEquals(FloatingAssistantCommand.Stop, stop.await())

    }

    @Test
    fun overlappingDeviceActionsKeepControlsYieldingUntilBothHaveFinishedOrCancelled() = runTest {
        val bridge = FloatingAssistantBridge()
        val firstGate = CompletableDeferred<Unit>()
        val secondGate = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            bridge.withExternalUiAction { firstGate.await() }
        }
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            bridge.withExternalUiAction { secondGate.await() }
        }
        assertEquals(2, bridge.uiInteractionCount.value)
        bridge.publish(FloatingAssistantState(assistantText = "Still reporting progress", isStreaming = true))
        assertEquals("Still reporting progress", bridge.state.value.assistantText)
        firstGate.complete(Unit)
        first.await()
        assertEquals(1, bridge.uiInteractionCount.value)
        second.cancelAndJoin()
        assertEquals(0, bridge.uiInteractionCount.value)
    }

    @Test
    fun aFailedDeviceActionRestoresControls() = runTest {
        val bridge = FloatingAssistantBridge()
        val result = runCatching {
            bridge.withExternalUiAction {
                assertEquals(1, bridge.uiInteractionCount.value)
                error("Device disconnected")
            }
        }
        assertTrue(result.isFailure)
        assertEquals(0, bridge.uiInteractionCount.value)
    }

    @Test fun displayCaptureVisibilityIsRestoredAfterCancellation() = runTest {
        val bridge = FloatingAssistantBridge()
        val gate = CompletableDeferred<Unit>()
        val job = async(start = CoroutineStart.UNDISPATCHED) { bridge.withDisplayCapture { gate.await() } }
        assertEquals(1, bridge.displayCaptureCount.value)
        job.cancelAndJoin()
        assertEquals(0, bridge.displayCaptureCount.value)
        assertEquals(0, bridge.screenCaptureCount.value)
    }

    @Test fun externalPanelYieldHandlerReceivesConversationAndAllowsUnsetNoop() = runTest {
        val bridge = FloatingAssistantBridge()
        bridge.ensureExternalPanelYielded("conv-unset")
        val seen = mutableListOf<String>()
        bridge.setExternalPanelYieldHandler { seen += it }
        bridge.ensureExternalPanelYielded("conv-1")
        bridge.setExternalPanelYieldHandler(null)
        bridge.ensureExternalPanelYielded("conv-2")
        assertEquals(listOf("conv-1"), seen)
    }

    @Test fun runningToolStepPropagatesSemanticStatusDetailToFloatingProgress() {
        val state = ChatUiState(
            currentConversation = Conversation(id = "c", providerId = "p", modelName = "m"),
            isStreaming = true,
            messages = listOf(
                Message(conversationId = "c", role = MessageRole.User, content = "写入待办"),
                Message(
                    conversationId = "c",
                    role = MessageRole.Assistant,
                    content = "",
                    status = MessageStatus.Streaming,
                    blocks = listOf(
                        MessageBlock.ToolStep(
                            id = "s1",
                            callId = "call-1",
                            toolName = "open_app",
                            summary = "正在打开「原子笔记」…",
                            status = ToolStepStatus.Running,
                            startedAt = 1_500L
                        )
                    )
                )
            )
        )
        val overlay = FloatingAssistantState.from(state)
        assertEquals("open_app", overlay.activeToolName)
        assertEquals(FloatingTaskPhase.UsingTool, overlay.progress?.phase)
        assertEquals("正在打开「原子笔记」…", overlay.progress?.statusDetail)
        assertEquals(1_500L, overlay.progress?.startedAt)
    }
}
