package com.flowchat.app.device

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.flowchat.app.R
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.presentation.chat.MessageBubble
import com.flowchat.app.presentation.chat.ReasoningBubble
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReasoningBubbleInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val message = Message(
        conversationId = "reasoning-bubble-fixture",
        role = MessageRole.Assistant,
        content = "Answer",
        reasoningContent = "Visible reasoning details",
        reasoningDurationMillis = 2_000L
    )

    private fun renderBubble() {
        compose.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)
            ) {
                FlowChatTheme(AppAppearance.Light) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center
                    ) {
                        ReasoningBubble(message, maxWidth = 280.dp)
                    }
                }
            }
        }
    }

    private fun header() = compose.onNode(
        hasText(compose.activity.getString(R.string.thinking_done, 2L)) and hasClickAction()
    )

    private fun assertHeaderAction(labelRes: Int) {
        val semantics = header().fetchSemanticsNode().config
        assertEquals(Role.Button, semantics.getOrNull(SemanticsProperties.Role))
        assertEquals(compose.activity.getString(labelRes), semantics.getOrNull(SemanticsActions.OnClick)?.label)
    }

    @Test fun userMessageExposesLongPressAndOpensActionsOnTouch() {
        val userMessage = Message(
            conversationId = "message-bubble-fixture",
            role = MessageRole.User,
            content = "Long press this message"
        )
        compose.setContent {
            FlowChatTheme(AppAppearance.Light) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    MessageBubble(userMessage, null, null, showAvatars = false, reasoning = null)
                }
            }
        }

        val body = compose.onNodeWithText(userMessage.content).assertIsDisplayed()
        val semantics = body.fetchSemanticsNode().config
        assertTrue(semantics.isMergingSemanticsOfDescendants)
        assertEquals(
            compose.activity.getString(R.string.message_actions),
            semantics.getOrNull(SemanticsActions.OnLongClick)?.label
        )
        assertNull(semantics.getOrNull(SemanticsActions.OnClick))

        body.performTouchInput { longClick() }
        compose.onNodeWithText(compose.activity.getString(R.string.copy_message)).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.select_text)).assertIsDisplayed()
    }

    @Test fun titleEdgeAndEmptyHeaderSpaceToggleWhileBodyTapKeepsDetailsOpen() {
        renderBubble()
        val body = compose.onNodeWithText(message.reasoningContent)
        body.assertDoesNotExist()
        assertHeaderAction(R.string.thinking_expand)
        val minimumTouchHeight = with(compose.density) { 48.dp.roundToPx() }
        assertTrue(header().fetchSemanticsNode().boundsInRoot.height >= minimumTouchHeight)

        header().performTouchInput { click(Offset(3f, center.y)) }
        body.assertIsDisplayed()
        assertHeaderAction(R.string.thinking_collapse)

        body.performTouchInput { click(center) }
        body.assertIsDisplayed()

        header().performTouchInput { click(Offset(center.x * 1.5f, center.y)) }
        body.assertDoesNotExist()
        assertHeaderAction(R.string.thinking_expand)

        header().performTouchInput { click(Offset(center.x * 1.5f, center.y)) }
        body.assertIsDisplayed()
    }

    @Test fun holdingTheTitleEdgeChangesOnlyArrowPixels() {
        renderBubble()
        val header = header()
        val idle = header.captureToImage().toPixelMap()

        header.performTouchInput { down(Offset(3f, center.y)) }
        val pressed = try {
            header.captureToImage().toPixelMap()
        } finally {
            header.performTouchInput { cancel() }
        }

        assertEquals(idle.width, pressed.width)
        assertEquals(idle.height, pressed.height)
        val arrowSize = with(compose.density) { 18.dp.roundToPx() }
        val arrowLeft = idle.width - arrowSize
        val arrowTop = (idle.height - arrowSize) / 2
        var changedPixels = 0
        for (y in 0 until idle.height) {
            for (x in 0 until idle.width) {
                val before = idle[x, y]
                val after = pressed[x, y]
                val channelChange = maxOf(
                    abs(before.red - after.red),
                    abs(before.green - after.green),
                    abs(before.blue - after.blue)
                )
                if (channelChange <= 0.03f) continue
                assertTrue(
                    "Press feedback reached a pixel outside the arrow at ($x, $y)",
                    x >= arrowLeft - 1 && y in (arrowTop - 1)..(arrowTop + arrowSize)
                )
                changedPixels++
            }
        }
        assertTrue("Press feedback must visibly change the arrow", changedPixels > 0)
    }
}
