package com.flowchat.app.presentation.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.flowchat.app.R
import com.flowchat.app.ui.theme.PaperWordmark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object FlowLayout {
    val Gutter = 24.dp
    val ContentWidth = 720.dp
    val TouchTarget = 48.dp
}

@Composable
internal fun Modifier.pressFade(interactionSource: InteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    return alpha(when {
        pressed -> 0.6f
        focused -> 0.8f
        else -> 1f
    })
}

@Composable
internal fun Modifier.roundedPress(interactionSource: InteractionSource, shape: Shape): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val color = MaterialTheme.colorScheme.onSurface
    val opacity = when {
        pressed -> 0.08f
        focused -> 0.06f
        else -> 0f
    }
    return clip(shape).drawWithContent {
        drawContent()
        if (opacity > 0f) drawRect(color.copy(alpha = opacity))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlowDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        DropdownMenuItem(
            text = text,
            onClick = onClick,
            modifier = modifier.padding(horizontal = 4.dp)
                .roundedPress(interactionSource, RoundedCornerShape(10.dp)),
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            enabled = enabled,
            interactionSource = interactionSource
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlowIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        IconButton(onClick, modifier, enabled, interactionSource = interactionSource) {
            Box(Modifier.pressFade(interactionSource), contentAlignment = Alignment.Center) {
                content()
            }
        }
    }
}

@Composable
internal fun flowWordmarkStyle() = PaperWordmark.copy(
    color = if (MaterialTheme.colorScheme.background.luminance() > .5f) Color.Black else Color.White,
    shadow = Shadow.None
)

@Composable
fun FlowWordmark(modifier: Modifier = Modifier) {
    Text(stringResource(R.string.app_name), style = flowWordmarkStyle(), maxLines = 1, modifier = modifier)
}

/** Decorative vector mark accompanying the app name. */
@Composable
fun FlowMark(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null, modifier = modifier.size(32.dp),
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.tertiary))
}

@Composable
fun FlowSheetHeader(title: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    FlowDialogSystemBars()
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        FlowIconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.close), Modifier.size(22.dp)) }
    }
}

/** Dialog windows otherwise inherit stale system-bar colors when the theme changes. */
@Composable
fun FlowDialogSystemBars() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window
        ?: (view as? DialogWindowProvider)?.window
    val light = MaterialTheme.colorScheme.surface.luminance() > .5f
    SideEffect {
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

@Composable
fun FlowSectionLabel(title: String, modifier: Modifier = Modifier) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 8.dp, bottom = 10.dp))
}

@Composable
fun FlowGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), content = content)
}

@Composable
fun FlowToggleRow(title: String, description: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null,
    squareMetallic: Boolean = false) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(
            modifier = modifier
                .sizeIn(minWidth = FlowLayout.TouchTarget, minHeight = FlowLayout.TouchTarget)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    interactionSource = interactionSource,
                    indication = null,
                    onValueChange = onCheckedChange
                )
                .semantics { contentDescription = title },
            contentAlignment = Alignment.CenterEnd
        ) {
            if (squareMetallic) {
                FlowSquareMetallicSwitch(checked, enabled = enabled, pressed = pressed)
            } else {
                FlowSwitch(checked, enabled = enabled, pressed = pressed)
            }
        }
    }
}

