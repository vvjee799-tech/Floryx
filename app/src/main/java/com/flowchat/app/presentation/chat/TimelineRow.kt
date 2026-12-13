package com.flowchat.app.presentation.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flowchat.app.R
import com.flowchat.app.presentation.common.FlowLayout
import com.flowchat.app.presentation.common.roundedPress

internal data class TimelinePosition(val before: Boolean, val after: Boolean)

private val IconSlot = 26.dp
private val LabelInset = IconSlot + 8.dp

/** The rail is split at the actual center of each row, including rows with wrapped labels. */
@Composable
internal fun TimelineRow(
    title: String,
    icon: @Composable () -> Unit,
    position: TimelinePosition? = null,
    meta: String? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    prominent: Boolean = false,
    group: Boolean = false,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    details: (@Composable () -> Unit)? = null
) {
    val rail = MaterialTheme.colorScheme.outlineVariant
    val interaction = remember { MutableInteractionSource() }
    val largeText = LocalDensity.current.fontScale > 1.3f
    val toggle = if (onToggle == null) Modifier else {
        val state = stringResource(if (expanded) R.string.timeline_expanded else R.string.timeline_collapsed)
        Modifier.roundedPress(interaction, RoundedCornerShape(10.dp))
            .semantics { stateDescription = state }
            .clickable(
                interactionSource = interaction, indication = null, role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.thinking_collapse else R.string.thinking_expand),
                onClick = onToggle
            )
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (onToggle != null) FlowLayout.TouchTarget else 40.dp)
                .drawBehind {
                    val x = (IconSlot / 2).toPx()
                    val gap = x + 1.dp.toPx()
                    if (position?.before == true) drawLine(rail, Offset(x, 0f), Offset(x, center.y - gap), 1.5.dp.toPx())
                    if (position?.after == true) drawLine(rail, Offset(x, center.y + gap), Offset(x, size.height), 1.5.dp.toPx())
                }
                .then(toggle),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(IconSlot), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    title, color = titleColor, style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (prominent) FontWeight.Medium else FontWeight.Normal,
                    maxLines = if (position == null && onToggle != null && !expanded && !largeText) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis
                )
                if (largeText && meta != null) TimelineMeta(meta)
            }
            if (!largeText && meta != null) {
                Spacer(Modifier.width(8.dp))
                TimelineMeta(meta)
            }
            if (onToggle != null) {
                val rotation by animateFloatAsState(if (expanded) 180f else 0f,
                    tween(200, easing = FastOutSlowInEasing), label = "timelineChevron")
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(rotation),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (position != null && !largeText && meta != null) {
                Spacer(Modifier.width(26.dp))
            }
        }
        if (details != null) {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(170)),
                exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
            ) {
                Box(Modifier.fillMaxWidth().drawBehind {
                    if (position?.after == true) {
                        val x = (IconSlot / 2).toPx()
                        drawLine(rail, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
                    }
                }.padding(start = if (group) 8.dp else LabelInset, bottom = 8.dp)) { details() }
            }
        }
    }
}

@Composable
private fun TimelineMeta(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
}
