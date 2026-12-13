package com.flowchat.app.presentation.chat

import android.icu.text.BreakIterator
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

// Advance by elapsed time, not the number of network events or display frames.
// A short queue absorbs bursty deltas. A large backlog catches up within a fraction of a second.
internal fun advanceStream(position: Float, target: Int, millis: Float): Float {
    val pending = target - position
    if (pending <= 0) return target.toFloat()
    val dt = millis.coerceIn(0f, 64f)
    val step = max(0.068f * dt, pending * (1f - exp(-dt / 180f)))
    return min(target.toFloat(), position + step)
}

@Stable
internal class StreamReveal {
    var end by mutableFloatStateOf(0f)
        private set
    var solid by mutableFloatStateOf(0f)
        private set

    suspend fun follow(target: State<String>) {
        val scale = coroutineContext[MotionDurationScale]
        var previous = target.value
        snapshotFlow { target.value }.collect {
            var lastFrame = 0L
            while (true) {
                val text = target.value
                if (scale?.scaleFactor == 0f || (text !== previous && !text.startsWith(previous))) {
                    end = text.length.toFloat()
                    solid = end
                }
                previous = text
                if (solid >= text.length) break
                val frame = withFrameNanos { it }
                val elapsed = if (lastFrame == 0L) 16f else (frame - lastFrame) / 1_000_000f
                lastFrame = frame
                end = if (end == 0f) min(2f, text.length.toFloat()) else advanceStream(end, text.length, elapsed)
                solid = max(end - 12f, solid + (end - solid) * (1f - exp(-elapsed / 100f)))
                if (end >= text.length && end - solid < 0.15f) solid = end
            }
        }
    }
}

@Composable
internal fun rememberStreamReveal(source: String, animate: Boolean): StreamReveal? {
    if (!animate) return null
    val target = rememberUpdatedState(source)
    val reveal = remember { StreamReveal() }
    LaunchedEffect(reveal) { reveal.follow(target) }
    return reveal
}

// Only the current paragraph reads the moving edge. Completed paragraphs keep their original
// spans, selection and links. ICU boundaries keep emoji, combining marks and surrogate pairs intact.
@Composable
internal fun revealedText(
    text: AnnotatedString,
    reveal: StreamReveal?,
    start: Int,
    color: Color
): AnnotatedString {
    if (reveal == null || text.isEmpty()) return text
    val complete by remember(reveal, start, text.length) {
        derivedStateOf { reveal.solid >= start + text.length }
    }
    if (complete) return text
    val breaks = remember(text.text) { BreakIterator.getCharacterInstance().apply { setText(text.text) } }
    val edge = (reveal.end - start).coerceIn(0f, text.length.toFloat())
    val solid = reveal.solid - start
    val end = if (edge >= text.length) text.length else breaks.preceding(edge.toInt() + 1)
    if (end <= 0) return AnnotatedString("")
    return buildAnnotatedString {
        append(text, 0, end)
        var right = end
        while (right > solid && right > 0) {
            val left = breaks.preceding(right)
            val alpha = ((edge - left) / (edge - solid + 1f)).coerceIn(0.12f, 1f)
            addStyle(SpanStyle(color = color.copy(alpha = color.alpha * alpha)), left, right)
            right = left
        }
    }
}

internal fun followStep(distance: Float, elapsedMillis: Float): Float {
    if (distance <= 1f) return distance.coerceAtLeast(0f)
    return max(1f, distance * (1f - exp(-elapsedMillis.coerceIn(0f, 48f) / 68f)))
}

// One scroll mutation per growth spurt. Read the measured gap again on every frame, including
// changes from asynchronous Markdown layout, wrapping, and tool rows. User input cancels the
// child mutation without cancelling the observer.
private suspend fun ScrollableState.followGrowth(
    gap: () -> Float
) = coroutineScope {
    val scale = coroutineContext[MotionDurationScale]
    snapshotFlow { !isScrollInProgress && canScrollForward && gap() > 0f }.collect { needed ->
        if (needed) launch {
            scroll {
                var last = 0L
                while (canScrollForward) {
                    val now = withFrameNanos { it }
                    val remaining = gap()
                    if (remaining <= 0f) break
                    val dt = if (last == 0L) 16f else (now - last) / 1_000_000f
                    last = now
                    val amount = if (scale?.scaleFactor == 0f) remaining else followStep(remaining, dt)
                    if (scrollBy(amount) <= 0f) break
                }
            }
        }
    }
}

internal suspend fun LazyListState.followMessageBottom() = followGrowth {
    val info = layoutInfo
    val tail = info.visibleItemsInfo.lastOrNull() ?: return@followGrowth 0f
    // An accessibility scroll or a jump to history can bypass nested scroll entirely.
    if (tail.index < info.totalItemsCount - 3) return@followGrowth 0f
    val overflow = tail.offset + tail.size + info.afterContentPadding - info.viewportEndOffset
    // The 1dp end marker may still be below the viewport.
    val extra = if (tail.index < info.totalItemsCount - 1) info.mainAxisItemSpacing + 1 else 0
    (overflow + extra).coerceAtLeast(1).toFloat()
}

internal suspend fun ScrollState.followThinkingBottom() = followGrowth {
    if (maxValue == Int.MAX_VALUE) 0f else (maxValue - value).toFloat()
}