@Composable
fun FlowSwitch(checked: Boolean, enabled: Boolean = true, pressed: Boolean = false) {
    val trackW = 48f
    val trackH = 28f
    val pad = 3f
    val thumbSize = 22f
    val offLeft = pad
    val onLeft = trackW - pad - thumbSize
    val baseLeft = if (checked) onLeft else offLeft

    val leftAnim = remember { Animatable(baseLeft) }
    val rightAnim = remember { Animatable(baseLeft + thumbSize) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(checked, pressed, enabled) {
        if (!initialized) {
            leftAnim.snapTo(baseLeft)
            rightAnim.snapTo(baseLeft + thumbSize)
            initialized = true
            return@LaunchedEffect
        }
        if (pressed && enabled) {
            // Pre-stretch slightly toward the opposite side before launch.
            val stretch = thumbSize * 0.22f
            val preSpec = spring<Float>(dampingRatio = 0.85f, stiffness = 700f)
            if (!checked) {
                launch { leftAnim.animateTo(offLeft, preSpec) }
                launch { rightAnim.animateTo(offLeft + thumbSize + stretch, preSpec) }
            } else {
                launch { leftAnim.animateTo(onLeft - stretch, preSpec) }
                launch { rightAnim.animateTo(onLeft + thumbSize, preSpec) }
            }
            return@LaunchedEffect
        }

        val targetLeft = baseLeft
        val targetRight = baseLeft + thumbSize
        val currentCenter = (leftAnim.value + rightAnim.value) * 0.5f
        val targetCenter = targetLeft + thumbSize * 0.5f
        val leadSpec = spring<Float>(dampingRatio = 0.80f, stiffness = 640f)
        val trailSpec = spring<Float>(dampingRatio = 0.86f, stiffness = 235f)

        if (targetCenter >= currentCenter) {
            launch { rightAnim.animateTo(targetRight, leadSpec) }
            launch {
                delay(36)
                leftAnim.animateTo(targetLeft, trailSpec)
            }
        } else {
            launch { leftAnim.animateTo(targetLeft, leadSpec) }
            launch {
                delay(36)
                rightAnim.animateTo(targetRight, trailSpec)
            }
        }
    }

    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(180),
        label = "switchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surfaceContainerLowest,
        animationSpec = tween(160),
        label = "switchThumb"
    )

    Box(
        modifier = Modifier
            .size(width = trackW.dp, height = trackH.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val minEdge = pad.dp.toPx()
            val maxEdge = (trackW - pad).dp.toPx()
            val restThumbPx = thumbSize.dp.toPx()
            val maxThumbPx = restThumbPx * 1.48f

            val rawL = leftAnim.value.dp.toPx().coerceIn(minEdge, maxEdge)
            val rawR = rightAnim.value.dp.toPx().coerceIn(rawL, maxEdge)
            val clampedL: Float
            val clampedR: Float
            if (rawR - rawL > maxThumbPx) {
                if (checked) {
                    clampedR = rawR.coerceIn(minEdge + maxThumbPx, maxEdge)
                    clampedL = (clampedR - maxThumbPx).coerceAtLeast(minEdge)
                } else {
                    clampedL = rawL.coerceIn(minEdge, maxEdge - maxThumbPx)
                    clampedR = (clampedL + maxThumbPx).coerceAtMost(maxEdge)
                }
            } else {
                clampedL = rawL
                clampedR = rawR
            }

            val widthPx = (clampedR - clampedL).coerceAtLeast(restThumbPx * 0.90f)
            val stretchRatio = (widthPx / restThumbPx.coerceAtLeast(1f)).coerceAtLeast(1f)
            val scaleY = 1f - ((stretchRatio - 1f) * 0.10f).coerceAtMost(0.055f)
            val heightPx = restThumbPx * scaleY
            val topPx = (size.height - heightPx) * 0.5f

            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(clampedL, topPx),
                size = Size(widthPx, heightPx),
                cornerRadius = CornerRadius(heightPx * 0.5f, heightPx * 0.5f)
            )
        }
    }
}

