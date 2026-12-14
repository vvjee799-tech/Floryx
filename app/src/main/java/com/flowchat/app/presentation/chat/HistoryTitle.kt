package com.flowchat.app.presentation.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class TitleReveal(val previous: String, val title: String)

@Composable
internal fun HistoryTitle(
    title: String,
    reveal: TitleReveal?,
    play: Boolean,
    onRevealed: () -> Unit,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    val ink = MaterialTheme.colorScheme.onSurface
    if (reveal == null) {
        Text(title, modifier, color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }

    val progress = remember(reveal) { Animatable(0f) }
    val consume by rememberUpdatedState(onRevealed)
    LaunchedEffect(reveal, play) {
        if (!play) return@LaunchedEffect
        try {
            progress.animateTo(1f, tween(960, easing = CubicBezierEasing(0.28f, 0.05f, 0.32f, 1f)))
        } finally {
            // Leaving the viewport mid-sweep should not replay it on the next scroll.
            consume()
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    val light = lerp(accent, Color.White, 0.54f)
    // Both masks use the wider label's bounds, so the same edge travels across both strings.
    val paint = remember { Paint() }
    val glowRadius = 18.dp
    val layer = Modifier.fillMaxWidth().drawWithContent {
        drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), paint) { this@drawWithContent.drawContent() }
    }
    Box(modifier.wrapContentWidth(Alignment.Start).width(IntrinsicSize.Max).drawBehind {
        val radius = glowRadius.toPx()
        val x = sweepX(size.width, radius, progress.value)
        val center = Offset(x, size.height / 2f)
        drawCircle(
            Brush.radialGradient(listOf(accent.copy(alpha = 0.19f), Color.Transparent), center, radius),
            radius, center
        )
    }) {
        Text(
            reveal.previous, color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = layer.clearAndSetSemantics {}.drawWithContent {
                drawContent()
                val x = sweepX(size.width, glowRadius.toPx(), progress.value)
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), x, x + 9.dp.toPx()),
                    blendMode = BlendMode.DstIn
                )
            }
        )
        Text(
            title, color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = layer.drawWithContent {
                drawContent()
                val radius = glowRadius.toPx()
                val x = sweepX(size.width, radius, progress.value)
                drawRect(
                    Brush.horizontalGradient(
                        0f to ink, 0.46f to accent, 0.76f to light, 1f to light.copy(alpha = 0f),
                        startX = x - 2f * radius, endX = x + 4.dp.toPx()
                    ),
                    blendMode = BlendMode.SrcIn
                )
            }
        )
    }
}

private fun sweepX(width: Float, radius: Float, progress: Float) =
    (width + 3f * radius) * progress - radius
