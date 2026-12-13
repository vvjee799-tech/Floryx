package com.flowchat.app.presentation.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import kotlin.math.roundToInt
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.flowchat.app.R
import com.flowchat.app.domain.model.ThinkingEffort
import com.flowchat.app.domain.provider.ThinkingSupport
import androidx.compose.ui.semantics.stateDescription
import com.flowchat.app.presentation.common.pressFade

/** Split control: tap the brain to toggle, or the level to inspect model options. */
@Composable
internal fun ThinkingModeControl(
    support: ThinkingSupport,
    enabled: Boolean,
    effort: ThinkingEffort,
    interactive: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onEffortChange: (ThinkingEffort) -> Unit
) {
    val effectiveEnabled = support.isEnabled(enabled)
    var menuExpanded by remember(support) { mutableStateOf(false) }
    LaunchedEffect(interactive) { if (!interactive) menuExpanded = false }
    val accent = if (effectiveEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(14.dp)
    val toggleDescription = stringResource(R.string.thinking_mode)
    val optionsDescription = stringResource(R.string.thinking_options)
    val toggleInteractionSource = remember { MutableInteractionSource() }
    val optionsInteractionSource = remember { MutableInteractionSource() }
    val toggleFeedback = Modifier.pressFade(toggleInteractionSource)
    val optionsFeedback = Modifier.pressFade(optionsInteractionSource)
    Box {
        Row(
            modifier = Modifier.height(IntrinsicSize.Min).heightIn(min = 48.dp).clip(shape),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.fillMaxHeight().testTag("thinking-toggle")
                    .toggleable(
                        value = effectiveEnabled, role = Role.Switch,
                        enabled = interactive && support.supported && support.canDisable,
                        interactionSource = toggleInteractionSource,
                        indication = null,
                        onValueChange = onEnabledChange
                    )
                    .semantics { contentDescription = toggleDescription }
                    .padding(start = 4.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.Lightbulb,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp).then(toggleFeedback),
                    tint = accent
                )
                Text(
                    stringResource(R.string.thinking_short),
                    modifier = toggleFeedback,
                    color = accent,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Text("·", color = accent, style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.fillMaxHeight().testTag("thinking-options")
                    .clickable(
                        enabled = interactive,
                        interactionSource = optionsInteractionSource,
                        indication = null
                    ) { menuExpanded = true }
                    .semantics { contentDescription = optionsDescription }
                    .padding(start = 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        !support.supported -> stringResource(R.string.thinking_default)
                        !effectiveEnabled -> stringResource(R.string.thinking_off)
                        support.efforts.isEmpty() -> stringResource(R.string.thinking_on)
                        else -> thinkingEffortLabel(effort.sliderLevel())
                    },
                    modifier = optionsFeedback,
                    color = accent, style = MaterialTheme.typography.labelMedium
                )
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp).then(optionsFeedback),
                    tint = accent
                )
            }
        }
        DropdownMenu(expanded = menuExpanded && interactive, onDismissRequest = { menuExpanded = false }) {
            Column(Modifier.widthIn(max = 280.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.thinking_mode), style = MaterialTheme.typography.titleSmall)
            }
            if (support.efforts.isNotEmpty()) {
                HorizontalDivider()
                Box(Modifier.width(264.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    ThinkingSlider(effort, effectiveEnabled, onEffortChange)
                }
            }
        }
    }
}

private val levels = listOf(ThinkingEffort.Low, ThinkingEffort.Medium, ThinkingEffort.High, ThinkingEffort.Max)

