package com.flowchat.app.presentation.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageListScrollTest {
    @Test
    fun jumpButtonShrinkingViewportWithoutImeDoesNotSnapToReplyTop() {
        val longReply = VisibleMessageLayout(index = 3, offset = -1200, size = 2800)
        assertNull(
            resolveKeyboardShrinkSnapIndex(
                followLatest = false,
                isScrollInProgress = false,
                previousHeight = 1800,
                newHeight = 1650,
                previousImeBottom = 0,
                currentImeBottom = 0,
                visibleMessages = listOf(longReply)
            )
        )
        assertNull(
            resolveKeyboardShrinkSnapIndex(
                followLatest = false,
                isScrollInProgress = true,
                previousHeight = 1800,
                newHeight = 1650,
                previousImeBottom = 0,
                currentImeBottom = 600,
                visibleMessages = listOf(longReply)
            )
        )
    }

    @Test
    fun longReplyTallerThanShrunkViewportNeverJumpsToTopWhenImeOpens() {
        val longReply = VisibleMessageLayout(index = 3, offset = -900, size = 2400)
        assertNull(
            resolveKeyboardShrinkSnapIndex(
                followLatest = false,
                isScrollInProgress = false,
                previousHeight = 1800,
                newHeight = 1000,
                previousImeBottom = 0,
                currentImeBottom = 800,
                visibleMessages = listOf(longReply)
            )
        )
    }

    @Test
    fun imeShrinkingShortViewportSnapsOnlyToFittingMessage() {
        val clippedFirst = VisibleMessageLayout(index = 1, offset = -120, size = 300)
        val fittingSecond = VisibleMessageLayout(index = 2, offset = 200, size = 260)
        assertEquals(
            2,
            resolveKeyboardShrinkSnapIndex(
                followLatest = false,
                isScrollInProgress = false,
                previousHeight = 900,
                newHeight = 400,
                previousImeBottom = 0,
                currentImeBottom = 500,
                visibleMessages = listOf(clippedFirst, fittingSecond)
            )
        )

        val smallFirst = VisibleMessageLayout(index = 1, offset = -40, size = 300)
        val oversizedSecond = VisibleMessageLayout(index = 2, offset = 280, size = 420)
        assertEquals(
            1,
            resolveKeyboardShrinkSnapIndex(
                followLatest = false,
                isScrollInProgress = false,
                previousHeight = 900,
                newHeight = 350,
                previousImeBottom = 0,
                currentImeBottom = 550,
                visibleMessages = listOf(smallFirst, oversizedSecond)
            )
        )
    }
}
