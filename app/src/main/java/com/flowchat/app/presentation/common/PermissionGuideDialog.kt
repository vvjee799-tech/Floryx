package com.flowchat.app.presentation.common

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.flowchat.app.R

@Composable
internal fun PermissionGuideDialog(
    state: PermissionGuideState,
    launchError: Boolean,
    onAction: (GuidedPermissionItem) -> Unit,
    onConfirmEnable: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        FlowDialogSystemBars()
        BoxWithConstraints(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight.coerceAtMost(640.dp))
                    .testTag("permission_guide_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 12.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    GuideHeader(state = state, onDismiss = onDismiss)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.items.forEachIndexed { index, item ->
                            PermissionItemCard(
                                stepNumber = index + 1,
                                item = item,
                                onAction = { onAction(item) }
                            )
                        }
                    }

                    if (state.syncFloatingBallNote) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.permission_guide_sync_floating_ball_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    if (launchError) {
                        Text(
                            text = stringResource(R.string.permission_guide_launch_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    GuideFooter(
                        state = state,
                        onAction = onAction,
                        onConfirmEnable = onConfirmEnable,
                        onDismiss = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideHeader(state: PermissionGuideState, onDismiss: () -> Unit) {
    val featureName = stringResource(state.feature.titleRes())
    val subtitleText = when {
        state.hasUnsupportedRequired -> stringResource(R.string.permission_guide_subtitle_unsupported)
        state.allRequiredGranted -> stringResource(R.string.permission_guide_subtitle_optional)
        else -> pluralStringResource(
            R.plurals.permission_guide_subtitle_remaining,
            state.remainingRequiredCount,
            state.remainingRequiredCount
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (state.hasUnsupportedRequired) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (state.hasUnsupportedRequired) Icons.Outlined.ErrorOutline else Icons.Outlined.Security,
                contentDescription = null,
                tint = if (state.hasUnsupportedRequired) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.permission_guide_title, featureName),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FlowIconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.close),
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionItemCard(
    stepNumber: Int,
    item: GuidedPermissionItem,
    onAction: () -> Unit
) {
    val granted = item.status == GuidedPermissionStatus.Granted
    val unsupported = item.status == GuidedPermissionStatus.Unsupported
    val containerColor = when {
        granted -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.42f)
        unsupported -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = when {
        granted -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)
        unsupported -> MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("permission_guide_item_${item.id.name}"),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StepBadge(stepNumber = stepNumber, status = item.status)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(item.id.nameRes()),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        BadgeTag(required = item.required)
                    }
                    Text(
                        text = stringResource(item.id.purposeRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                PermissionStatusOrAction(item = item, onAction = onAction)
            }

            if (!granted) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(item.hint.hintRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (unsupported) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepBadge(stepNumber: Int, status: GuidedPermissionStatus) {
    val bgColor = when (status) {
        GuidedPermissionStatus.Granted -> MaterialTheme.colorScheme.tertiary
        GuidedPermissionStatus.Unsupported -> MaterialTheme.colorScheme.errorContainer
        GuidedPermissionStatus.Missing, GuidedPermissionStatus.ActionRequired -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val contentColor = when (status) {
        GuidedPermissionStatus.Granted -> MaterialTheme.colorScheme.onTertiary
        GuidedPermissionStatus.Unsupported -> MaterialTheme.colorScheme.onErrorContainer
        GuidedPermissionStatus.Missing, GuidedPermissionStatus.ActionRequired -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        when (status) {
            GuidedPermissionStatus.Granted -> Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            GuidedPermissionStatus.Unsupported -> Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            GuidedPermissionStatus.Missing, GuidedPermissionStatus.ActionRequired -> Text(
                text = stepNumber.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
        }
    }
}

@Composable
private fun BadgeTag(required: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (required) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = stringResource(if (required) R.string.permission_guide_badge_required else R.string.permission_guide_badge_optional),
            style = MaterialTheme.typography.labelSmall,
            color = if (required) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun PermissionStatusOrAction(item: GuidedPermissionItem, onAction: () -> Unit) {
    when {
        item.status == GuidedPermissionStatus.Granted -> Text(
            text = stringResource(R.string.permission_guide_status_granted),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.tertiary
        )
        item.hint == GuidedPermissionHint.ShizukuConnecting -> Text(
            text = stringResource(R.string.permission_guide_status_connecting),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        item.action == GuidedPermissionAction.None -> Text(
            text = stringResource(R.string.permission_guide_status_unsupported),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error
        )
        else -> FilledTonalButton(
            onClick = onAction,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            modifier = Modifier
                .heightIn(min = 36.dp)
                .testTag("permission_guide_action_${item.id.name}")
        ) {
            Text(
                text = stringResource(item.actionLabelRes()),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun GuideFooter(
    state: PermissionGuideState,
    onAction: (GuidedPermissionItem) -> Unit,
    onConfirmEnable: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val primaryItem = state.firstActionableItem
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("permission_guide_cancel")
        ) {
            Text(
                stringResource(
                    if (state.hasUnsupportedRequired) R.string.permission_guide_got_it
                    else R.string.permission_guide_cancel
                )
            )
        }
        Spacer(Modifier.size(8.dp))
        when {
            state.allRequiredGranted && !state.allItemsGranted && !state.hasUnsupportedRequired && onConfirmEnable != null -> {
                Button(
                    onClick = onConfirmEnable,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("permission_guide_confirm_enable")
                ) {
                    Text(stringResource(R.string.permission_guide_confirm_accessibility_only))
                }
            }
            !state.hasUnsupportedRequired && primaryItem != null -> {
                Button(
                    onClick = { onAction(primaryItem) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("permission_guide_primary")
                ) {
                    Text(stringResource(R.string.permission_guide_primary_open))
                }
            }
        }
    }
}

@StringRes
private fun GuidedFeature.titleRes(): Int = when (this) {
    GuidedFeature.FloatingBall -> R.string.permission_guide_feature_floating_ball
    GuidedFeature.PhotoAnswer -> R.string.permission_guide_feature_photo_answer
    GuidedFeature.PowerMode -> R.string.permission_guide_feature_power_mode
    GuidedFeature.BackgroundExecution -> R.string.permission_guide_feature_background_execution
    GuidedFeature.Schedule -> R.string.permission_guide_feature_schedule
}

@StringRes
private fun GuidedPermissionId.nameRes(): Int = when (this) {
    GuidedPermissionId.Overlay -> R.string.permission_guide_name_overlay
    GuidedPermissionId.Accessibility -> R.string.permission_guide_name_accessibility
    GuidedPermissionId.Shizuku -> R.string.permission_guide_name_shizuku
    GuidedPermissionId.Root -> R.string.permission_guide_name_root
    GuidedPermissionId.ExactAlarm -> R.string.permission_guide_name_exact_alarm
    GuidedPermissionId.Notifications -> R.string.permission_guide_name_notifications
    GuidedPermissionId.Android15 -> R.string.permission_guide_name_android15
}

@StringRes
private fun GuidedPermissionId.purposeRes(): Int = when (this) {
    GuidedPermissionId.Overlay -> R.string.permission_guide_purpose_overlay
    GuidedPermissionId.Accessibility -> R.string.permission_guide_purpose_accessibility
    GuidedPermissionId.Shizuku -> R.string.permission_guide_purpose_shizuku
    GuidedPermissionId.Root -> R.string.permission_guide_purpose_root
    GuidedPermissionId.ExactAlarm -> R.string.permission_guide_purpose_exact_alarm
    GuidedPermissionId.Notifications -> R.string.permission_guide_purpose_notifications
    GuidedPermissionId.Android15 -> R.string.permission_guide_purpose_android15
}

@StringRes
private fun GuidedPermissionHint.hintRes(): Int = when (this) {
    GuidedPermissionHint.Overlay -> R.string.permission_guide_hint_overlay
    GuidedPermissionHint.Accessibility -> R.string.permission_guide_hint_accessibility
    GuidedPermissionHint.AccessibilityAndroid11Required -> R.string.permission_guide_hint_accessibility_android11
    GuidedPermissionHint.ShizukuNotInstalled -> R.string.permission_guide_hint_shizuku_not_installed
    GuidedPermissionHint.ShizukuNotRunning -> R.string.permission_guide_hint_shizuku_not_running
    GuidedPermissionHint.ShizukuPermissionRequired -> R.string.permission_guide_hint_shizuku_permission_required
    GuidedPermissionHint.ShizukuPermissionDenied -> R.string.permission_guide_hint_shizuku_permission_denied
    GuidedPermissionHint.ShizukuConnecting -> R.string.permission_guide_hint_shizuku_connecting
    GuidedPermissionHint.ShizukuUnsupported -> R.string.permission_guide_hint_shizuku_unsupported
    GuidedPermissionHint.RootRequired -> R.string.permission_guide_hint_root_required
    GuidedPermissionHint.RootDenied -> R.string.permission_guide_hint_root_denied
    GuidedPermissionHint.ExactAlarm -> R.string.permission_guide_hint_exact_alarm
    GuidedPermissionHint.Notifications -> R.string.permission_guide_hint_notifications
    GuidedPermissionHint.BackgroundAndroid15Required -> R.string.permission_guide_hint_background_android15
}

@StringRes
private fun GuidedPermissionItem.actionLabelRes(): Int = when (action) {
    GuidedPermissionAction.RequestShizukuOrRoot -> R.string.permission_guide_action_authorize
    GuidedPermissionAction.OpenShizukuApp ->
        if (hint == GuidedPermissionHint.ShizukuNotInstalled) R.string.permission_guide_action_download_shizuku
        else R.string.permission_guide_action_open_shizuku
    GuidedPermissionAction.OpenOverlaySettings,
    GuidedPermissionAction.OpenAccessibilitySettings,
    GuidedPermissionAction.OpenExactAlarmSettings,
    GuidedPermissionAction.RequestOrOpenNotifications,
    GuidedPermissionAction.None -> R.string.permission_guide_action_open
}
