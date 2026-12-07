package com.flowchat.app.presentation.overlay

import android.graphics.Rect
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

class FloatingAssistantContractTest {
    @Test
    fun manifestDeclaresOverlayAndSpecialUseForegroundService() {
        val manifest = File("src/main/AndroidManifest.xml").readText()

        assertTrue(manifest.contains("android.permission.SYSTEM_ALERT_WINDOW"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_SPECIAL_USE"))
        assertTrue(manifest.contains(".presentation.overlay.FloatingAssistantService"))
        assertTrue(manifest.contains("android:foregroundServiceType=\"specialUse\""))
        assertTrue(manifest.contains("android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
        assertTrue(manifest.contains("android:launchMode=\"singleTask\""))
    }

    @Test
    fun floatingBallSettingOwnsFloatingAssistantLifecycle() {
        val screen = File("src/main/java/com/flowchat/app/presentation/chat/ChatScreen.kt").readText()
        val activity = File("src/main/java/com/flowchat/app/MainActivity.kt").readText()
        val manager = File(
            "src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantManager.kt"
        ).readText()

        assertTrue(screen.contains("appSettings.floatingBallEnabled"))
        assertTrue(manager.contains("settingsStore.state.value.floatingBallEnabled"))
        assertTrue(activity.contains("settings.floatingBallEnabled"))
        assertTrue(activity.contains("floatingAssistantManager.onAppForeground()"))
        assertTrue(activity.contains("floatingAssistantManager.onAppBackground()"))
    }

    @Test
    fun floatingBubbleSupportsFree2dDragWithoutVerticalLock() {
        val service = File(
            "src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantService.kt"
        ).readText()

        assertTrue(service.contains("Gravity.START"))
        assertTrue(service.contains("PositionXKey"))
        assertTrue(service.contains("PositionYKey"))
        assertTrue(service.contains("DraggableOverlayContainer"))
        assertFalse(service.contains("Orientation.Vertical"))
        assertFalse(service.contains("detectDragGestures"))
    }

    @Test
    fun expandedPanelLetsLongAssistantMessagesScroll() {
        val service = File(
            "src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantService.kt"
        ).readText()
        val panelStart = service.indexOf("internal fun ExpandedAssistantPanel(")
        val panelEnd = service.indexOf("private fun WatchingAssistantControls(", panelStart)
        val panel = service.substring(panelStart, panelEnd)

        assertTrue(panel.contains("val messageScrollState = rememberScrollState()"))
        assertTrue(panel.contains(".heightIn(min = 112.dp, max = 208.dp)"))
        assertTrue(panel.contains(".verticalScroll(messageScrollState)"))
        assertTrue(panel.contains("messageScrollState.scrollTo(messageScrollState.maxValue)"))
        assertFalse(panel.contains("messageScrollState.animateScrollTo(messageScrollState.maxValue)"))
        assertTrue(!panel.contains("maxLines = 2"))
    }

    @Test
    fun expandedPanelIsAReadableMinimalReplyComposerThatStaysOpenAfterSend() {
        val service = File(
            "src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantService.kt"
        ).readText()
        val panelStart = service.indexOf("internal fun ExpandedAssistantPanel(")
        val panelEnd = service.indexOf("private fun WatchingAssistantControls(", panelStart)
        val panel = service.substring(panelStart, panelEnd)
        val sendHandlerStart = service.indexOf("onSend = { text ->")
        val sendHandlerEnd = service.indexOf("},", sendHandlerStart)
        val sendHandler = service.substring(sendHandlerStart, sendHandlerEnd)

        assertTrue(panel.contains("screenWidthDp - 32"))
        assertTrue(panel.contains("coerceIn(1, 360)"))
        assertTrue(panel.contains(".shadow(4.dp, RoundedCornerShape(20.dp))"))
        assertTrue(panel.contains("color = MaterialTheme.colorScheme.surface,"))
        assertTrue(panel.contains("state.assistantText.ifBlank"))
        assertTrue(panel.contains("OverlayComposer("))
        assertFalse(panel.contains("AssistantAvatar("))
        assertFalse(panel.contains("state.assistantName"))
        assertFalse(panel.contains("overlayHeaderStatus(state)"))
        assertFalse(panel.contains("overlayLiveStatus(state)"))
        assertFalse(service.contains("Icons.Rounded.OpenInFull"))
        assertFalse(service.contains("onOpenFlowChat"))
        assertFalse(sendHandler.contains("updateExpanded(false)"))
    }

    @Test
    fun overlayCrossfadesWithoutAnimatingWindowSizeOrScale() {
        val service = File(
            "src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantService.kt"
        ).readText()
        val overlayStart = service.indexOf("private fun FloatingAssistantOverlay(")
        val overlayEnd = service.indexOf("private fun FloatingAssistantBubble(", overlayStart)
        val overlay = service.substring(overlayStart, overlayEnd)

        assertTrue(overlay.contains("Crossfade("))
        assertTrue(overlay.contains("animationSpec = tween(140, easing = FastOutSlowInEasing)"))
        assertFalse(overlay.contains("AnimatedContent("))
        assertFalse(overlay.contains("SizeTransform("))
        assertFalse(overlay.contains("scaleIn("))
        assertFalse(overlay.contains("scaleOut("))
    }

    @Test
    fun idleFloatingBubbleDoesNotRunAnInfiniteAnimation() {
        val service = File(
            "src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantService.kt"
        ).readText().replace("\r\n", "\n")
        val bubbleStart = service.indexOf("private fun FloatingAssistantBubble(")
        val bubbleEnd = service.indexOf("internal fun ExpandedAssistantPanel(", bubbleStart)
        val bubble = service.substring(bubbleStart, bubbleEnd)

        assertTrue(bubble.contains("if (orbState == FloatingOrbState.Streaming)"))
        assertTrue(bubble.contains("rememberInfiniteTransition(label = \"assistant-activity\")"))
        assertTrue(bubble.contains("streamingAngle = 0f"))
        assertTrue(bubble.contains("streamingBreath = 0f"))
        assertTrue(bubble.contains("Brush.sweepGradient("))
        assertTrue(bubble.contains("text = \"f\""))
        assertFalse(bubble.contains("size(width = 4.dp, height = 16.dp)"))
        assertTrue(service.contains("private const val FloatingOrbDiameterDp = 44"))
        assertTrue(service.contains("private const val FloatingCapsuleWidthDp = 52"))
        assertTrue(service.contains("private const val FloatingCapsuleHeightDp = 52"))
        assertTrue(service.contains("private val FloatingCapsuleShape = CircleShape"))
    }

    @Test
    fun collapsedDockedOrbFillsOverlayWindowWithoutIndependentComposeTrim() {
        val service = File(
            "src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantService.kt"
        ).readText().replace("\r\n", "\n")

        val overlayStart = service.indexOf("private fun FloatingAssistantOverlay(")
        val overlayEnd = service.indexOf("private fun FloatingAssistantBubble(", overlayStart)
        val overlay = service.substring(overlayStart, overlayEnd)
        assertFalse(overlay.contains("dockWindowTrimmed"))
        assertTrue(overlay.contains("modifier = if (expanded) Modifier else Modifier.fillMaxSize()"))

        val bubbleStart = service.indexOf("private fun FloatingAssistantBubble(")
        val bubbleEnd = service.indexOf("internal fun ExpandedAssistantPanel(", bubbleStart)
        val bubble = service.substring(bubbleStart, bubbleEnd)
        assertFalse(bubble.contains("dockWindowTrimmed"))
        assertTrue(bubble.contains("modifier = Modifier.fillMaxSize()"))
        assertTrue(bubble.contains("if (dockEdge == FloatingDockEdge.Left) Alignment.CenterStart else Alignment.CenterEnd"))

        val updateStart = service.indexOf("private fun updateOverlayWindows()")
        val updateEnd = service.indexOf("private fun passThroughAlpha()", updateStart)
        val updateBlock = service.substring(updateStart, updateEnd)
        assertTrue(updateBlock.contains("FrameLayout.LayoutParams.MATCH_PARENT"))
        assertTrue(updateBlock.contains("Gravity.END"))
        assertFalse(updateBlock.contains("FloatingDockedTabWidthDp"))

        assertFalse(service.contains("dockWindowTrimmed"))
        assertFalse(service.contains("dockTrimJob"))
        assertFalse(service.contains("swapDockedWindowGeometry"))

        val dockStart = service.indexOf("private fun enterIdleDock()")
        val dockEnd = service.indexOf("private fun wakeFromDock(", dockStart)
        val dockBlock = service.substring(dockStart, dockEnd)
        assertTrue(dockBlock.contains("animateAnchorX(fromX = anchorX, toX = flushX, durationMillis = FloatingDockMorphDurationMillis)"))
    }
}

@RunWith(RobolectricTestRunner::class)
class FloatingAssistantLayoutTest {
    @Test
    fun clampCapsulePositionAllowsFullScreenEdgesAndBottomRange() {
        val safeBounds = Rect(0, 80, 1080, 2280)
        val width = 96
        val height = 162

        assertEquals(0 to 80, clampCapsulePosition(-50, 10, width, height, safeBounds))
        assertEquals((1080 - width) to (2280 - height), clampCapsulePosition(1200, 2400, width, height, safeBounds))
        assertEquals(500 to 1900, clampCapsulePosition(500, 1900, width, height, safeBounds))
    }

    @Test
    fun computeExpandedOverlayPositionsKeepsPanelAndControlsInsideScreenBounds() {
        val safeBounds = Rect(0, 80, 1080, 2280)
        val capsuleWidth = 96
        val panelWidth = 984
        val panelHeight = 720
        val controlsWidth = 420
        val controlsHeight = 144
        val margin = 24

        val fromBottomRight = computeExpandedOverlayPositions(
            anchorX = safeBounds.right - capsuleWidth,
            anchorY = safeBounds.bottom - 162,
            capsuleWidth = capsuleWidth,
            panelWidth = panelWidth,
            panelHeight = panelHeight,
            controlsWidth = controlsWidth,
            controlsHeight = controlsHeight,
            passive = true,
            marginPx = margin,
            safeBounds = safeBounds
        )
        assertTrue(fromBottomRight.panelX >= safeBounds.left + margin)
        assertTrue(fromBottomRight.panelX + panelWidth <= safeBounds.right - margin)
        assertTrue(fromBottomRight.controlsY >= safeBounds.top)
        assertTrue(fromBottomRight.panelY == fromBottomRight.controlsY + controlsHeight)
        assertTrue(fromBottomRight.panelY + panelHeight <= safeBounds.bottom)

        val fromBottomLeft = computeExpandedOverlayPositions(
            anchorX = safeBounds.left,
            anchorY = safeBounds.bottom - 162,
            capsuleWidth = capsuleWidth,
            panelWidth = panelWidth,
            panelHeight = panelHeight,
            controlsWidth = controlsWidth,
            controlsHeight = controlsHeight,
            passive = false,
            marginPx = margin,
            safeBounds = safeBounds
        )
        assertEquals(safeBounds.left + margin, fromBottomLeft.panelX)
        assertTrue(fromBottomLeft.panelY >= safeBounds.top)
        assertTrue(fromBottomLeft.panelY + panelHeight <= safeBounds.bottom)
    }

    @Test
    fun snapCapsuleToEdgeSnapsToNearestLeftOrRightEdgeWithBreathingMargin() {
        val safeBounds = Rect(20, 80, 1080, 2280)
        val width = 156
        val height = 156
        val edgeMargin = 12

        val leftSnap = snapCapsuleToEdge(
            x = 240,
            y = 10,
            width = width,
            height = height,
            safeBounds = safeBounds,
            edgeMarginPx = edgeMargin
        )
        assertEquals(FloatingDockEdge.Left, leftSnap.edge)
        assertEquals(safeBounds.left + edgeMargin, leftSnap.x)
        assertEquals(safeBounds.top, leftSnap.y)

        val rightSnap = snapCapsuleToEdge(
            x = 540,
            y = 2500,
            width = width,
            height = height,
            safeBounds = safeBounds,
            edgeMarginPx = edgeMargin
        )
        assertEquals(FloatingDockEdge.Right, rightSnap.edge)
        assertEquals(safeBounds.right - width - edgeMargin, rightSnap.x)
        assertEquals(safeBounds.bottom - height, rightSnap.y)
    }

    @Test
    fun flushEdgeXAlignsDockedTabDirectlyAgainstScreenEdges() {
        val safeBounds = Rect(16, 80, 1064, 2280)
        val dockedWidth = 72
        assertEquals(16, flushEdgeX(FloatingDockEdge.Left, dockedWidth, safeBounds))
        assertEquals(1064 - 72, flushEdgeX(FloatingDockEdge.Right, dockedWidth, safeBounds))
    }

    @Test
    fun canAutoDockOrbAllowsIdleAndDoneOnlyWhenCollapsedAndInactive() {
        assertTrue(canAutoDockOrb(FloatingOrbState.Idle, expanded = false, dragging = false, automationBusy = false))
        assertTrue(canAutoDockOrb(FloatingOrbState.Done, expanded = false, dragging = false, automationBusy = false))
        assertFalse(canAutoDockOrb(FloatingOrbState.Streaming, expanded = false, dragging = false, automationBusy = false))
        assertFalse(canAutoDockOrb(FloatingOrbState.Error, expanded = false, dragging = false, automationBusy = false))
        assertFalse(canAutoDockOrb(FloatingOrbState.Idle, expanded = true, dragging = false, automationBusy = false))
        assertFalse(canAutoDockOrb(FloatingOrbState.Idle, expanded = false, dragging = true, automationBusy = false))
        assertFalse(canAutoDockOrb(FloatingOrbState.Idle, expanded = false, dragging = false, automationBusy = true))
    }
}