internal fun ThinkingEffort.sliderLevel() = when (this) {
    ThinkingEffort.Minimal -> ThinkingEffort.Low
    ThinkingEffort.XHigh -> ThinkingEffort.Max
    else -> this
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThinkingSlider(effort: ThinkingEffort, enabled: Boolean, onSelect: (ThinkingEffort) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val dragging by interaction.collectIsDraggedAsState()
    var preview by remember(enabled) { mutableStateOf<Float?>(null) }
    // Keep the selection visible while the conversation setting is saved asynchronously.
    var pending by remember(effort, enabled) { mutableStateOf<Int?>(null) }
    val selected = preview?.roundToInt() ?: pending ?: levels.indexOf(effort.sliderLevel())
    val target = preview ?: selected.coerceAtLeast(0).toFloat()
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = if (dragging) snap() else tween(200, easing = FastOutSlowInEasing),
        label = "thinkingEffort"
    )
    val position = if (dragging) target else animated
    fun select(index: Int) {
        preview = null
        pending = index
        onSelect(levels[index])
    }
    val label = thinkingEffortLabel(levels.getOrNull(selected) ?: ThinkingEffort.Auto)
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)
    val rail = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val range = 0f..levels.lastIndex.toFloat()
    Column(Modifier.fillMaxWidth()) {
        Slider(
            interactionSource = interaction,
            thumb = {
                Canvas(Modifier.size(20.dp).testTag("thinking-slider-thumb")) {
                    if (selected >= 0) {
                        drawCircle(ink)
                        drawCircle(surface, radius = 7.dp.toPx())
                    }
                }
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    val y = center.y
                    val width = 3.dp.toPx()
                    drawLine(rail, Offset(0f, y), Offset(size.width, y), width, StrokeCap.Round)
                    if (position > 0f) drawLine(ink, Offset(0f, y), Offset(size.width * position / levels.lastIndex, y),
                        width, StrokeCap.Round)
                    for (i in levels.indices) drawCircle(if (selected >= 0 && i <= position) ink else rail,
                        3.5.dp.toPx(), Offset(size.width * i / levels.lastIndex, y))
                }
            },
            value = position,
            onValueChange = { preview = it },
            onValueChangeFinished = { preview?.let { select(it.roundToInt()) } },
            enabled = enabled, valueRange = range,
            // Touch moves continuously. Keep keyboard and accessibility adjustments discrete.
            modifier = Modifier.fillMaxWidth().testTag("thinking-slider")
                .onPreviewKeyEvent { event ->
                    if (!enabled) return@onPreviewKeyEvent false
                    val delta = when (event.key) {
                        Key.DirectionLeft -> if (rtl) 1 else -1
                        Key.DirectionRight -> if (rtl) -1 else 1
                        Key.DirectionUp -> 1
                        Key.DirectionDown -> -1
                        else -> return@onPreviewKeyEvent false
                    }
                    val next = (selected + delta).coerceIn(levels.indices)
                    if (event.type == KeyEventType.KeyDown && next != selected) select(next)
                    true
                }
                .semantics {
                    stateDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(selected.coerceAtLeast(0).toFloat(), range, levels.size - 2)
                    setProgress { value ->
                        val next = value.roundToInt().coerceIn(levels.indices)
                        if (!enabled || next == selected) false else {
                            select(next)
                            true
                        }
                    }
                }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            levels.forEachIndexed { index, level ->
                Text(thinkingEffortLabel(level), style = MaterialTheme.typography.labelMedium,
                    color = if (enabled && selected == index) ink
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(enabled = enabled) { select(index) }.padding(6.dp))
            }
        }
    }
}

@Composable
internal fun thinkingEffortLabel(effort: ThinkingEffort): String = stringResource(when (effort) {
    ThinkingEffort.Auto -> R.string.thinking_effort_auto
    ThinkingEffort.Minimal -> R.string.thinking_effort_minimal
    ThinkingEffort.Low -> R.string.thinking_effort_low
    ThinkingEffort.Medium -> R.string.thinking_effort_medium
    ThinkingEffort.High -> R.string.thinking_effort_high
    ThinkingEffort.XHigh -> R.string.thinking_effort_xhigh
    ThinkingEffort.Max -> R.string.thinking_effort_max
})