@Composable
fun FlowSquareMetallicSwitch(checked: Boolean, enabled: Boolean = true, pressed: Boolean = false) {
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "squareSwitchProgress"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary
        else if (light) Color(0xFFE2DED3) else Color(0xFF35332B),
        animationSpec = tween(160),
        label = "squareSwitchTrack"
    )
    val trackBorderColor by animateColorAsState(
        targetValue = if (checked) {
            if (light) Color(0xFF8E3A1E) else Color(0xFFC46B4D)
        } else {
            if (light) Color(0xFFCFC9BC) else Color(0xFF4A463C)
        },
        animationSpec = tween(160),
        label = "squareSwitchTrackBorder"
    )

    val trackCorner = 5.dp
    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 28.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(trackCorner))
            .background(trackColor)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val borderPx = 1.dp.toPx()
            val trackRadius = trackCorner.toPx()
            // Recessed top channel shadow inside the track.
            drawLine(
                color = if (checked) {
                    if (light) Color(0x473A160A) else Color(0x59231914)
                } else {
                    if (light) Color(0x242C2924) else Color(0x73000000)
                },
                start = Offset(trackRadius * 0.7f, borderPx * 1.1f),
                end = Offset(size.width - trackRadius * 0.7f, borderPx * 1.1f),
                strokeWidth = 1.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawRoundRect(
                color = trackBorderColor,
                topLeft = Offset(borderPx * 0.5f, borderPx * 0.5f),
                size = Size(size.width - borderPx, size.height - borderPx),
                cornerRadius = CornerRadius(trackRadius, trackRadius),
                style = Stroke(width = borderPx)
            )

            val padPx = 3.dp.toPx()
            val thumbSizePx = 22.dp.toPx()
            val thumbRadius = 3.dp.toPx()
            val thumbLeft = padPx + (size.width - padPx * 2f - thumbSizePx) * progress
            val thumbTop = (size.height - thumbSizePx) * 0.5f
            val isPressed = pressed && enabled

            // Crisp contact shadow beneath the rigid metal slider.
            val shadowOffset = if (isPressed) 0.8.dp.toPx() else 1.4.dp.toPx()
            drawRoundRect(
                color = if (light) Color(0x362C2924) else Color(0x66000000),
                topLeft = Offset(thumbLeft, thumbTop + shadowOffset),
                size = Size(thumbSizePx, thumbSizePx),
                cornerRadius = CornerRadius(thumbRadius, thumbRadius)
            )

            val metalStops = if (light) {
                listOf(Color(0xFFFFFFFF), Color(0xFFF2EFEA), Color(0xFFDCD7CC), Color(0xFFEAE7DF), Color(0xFFC9C3B7))
            } else {
                listOf(Color(0xFFF4F0E8), Color(0xFFE1DCD1), Color(0xFFC6BFB2), Color(0xFFD6D0C4), Color(0xFFB3ACA0))
            }
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = metalStops,
                    start = Offset(thumbLeft, thumbTop),
                    end = Offset(thumbLeft + thumbSizePx * 0.9f, thumbTop + thumbSizePx)
                ),
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbSizePx, thumbSizePx),
                cornerRadius = CornerRadius(thumbRadius, thumbRadius)
            )
            if (isPressed) {
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.06f),
                    topLeft = Offset(thumbLeft, thumbTop),
                    size = Size(thumbSizePx, thumbSizePx),
                    cornerRadius = CornerRadius(thumbRadius, thumbRadius)
                )
            }

            // Metallic rim and top/bottom chamfered bevel.
            drawRoundRect(
                color = if (light) Color(0xFFBDB6A8) else Color(0xFF8C8578),
                topLeft = Offset(thumbLeft + borderPx * 0.5f, thumbTop + borderPx * 0.5f),
                size = Size(thumbSizePx - borderPx, thumbSizePx - borderPx),
                cornerRadius = CornerRadius(thumbRadius, thumbRadius),
                style = Stroke(width = borderPx)
            )
            drawLine(
                color = Color.White.copy(alpha = if (light) 0.92f else 0.72f),
                start = Offset(thumbLeft + thumbRadius, thumbTop + borderPx * 1.1f),
                end = Offset(thumbLeft + thumbSizePx - thumbRadius, thumbTop + borderPx * 1.1f),
                strokeWidth = 0.9.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = if (light) Color(0x57787164) else Color(0x6B23201A),
                start = Offset(thumbLeft + thumbRadius, thumbTop + thumbSizePx - borderPx * 1.1f),
                end = Offset(thumbLeft + thumbSizePx - thumbRadius, thumbTop + thumbSizePx - borderPx * 1.1f),
                strokeWidth = 0.9.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Twin centered vertical etched grip grooves.
            val centerX = thumbLeft + thumbSizePx * 0.5f
            val grooveOffset = 1.75.dp.toPx()
            val grooveTop = thumbTop + (thumbSizePx - 9.dp.toPx()) * 0.5f
            val grooveBottom = grooveTop + 9.dp.toPx()
            val grooveStroke = 1.dp.toPx()
            val grooveHighlightShift = 0.6.dp.toPx()
            val grooveDark = if (light) Color(0x61635E53) else Color(0x7A403B33)
            val grooveLight = Color.White.copy(alpha = if (light) 0.72f else 0.52f)
            listOf(centerX - grooveOffset, centerX + grooveOffset).forEach { gx ->
                drawLine(grooveDark, Offset(gx, grooveTop), Offset(gx, grooveBottom), strokeWidth = grooveStroke, cap = StrokeCap.Round)
                drawLine(grooveLight, Offset(gx + grooveHighlightShift, grooveTop), Offset(gx + grooveHighlightShift, grooveBottom), strokeWidth = 0.6.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
fun FlowEmptyState(icon: ImageVector, title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun flowFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    cursorColor = MaterialTheme.colorScheme.primary
)
