package com.flowchat.app.presentation.chat

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.flowchat.app.R
import com.flowchat.app.domain.model.ConversationPreset
import com.flowchat.app.presentation.common.FlowDialogSystemBars
import com.flowchat.app.presentation.common.FlowLayout
import com.flowchat.app.presentation.common.flowFieldColors
import com.flowchat.app.presentation.common.roundedPress
import java.io.File
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * Horizontal preset provider strip shown at the top of ConversationSettingsScreen.
 * Supports drag-to-reorder, liquid fusion into the default slot, double-tap jelly pop-out,
 * and inline top-right delete badges in manage mode.
 */
@Composable
internal fun ConversationPresetBar(
    presets: List<ConversationPreset>,
    selectedPresetId: String?,
    manageMode: Boolean,
    onToggleManageMode: () -> Unit,
    onSelectDefault: () -> Unit,
    onSelectPreset: (ConversationPreset) -> Unit,
    onSetDefaultPreset: (String?) -> Unit,
    onReorderPresets: (List<String>) -> Unit,
    onRequestDeletePreset: (ConversationPreset, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultPreset = remember(presets) { presets.firstOrNull { it.isDefault } }
    val regularPresets = remember(presets) { presets.filterNot { it.isDefault } }

    var stripBounds by remember { mutableStateOf(Rect.Zero) }
    var defaultSlotBounds by remember { mutableStateOf(Rect.Zero) }
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }

    var draggingPresetId by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var fusionProgress by remember { mutableFloatStateOf(0f) }

    var justFusedTrigger by remember { mutableIntStateOf(0) }
    var jellyRecoilTrigger by remember { mutableIntStateOf(0) }
    var jellyPopOutPresetId by remember { mutableStateOf<String?>(null) }
    var jellyPopOutTrigger by remember { mutableIntStateOf(0) }
    var lastDefaultTapAt by remember { mutableLongStateOf(0L) }

    val defaultScaleX = remember { Animatable(1f) }
    val defaultScaleY = remember { Animatable(1f) }

    LaunchedEffect(justFusedTrigger) {
        if (justFusedTrigger > 0) {
            val spec = spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
            defaultScaleX.snapTo(1.14f)
            defaultScaleY.snapTo(0.88f)
            launch { defaultScaleX.animateTo(1f, spec) }
            launch { defaultScaleY.animateTo(1f, spec) }
        }
    }

    LaunchedEffect(jellyRecoilTrigger) {
        if (jellyRecoilTrigger > 0) {
            val spec = spring<Float>(dampingRatio = 0.48f, stiffness = 460f)
            defaultScaleX.snapTo(1.16f)
            defaultScaleY.snapTo(0.86f)
            launch { defaultScaleX.animateTo(1f, spec) }
            launch { defaultScaleY.animateTo(1f, spec) }
        }
    }

    val currentRegularPresets by rememberUpdatedState(regularPresets)
    val currentDefaultBounds by rememberUpdatedState(defaultSlotBounds)
    val currentOnSelectPreset by rememberUpdatedState(onSelectPreset)
    val currentOnSetDefaultPreset by rememberUpdatedState(onSetDefaultPreset)
    val currentOnReorderPresets by rememberUpdatedState(onReorderPresets)
    val fusionThresholdPx = with(LocalDensity.current) { 36.dp.toPx() }
    val liquidColor = MaterialTheme.colorScheme.primaryContainer
    val liquidBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f * fusionProgress)

    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val header = if (presets.isEmpty()) {
                stringResource(R.string.conversation_presets)
            } else {
                "${stringResource(R.string.conversation_presets)} (${presets.size})"
            }
            Text(
                text = header,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (presets.isNotEmpty()) {
                TextButton(
                    onClick = onToggleManageMode,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("conversation_presets_manage")
                ) {
                    Text(stringResource(if (manageMode) R.string.done else R.string.conversation_presets_manage))
                }
            }
        }
        if (presets.isEmpty()) {
            Text(
                text = stringResource(R.string.conversation_presets_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = stringResource(if (manageMode) R.string.preset_bar_manage_hint else R.string.preset_bar_drag_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { stripBounds = it.boundsInRoot() }
            ) {
                if (fusionProgress > 0.04f && draggingPresetId != null && stripBounds != Rect.Zero) {
                    val draggedRaw = itemBounds[draggingPresetId]
                    if (draggedRaw != null && defaultSlotBounds != Rect.Zero) {
                        val leftRect = defaultSlotBounds.translate(-stripBounds.left, -stripBounds.top)
                        val draggedRect = draggedRaw.translate(-stripBounds.left + dragOffsetX, -stripBounds.top)
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val cornerR = leftRect.height * 0.5f
                            drawRoundRect(
                                color = liquidColor,
                                topLeft = leftRect.topLeft,
                                size = leftRect.size,
                                cornerRadius = CornerRadius(cornerR, cornerR)
                            )
                            drawRoundRect(
                                color = liquidColor,
                                topLeft = draggedRect.topLeft,
                                size = draggedRect.size,
                                cornerRadius = CornerRadius(draggedRect.height * 0.5f, draggedRect.height * 0.5f)
                            )
                            val lEdge = (leftRect.right - cornerR * 0.55f).coerceAtLeast(leftRect.center.x)
                            val rEdge = (draggedRect.left + cornerR * 0.55f).coerceAtMost(draggedRect.center.x)
                            if (rEdge > lEdge - 4f) {
                                val span = (rEdge - lEdge).coerceAtLeast(0f)
                                val midY = (leftRect.center.y + draggedRect.center.y) * 0.5f
                                val neckHalf = (leftRect.height * 0.42f * fusionProgress *
                                    (1f - (span / (fusionThresholdPx * 3.5f)).coerceAtMost(0.45f))).coerceAtLeast(3f)
                                val c1x = lEdge + span * 0.35f
                                val c2x = rEdge - span * 0.35f
                                val path = Path().apply {
                                    moveTo(lEdge, leftRect.top + 1f)
                                    cubicTo(c1x, midY - neckHalf, c2x, midY - neckHalf, rEdge, draggedRect.top + 1f)
                                    lineTo(rEdge, draggedRect.bottom - 1f)
                                    cubicTo(c2x, midY + neckHalf, c1x, midY + neckHalf, lEdge, leftRect.bottom - 1f)
                                    close()
                                }
                                drawPath(path = path, color = liquidColor)
                                drawPath(
                                    path = path,
                                    color = liquidBorderColor,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                                )
                            }
                        }
                    }
                }

                LazyRow(
                    modifier = Modifier.fillMaxWidth().testTag("conversation_preset_bar"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 8.dp, end = 8.dp, bottom = 4.dp)
                ) {
                    item(key = "__default__") {
                        val defaultLabel = if (defaultPreset != null) {
                            stringResource(R.string.preset_default_name, defaultPreset.name)
                        } else {
                            stringResource(R.string.default_value)
                        }
                        val defaultInitial = defaultPreset?.let {
                            it.assistantName.ifBlank { it.name }.trim().take(1).uppercase().ifEmpty { "AI" }
                        }
                        val isSelected = if (defaultPreset != null) {
                            selectedPresetId == defaultPreset.id
                        } else {
                            selectedPresetId == null && !manageMode
                        }
                        val isFusingTarget = fusionProgress > 0.04f

                        Box(
                            modifier = Modifier
                                .onGloballyPositioned { defaultSlotBounds = it.boundsInRoot() }
                                .graphicsLayer {
                                    val swell = 1f + 0.06f * fusionProgress
                                    scaleX = defaultScaleX.value * swell
                                    scaleY = defaultScaleY.value * swell
                                }
                        ) {
                            PresetChoicePill(
                                label = defaultLabel,
                                initial = defaultInitial,
                                selected = isSelected || isFusingTarget,
                                transparentContainer = isFusingTarget,
                                muted = manageMode && defaultPreset == null,
                                onClick = {
                                    if (manageMode) return@PresetChoicePill
                                    if (defaultPreset != null) {
                                        val now = System.currentTimeMillis()
                                        if (now - lastDefaultTapAt <= 360L) {
                                            lastDefaultTapAt = 0L
                                            jellyPopOutPresetId = defaultPreset.id
                                            jellyPopOutTrigger++
                                            jellyRecoilTrigger++
                                            onSetDefaultPreset(null)
                                            onSelectPreset(defaultPreset)
                                        } else {
                                            lastDefaultTapAt = now
                                            onSelectPreset(defaultPreset)
                                        }
                                    } else {
                                        lastDefaultTapAt = 0L
                                        onSelectDefault()
                                    }
                                },
                                modifier = Modifier.testTag("conversation_preset_default")
                            )
                            if (manageMode && defaultPreset != null) {
                                PresetDeleteBadge(
                                    presetName = defaultPreset.name,
                                    onClick = { onRequestDeletePreset(defaultPreset, true) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-6).dp)
                                        .testTag("conversation_preset_delete_default")
                                )
                            }
                        }
                    }

                    items(regularPresets, key = { it.id }) { preset ->
                        val isDragging = draggingPresetId == preset.id
                        val isMaskedForLiquid = isDragging && fusionProgress > 0.04f
                        val badge = preset.assistantName.ifBlank { preset.name }
                            .trim().take(1).uppercase().ifEmpty { "AI" }

                        val popScaleX = remember(preset.id) { Animatable(1f) }
                        val popScaleY = remember(preset.id) { Animatable(1f) }
                        LaunchedEffect(jellyPopOutTrigger, jellyPopOutPresetId) {
                            if (jellyPopOutPresetId == preset.id && jellyPopOutTrigger > 0) {
                                val spec = spring<Float>(dampingRatio = 0.48f, stiffness = 430f)
                                popScaleX.snapTo(0.76f)
                                popScaleY.snapTo(1.24f)
                                launch { popScaleX.animateTo(1f, spec) }
                                launch { popScaleY.animateTo(1f, spec) }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .animateItem(
                                    placementSpec = spring(
                                        dampingRatio = 0.78f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                                .onGloballyPositioned { itemBounds[preset.id] = it.boundsInRoot() }
                                .zIndex(if (isDragging) 10f else 0f)
                                .graphicsLayer {
                                    translationX = if (isDragging) dragOffsetX else 0f
                                    scaleX = popScaleX.value
                                    scaleY = popScaleY.value
                                }
                        ) {
                            PresetChoicePill(
                                label = preset.name,
                                initial = badge,
                                selected = selectedPresetId == preset.id,
                                transparentContainer = isMaskedForLiquid,
                                muted = false,
                                onClick = {
                                    if (!manageMode) {
                                        lastDefaultTapAt = 0L
                                        onSelectPreset(preset)
                                    }
                                },
                                modifier = Modifier
                                    .then(
                                        if (!manageMode) {
                                            Modifier.pointerInput(preset.id) {
                                                detectHorizontalDragGestures(
                                                    onDragStart = {
                                                        draggingPresetId = preset.id
                                                        dragOffsetX = 0f
                                                        fusionProgress = 0f
                                                    },
                                                    onHorizontalDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragOffsetX += dragAmount
                                                        val myBounds = itemBounds[preset.id]
                                                        if (myBounds != null && currentDefaultBounds != Rect.Zero) {
                                                            val draggedLeft = myBounds.left + dragOffsetX
                                                            val gapToDefault = draggedLeft - currentDefaultBounds.right
                                                            val progress = if (gapToDefault < fusionThresholdPx) {
                                                                ((fusionThresholdPx - gapToDefault) / (fusionThresholdPx * 1.6f)).coerceIn(0f, 1f)
                                                            } else {
                                                                0f
                                                            }
                                                            fusionProgress = progress

                                                            if (progress < 0.2f) {
                                                                val draggedCenterX = myBounds.center.x + dragOffsetX
                                                                val currentList = currentRegularPresets
                                                                val fromIndex = currentList.indexOfFirst { it.id == preset.id }
                                                                if (fromIndex >= 0) {
                                                                    for (toIndex in currentList.indices) {
                                                                        if (toIndex == fromIndex) continue
                                                                        val sibling = currentList[toIndex]
                                                                        val siblingRect = itemBounds[sibling.id] ?: continue
                                                                        val crossed = (fromIndex < toIndex && draggedCenterX > siblingRect.center.x) ||
                                                                            (fromIndex > toIndex && draggedCenterX < siblingRect.center.x)
                                                                        if (crossed) {
                                                                            val mutable = currentList.toMutableList()
                                                                            val moved = mutable.removeAt(fromIndex)
                                                                            mutable.add(toIndex, moved)
                                                                            val shift = if (toIndex > fromIndex) {
                                                                                siblingRect.right - myBounds.right
                                                                            } else {
                                                                                siblingRect.left - myBounds.left
                                                                            }
                                                                            dragOffsetX -= shift
                                                                            currentOnReorderPresets(mutable.map { it.id })
                                                                            break
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        val shouldFuse = fusionProgress >= 0.42f
                                                        draggingPresetId = null
                                                        dragOffsetX = 0f
                                                        fusionProgress = 0f
                                                        if (shouldFuse) {
                                                            justFusedTrigger++
                                                            currentOnSetDefaultPreset(preset.id)
                                                            currentOnSelectPreset(preset)
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        draggingPresetId = null
                                                        dragOffsetX = 0f
                                                        fusionProgress = 0f
                                                    }
                                                )
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .testTag("conversation_preset_${preset.id}")
                            )
                            if (manageMode) {
                                PresetDeleteBadge(
                                    presetName = preset.name,
                                    onClick = { onRequestDeletePreset(preset, false) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-6).dp)
                                        .testTag("conversation_preset_delete_${preset.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetChoicePill(
    label: String,
    initial: String?,
    selected: Boolean,
    transparentContainer: Boolean,
    muted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    val containerColor = when {
        transparentContainer -> Color.Transparent
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        transparentContainer -> Color.Transparent
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .alpha(if (muted) 0.55f else 1f)
            .heightIn(min = 38.dp)
            .roundedPress(interactionSource, shape)
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !muted,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (initial != null) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PresetDeleteBadge(
    presetName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val deleteDesc = stringResource(R.string.delete_preset_cd, presetName)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.background, CircleShape)
            .padding(1.5.dp)
            .background(MaterialTheme.colorScheme.error, CircleShape)
            .semantics { contentDescription = deleteDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onError,
            modifier = Modifier.size(11.dp)
        )
    }
}

/**
 * Confirmation dialog for deleting a regular preset.
 */
@Composable
internal fun DeletePresetConfirmDialog(
    presetName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            FlowDialogSystemBars()
            Text(stringResource(R.string.delete_preset_title))
        },
        text = {
            Text(stringResource(R.string.delete_preset_message, presetName))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("preset_delete_confirm")
            ) {
                Text(stringResource(R.string.delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/**
 * Confirmation dialog when tapping × on a fused default preset.
 */
@Composable
internal fun RemoveDefaultPresetDialog(
    presetName: String,
    onUnsetDefault: () -> Unit,
    onDeletePreset: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            FlowDialogSystemBars()
            Text(stringResource(R.string.remove_default_preset_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.remove_default_preset_message, presetName))
                Button(
                    onClick = onUnsetDefault,
                    modifier = Modifier.fillMaxWidth().heightIn(min = FlowLayout.TouchTarget)
                ) {
                    Text(stringResource(R.string.unset_default_preset))
                }
                OutlinedButton(
                    onClick = onDeletePreset,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = FlowLayout.TouchTarget)
                ) {
                    Text(stringResource(R.string.delete_preset_action))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().heightIn(min = FlowLayout.TouchTarget)
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
        confirmButton = {}
    )
}

/**
 * Three-option save dialog triggered by the top-right Save action in ConversationSettingsScreen
 * when creating custom settings or modifying an existing preset.
 */
@Composable
internal fun SaveConversationChoiceDialog(
    onSaveAsPreset: () -> Unit,
    onSaveOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            FlowDialogSystemBars()
            Text(stringResource(R.string.save_conversation_settings_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSaveAsPreset,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = FlowLayout.TouchTarget)
                        .testTag("conversation_save_as_preset")
                ) {
                    Text(stringResource(R.string.save_as_preset))
                }
                OutlinedButton(
                    onClick = onSaveOnly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = FlowLayout.TouchTarget)
                        .testTag("conversation_save_only")
                ) {
                    Text(stringResource(R.string.save_only))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = FlowLayout.TouchTarget)
                        .testTag("conversation_save_cancel")
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
internal fun SavePresetDialog(
    initialName: String,
    matchingPreset: ConversationPreset?,
    assistantName: String,
    showAvatars: Boolean,
    maxTokens: Int?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, updatePresetId: String?) -> Unit
) {
    var updateExisting by rememberSaveable(matchingPreset?.id) {
        mutableStateOf(matchingPreset != null)
    }
    var name by rememberSaveable(initialName, matchingPreset?.id) {
        mutableStateOf(if (matchingPreset != null) matchingPreset.name else initialName)
    }
    val focus = remember { FocusRequester() }
    val valid = name.isNotBlank()
    val assistantLabel = assistantName.ifBlank { stringResource(R.string.preset_unnamed_assistant) }
    val avatarsLabel = stringResource(if (showAvatars) R.string.preset_avatars_shown else R.string.preset_avatars_hidden)
    val limitLabel = maxTokens?.toString() ?: stringResource(R.string.default_value)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            FlowDialogSystemBars()
            Text(stringResource(R.string.save_as_preset))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (matchingPreset != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PresetModeOption(
                            label = stringResource(R.string.preset_save_mode_new),
                            selected = !updateExisting,
                            onClick = {
                                updateExisting = false
                                name = initialName.ifBlank { matchingPreset.name }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PresetModeOption(
                            label = stringResource(R.string.preset_save_mode_update, matchingPreset.name),
                            selected = updateExisting,
                            onClick = {
                                updateExisting = true
                                name = matchingPreset.name
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.preset_name)) },
                    placeholder = { Text(stringResource(R.string.preset_name_hint)) },
                    colors = flowFieldColors(),
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { if (valid) onConfirm(name.trim(), if (updateExisting) matchingPreset?.id else null) }
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("preset_name_editor")
                )
                Text(
                    text = stringResource(R.string.preset_summary_line, assistantLabel, avatarsLabel, limitLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), if (updateExisting) matchingPreset?.id else null) },
                enabled = valid,
                modifier = Modifier.testTag("preset_name_save")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun PresetModeOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 40.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun copyPresetAvatarToConversationFile(
    context: Context,
    conversationId: String,
    sourcePath: String?
): String? {
    val cleanPath = sourcePath?.takeIf { it.isNotBlank() } ?: return null
    val source = File(cleanPath)
    if (!source.isFile) return null
    return runCatching {
        val directory = File(context.filesDir, "assistant_avatars").apply { mkdirs() }
        val extension = source.extension.takeIf { it.isNotBlank() } ?: "jpg"
        val destination = File(directory, "$conversationId-${UUID.randomUUID()}.$extension")
        source.copyTo(destination, overwrite = false)
        destination.absolutePath
    }.getOrNull()
}
