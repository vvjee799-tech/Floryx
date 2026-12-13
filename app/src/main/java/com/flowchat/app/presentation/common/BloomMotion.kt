package com.flowchat.app.presentation.common

import android.animation.ValueAnimator
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flowchat.app.domain.model.MessageStatus
import kotlin.math.PI
import kotlin.math.sin

internal const val BloomPetalCount = 6

internal data class BloomPalette(
    val pink: Color,
    val apricot: Color,
    val center: Color,
    val pollen: Color
)

private val LightBloomPalette = BloomPalette(
    pink = Color(0xFFE8BCAC),
    apricot = Color(0xFFF0D5BF),
    center = Color(0xFFB97955),
    pollen = Color(0xFFF9F7F2)
)

private val DarkBloomPalette = BloomPalette(
    pink = Color(0xFFC58F7C),
    apricot = Color(0xFFD9B497),
    center = Color(0xFFBC8967),
    pollen = Color(0xFFF1DFC8)
)

@Composable
internal fun bloomPalette(): BloomPalette =
    if (MaterialTheme.colorScheme.background.luminance() <= 0.5f) DarkBloomPalette else LightBloomPalette

/** Same six-petal contour as [com.flowchat.app.presentation.BloomSplashContent]. */
internal fun createBloomPetalPath(): Path = Path().apply {
    moveTo(0f, 0f)
    cubicTo(-30f, -13f, -48f, -56f, -31f, -82f)
    cubicTo(-21f, -99f, -3f, -104f, 9f, -91f)
    cubicTo(34f, -65f, 27f, -25f, 0f, 0f)
    close()
}

/** Waiting placeholder before the first token arrives: staggered 6-petal breathing bloom. */
@Composable
internal fun BloomWaitingFlower(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp
) {
    val palette = bloomPalette()
    val petal = remember { createBloomPetalPath() }
    val transition = rememberInfiniteTransition(label = "bloomWaiting")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bloomWaitingPhase"
    )

    Canvas(modifier = modifier.size(size)) {
        val seedWave = 0.5f + 0.5f * sin(phase * 2f * PI.toFloat())
        translate(center.x, center.y) {
            scale(this@Canvas.size.minDimension / 224f, pivot = Offset.Zero) {
                repeat(BloomPetalCount) { index ->
                    val localPhase = (phase - index * 0.10f + 1f) % 1f
                    val wave = 0.5f - 0.5f * kotlin.math.cos(localPhase * 2f * PI.toFloat())
                    val petalScale = 0.84f + 0.19f * wave
                    val petalAlpha = 0.36f + 0.64f * wave
                    rotate(-8f + index * 60f, pivot = Offset.Zero) {
                        scale(petalScale, pivot = Offset.Zero) {
                            drawPath(
                                path = petal,
                                color = if (index % 2 == 0) palette.pink else palette.apricot,
                                alpha = petalAlpha
                            )
                        }
                    }
                }
                scale(0.92f + 0.16f * seedWave, pivot = Offset.Zero) {
                    drawCircle(
                        color = palette.center,
                        radius = 20f,
                        center = Offset.Zero,
                        alpha = 0.82f + 0.18f * seedWave
                    )
                    val pollenAlpha = 0.82f
                    drawCircle(palette.pollen, 2.2f, Offset(-6f, -5f), alpha = pollenAlpha)
                    drawCircle(palette.pollen, 2.2f, Offset(6f, -7f), alpha = pollenAlpha)
                    drawCircle(palette.pollen, 2.2f, Offset(2f, 5f), alpha = pollenAlpha)
                }
            }
        }
    }
}

