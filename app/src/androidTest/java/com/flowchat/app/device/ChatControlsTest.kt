package com.flowchat.app.device

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.flowchat.app.R
import com.flowchat.app.domain.model.Conversation
import com.flowchat.app.domain.model.ConversationPreset
import com.flowchat.app.domain.model.ThinkingEffort
import com.flowchat.app.presentation.chat.ConversationHistory
import com.flowchat.app.presentation.chat.ConversationPresetBar
import com.flowchat.app.presentation.chat.ThinkingSlider
import com.flowchat.app.ui.theme.FlowChatTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatControlsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun runningIndicatorFollowsTheBackgroundConversation() {
        val active = Conversation(id = "a", providerId = "test", modelName = "test")
        val running = mutableStateOf(setOf("b"))
        compose.setContent {
            FlowChatTheme {
                ConversationHistory(listOf(active, active.copy(id = "b")), "a", {}, { _, _ -> },
                    { _, _ -> }, { _, _ -> }, {}, {}, runningIds = running.value)
            }
        }
        val indicator = hasContentDescription(compose.activity.getString(R.string.terminal_running))
        compose.onNode(indicator and hasAnyAncestor(hasTestTag("history-row-b")), useUnmergedTree = true).assertExists()
        compose.runOnIdle { running.value = emptySet() }
        compose.onNode(indicator, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun draggingIntoDefaultSelectsPreset() {
        val preset = ConversationPreset(id = "p", name = "Travel")
        var result: String? = null
        compose.setContent {
            FlowChatTheme {
                ConversationPresetBar(listOf(preset), null, false, {}, {}, {}, { result = it }, {}, { _, _ -> })
            }
        }
        val item = compose.onNodeWithTag("conversation_preset_p")
        val target = compose.onNodeWithTag("conversation_preset_default")
        val distance = item.fetchSemanticsNode().boundsInRoot.center.x - target.fetchSemanticsNode().boundsInRoot.center.x
        item.performTouchInput { swipe(center, center - Offset(distance * 0.65f, 0f), 500) }
        compose.runOnIdle { assertEquals("p", result) }
    }

    @Test fun draggingSliderCommitsOnRelease() {
        val changes = mutableListOf<ThinkingEffort>()
        compose.setContent { FlowChatTheme { ThinkingSlider(ThinkingEffort.Low, true) { changes += it } } }
        compose.onNodeWithTag("thinking-slider").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(listOf(ThinkingEffort.Max), changes) }
    }

    private fun thumbX() = compose.onNodeWithTag("thinking-slider-thumb", useUnmergedTree = true)
        .fetchSemanticsNode().boundsInRoot.center.x

    @Test fun labelAndTrackTapsMoveThroughIntermediatePositions() {
        compose.mainClock.autoAdvance = false
        val effort = mutableStateOf(ThinkingEffort.Low)
        compose.setContent { FlowChatTheme { ThinkingSlider(effort.value, true) { effort.value = it } } }
        val start = thumbX()
        compose.onNodeWithText(compose.activity.getString(R.string.thinking_effort_max)).performClick()
        compose.mainClock.advanceTimeBy(96)
        val middle = thumbX()
        compose.mainClock.advanceTimeBy(240)
        val end = thumbX()
        assertTrue("Label tap: $start, $middle, $end", start < middle && middle < end)
        val slider = compose.onNodeWithTag("thinking-slider")
        slider.performTouchInput { click(Offset(width * 0.04f, center.y)) }
        compose.mainClock.advanceTimeBy(96)
        val returning = thumbX()
        assertTrue("Track tap: $returning", start < returning && returning < end)
        compose.mainClock.advanceTimeBy(240)
        assertEquals(start, thumbX(), 1f)
        assertEquals(ThinkingEffort.Low, effort.value)
        assertEquals(2, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].steps)
    }

    @Test fun thumbFollowsFingerBetweenLevelsThenSettlesWithoutExtraCommits() {
        compose.mainClock.autoAdvance = false
        val changes = mutableListOf<ThinkingEffort>()
        compose.setContent { FlowChatTheme { ThinkingSlider(ThinkingEffort.Low, true) { changes += it } } }
        val slider = compose.onNodeWithTag("thinking-slider")
        val bounds = slider.fetchSemanticsNode().boundsInRoot
        val start = thumbX()
        val span = (bounds.center.x - start) * 2f
        slider.performTouchInput {
            down(Offset(start - bounds.left, center.y))
            moveTo(Offset(width * 0.25f, center.y))
            moveTo(Offset(width * 0.46f, center.y))
        }
        compose.mainClock.advanceTimeBy(48)
        val dragged = thumbX()
        assertTrue("Drag: $dragged", (dragged - start) / span in 0.40f..0.49f)
        assertTrue(changes.isEmpty())
        slider.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(96)
        val settling = thumbX()
        compose.mainClock.advanceTimeBy(240)
        val settled = thumbX()
        assertTrue("Release: $dragged, $settling, $settled", settled < settling && settling < dragged)
        assertEquals(start + span / 3f, settled, 1f)
        assertEquals(listOf(ThinkingEffort.Medium), changes)
    }
}
