package com.flowchat.app.presentation.chat

import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.model.ToolStepStatus
import com.flowchat.app.presentation.common.ToolMotion
import com.flowchat.app.presentation.common.ToolSymbol
import com.flowchat.app.presentation.common.toolSymbol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskTimelineTest {
    @Test fun legacyAppLabelsAndUnknownToolsDoNotDriveIconSelection() {
        val legacy = Message(conversationId = "fixture", role = MessageRole.Tool, content = "open_app:日历\n详情")
        val step = legacy.resolvedBlocks().single() as MessageBlock.ToolStep
        assertEquals(ToolSymbol.OpenApp, toolSymbol(step.toolName))
        assertEquals(ToolSymbol.OpenApp, toolSymbol("open_app:Calendar"))
        assertEquals(ToolSymbol.Other, toolSymbol("unknown:open_app"))
        assertEquals(ToolSymbol.Other, toolSymbol(""))
    }

    @Test fun commonActionsUseRecognizableMotions() {
        assertEquals(ToolMotion.Scan, toolSymbol("observe_screen").motion)
        assertEquals(ToolMotion.Flip, toolSymbol("wait_for_screen").motion)
        assertEquals(ToolMotion.Scroll, toolSymbol("scroll_container").motion)
        assertEquals(ToolMotion.Drag, toolSymbol("swipe_screen").motion)
        assertEquals(ToolMotion.Type, toolSymbol("input_text").motion)
        assertEquals(ToolMotion.Cursor, toolSymbol("run_command").motion)
        listOf("tap_ui_target", "tap_ui_element", "tap_visual_target").forEach {
            assertEquals(ToolMotion.Tap, toolSymbol(it).motion)
        }
        assertEquals(ToolMotion.DoubleTap, toolSymbol("double_tap_ui_element").motion)
        assertNotEquals(toolSymbol("web_search"), toolSymbol("workspace_search"))
        assertNotEquals(toolSymbol("workspace_read"), toolSymbol("workspace_write"))
        assertEquals(ToolSymbol.Verify, toolSymbol("verify_task_effect"))
    }

    @Test fun onlyRealDurationsAreShown() {
        val step = MessageBlock.ToolStep("step", "call", "web_search", "Search",
            status = ToolStepStatus.Success, startedAt = 1_000L, finishedAt = 2_280L)
        assertEquals("1.3s", step.elapsedLabel())
        assertEquals("<0.1s", step.copy(finishedAt = 1_030L).elapsedLabel())
        assertEquals("1m 5s", step.copy(finishedAt = 66_000L).elapsedLabel())
        assertNull(step.copy(finishedAt = null).elapsedLabel())
        assertNull(step.copy(startedAt = 0L).elapsedLabel())
        assertNull(step.copy(finishedAt = 500L).elapsedLabel())
        assertNull(step.copy(status = ToolStepStatus.Running).elapsedLabel())
    }
}