/** Active thinking indicator: slowly rotating, softly breathing bloom mark. */
@Composable
internal fun BloomSpinnerFlower(
    modifier: Modifier = Modifier,
    size: Dp = 17.dp
) {
    val palette = bloomPalette()
    val petal = remember { createBloomPetalPath() }
    val transition = rememberInfiniteTransition(label = "bloomSpinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bloomSpinnerAngle"
    )
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bloomSpinnerBreath"
    )

    Canvas(modifier = modifier.size(size)) {
        translate(center.x, center.y) {
            scale(this@Canvas.size.minDimension / 224f, pivot = Offset.Zero) {
                rotate(angle, pivot = Offset.Zero) {
                    repeat(BloomPetalCount) { index ->
                        val offsetBreath = if (index % 2 == 0) breath else 1f - breath
                        val petalScale = 0.86f + 0.16f * offsetBreath
                        val petalAlpha = 0.48f + 0.48f * offsetBreath
                        rotate(-8f + index * 60f, pivot = Offset.Zero) {
                            scale(petalScale, pivot = Offset.Zero) {
                                drawPath(
                                    path = petal,
                                    color = if (index % 2 == 0) palette.pink else palette.apricot,
                                    alpha = petalAlpha
                                )
                            }
                        }
                    }
                }
                drawCircle(color = palette.center, radius = 20f, center = Offset.Zero)
                drawCircle(palette.pollen, 2.2f, Offset(-6f, -5f), alpha = 0.85f)
                drawCircle(palette.pollen, 2.2f, Offset(6f, -7f), alpha = 0.85f)
                drawCircle(palette.pollen, 2.2f, Offset(2f, 5f), alpha = 0.85f)
            }
        }
    }
}

/** The resting flower stays still when an old turn scrolls back into view. */
@Composable
internal fun BloomSettledMark(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    stopped: Boolean = false
) {
    if (stopped) {
        Icon(Icons.Outlined.PauseCircleOutline, null, modifier.size(size), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val petal = remember { createBloomPetalPath() }
    val ink = MaterialTheme.colorScheme.tertiary
    Canvas(modifier.size(size)) {
        translate(center.x, center.y) {
            scale(this@Canvas.size.minDimension / 224f, pivot = Offset.Zero) {
                repeat(BloomPetalCount) { index ->
                    rotate(-8f + index * 60f, pivot = Offset.Zero) {
                        drawPath(petal, ink, alpha = if (index % 2 == 0) 0.85f else 0.6f)
                    }
                }
                drawCircle(ink, 18f, Offset.Zero)
            }
        }
    }
}

/** Motion belongs to the active action. History and reduced-motion mode use the same still glyph. */
@Composable
internal fun BloomToolStatusIndicator(
    toolName: String,
    status: MessageStatus,
    accentColor: Color,
    modifier: Modifier = Modifier,
    live: Boolean = true
) {
    val symbol = remember(toolName) { toolSymbol(toolName) }
    val colors = MaterialTheme.colorScheme
    val running = live && status == MessageStatus.Streaming
    val ink = if (!live && status == MessageStatus.Streaming) colors.onSurfaceVariant else accentColor
    val tint by animateColorAsState(ink, tween(180), label = "toolInk")
    val surface by animateColorAsState(
        when {
            running -> colors.primaryContainer
            status == MessageStatus.Failed -> colors.errorContainer
            else -> Color.Transparent
        },
        tween(180), label = "toolPaper"
    )
    Box(modifier.size(26.dp).background(surface, CircleShape), contentAlignment = Alignment.Center) {
        if (running && ValueAnimator.areAnimatorsEnabled()) {
            val phase = key(symbol) {
                rememberInfiniteTransition(label = "toolMotion").animateFloat(
                    initialValue = 0f, targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(1700, easing = LinearEasing)),
                    label = "toolPhase"
                )
            }
            Crossfade(targetState = symbol, animationSpec = tween(140), label = "toolChange") { glyph ->
                Icon(glyph.vector(), null, tint = tint, modifier = Modifier.size(20.dp).drawWithContent {
                    if (glyph == symbol) drawToolMotion(glyph.motion, phase.value, tint) else drawContent()
                })
            }
        } else {
            Icon(symbol.vector(), null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

/** Gentle terracotta breathing ring around the Stop action while streaming. */
@Composable
internal fun BloomSendStreamingRing(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val transition = rememberInfiniteTransition(label = "bloomSendRing")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bloomSendRingProgress"
    )
    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val baseRadius = (size.minDimension / 2f) - 2.dp.toPx()
            val radius = baseRadius * (0.94f + 0.10f * progress)
            val alpha = 0.55f - 0.43f * progress
            drawCircle(
                color = color.copy(alpha = alpha),
                radius = radius,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}
