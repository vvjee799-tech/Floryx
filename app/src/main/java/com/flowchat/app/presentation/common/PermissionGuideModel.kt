package com.flowchat.app.presentation.common

import com.flowchat.app.domain.device.AccessibilityConnectionState
import com.flowchat.app.domain.device.PowerConnectionMode
import com.flowchat.app.domain.device.ShizukuConnectionState
import com.flowchat.app.domain.device.ShizukuConnectionStatus

internal enum class GuidedFeature {
    FloatingBall,
    PhotoAnswer,
    PowerMode,
    BackgroundExecution,
    Schedule
}

internal enum class GuidedPermissionId {
    Overlay,
    Accessibility,
    Shizuku,
    Root,
    ExactAlarm,
    Notifications,
    Android15
}

internal enum class GuidedPermissionStatus {
    Granted,
    Missing,
    ActionRequired,
    Unsupported
}

internal enum class GuidedPermissionAction {
    OpenOverlaySettings,
    OpenAccessibilitySettings,
    RequestShizukuOrRoot,
    OpenShizukuApp,
    OpenExactAlarmSettings,
    RequestOrOpenNotifications,
    None
}

internal enum class GuidedPermissionHint {
    Overlay,
    Accessibility,
    AccessibilityAndroid11Required,
    ShizukuNotInstalled,
    ShizukuNotRunning,
    ShizukuPermissionRequired,
    ShizukuPermissionDenied,
    ShizukuConnecting,
    ShizukuUnsupported,
    RootRequired,
    RootDenied,
    ExactAlarm,
    Notifications,
    BackgroundAndroid15Required
}

internal data class GuidedPermissionItem(
    val id: GuidedPermissionId,
    val required: Boolean,
    val status: GuidedPermissionStatus,
    val action: GuidedPermissionAction,
    val hint: GuidedPermissionHint
)

internal data class PermissionGuideSnapshot(
    val overlayGranted: Boolean = false,
    val accessibilityState: AccessibilityConnectionState = AccessibilityConnectionState(),
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState(),
    val powerConnectionMode: PowerConnectionMode = PowerConnectionMode.Shizuku,
    val floatingBallEnabled: Boolean = false,
    val exactAlarmGranted: Boolean = true,
    val notificationsGranted: Boolean = true,
    val sdkInt: Int = 35
)

internal data class PermissionGuideState(
    val feature: GuidedFeature,
    val items: List<GuidedPermissionItem>,
    val syncFloatingBallNote: Boolean = false
) {
    val allRequiredGranted: Boolean
        get() = items.filter { it.required }.all { it.status == GuidedPermissionStatus.Granted }

    val allItemsGranted: Boolean
        get() = items.all { it.status == GuidedPermissionStatus.Granted }

    val hasUnsupportedRequired: Boolean
        get() = items.any { it.required && it.status == GuidedPermissionStatus.Unsupported }

    val shouldPrompt: Boolean
        get() = !allItemsGranted

    val remainingRequiredCount: Int
        get() = items.count { it.required && it.status != GuidedPermissionStatus.Granted }

    val firstActionableItem: GuidedPermissionItem?
        get() = items.firstOrNull {
            it.required && it.status != GuidedPermissionStatus.Granted && it.action != GuidedPermissionAction.None
        } ?: items.firstOrNull {
            !it.required && it.status != GuidedPermissionStatus.Granted && it.action != GuidedPermissionAction.None
        }
}

internal fun buildPermissionGuideState(
    feature: GuidedFeature,
    snapshot: PermissionGuideSnapshot,
    scheduleRequiresNotify: Boolean = true
): PermissionGuideState {
    val overlayItem = GuidedPermissionItem(
        id = GuidedPermissionId.Overlay,
        required = true,
        status = if (snapshot.overlayGranted) GuidedPermissionStatus.Granted else GuidedPermissionStatus.Missing,
        action = if (snapshot.overlayGranted) GuidedPermissionAction.None else GuidedPermissionAction.OpenOverlaySettings,
        hint = GuidedPermissionHint.Overlay
    )
    val accessibilityItem = GuidedPermissionItem(
        id = GuidedPermissionId.Accessibility,
        required = true,
        status = if (snapshot.accessibilityState.isConnected) GuidedPermissionStatus.Granted else GuidedPermissionStatus.Missing,
        action = if (snapshot.accessibilityState.isConnected) GuidedPermissionAction.None else GuidedPermissionAction.OpenAccessibilitySettings,
        hint = GuidedPermissionHint.Accessibility
    )

    return when (feature) {
        GuidedFeature.FloatingBall -> PermissionGuideState(
            feature = feature,
            items = listOf(overlayItem)
        )

        GuidedFeature.PhotoAnswer -> {
            val photoAccessibility = if (snapshot.sdkInt < 30) {
                GuidedPermissionItem(
                    id = GuidedPermissionId.Accessibility,
                    required = true,
                    status = GuidedPermissionStatus.Unsupported,
                    action = GuidedPermissionAction.None,
                    hint = GuidedPermissionHint.AccessibilityAndroid11Required
                )
            } else {
                accessibilityItem
            }
            PermissionGuideState(
                feature = feature,
                items = listOf(overlayItem, photoAccessibility),
                syncFloatingBallNote = !snapshot.floatingBallEnabled
            )
        }

        GuidedFeature.PowerMode -> {
            val enhancedItem = if (snapshot.powerConnectionMode == PowerConnectionMode.Root) {
                buildRootItem(snapshot.shizukuState, required = false)
            } else {
                buildShizukuItem(snapshot.shizukuState, required = false)
            }
            PermissionGuideState(
                feature = feature,
                items = listOf(accessibilityItem, enhancedItem)
            )
        }

        GuidedFeature.BackgroundExecution -> {
            val items = buildList {
                if (snapshot.sdkInt < 35) {
                    add(
                        GuidedPermissionItem(
                            id = GuidedPermissionId.Android15,
                            required = true,
                            status = GuidedPermissionStatus.Unsupported,
                            action = GuidedPermissionAction.None,
                            hint = GuidedPermissionHint.BackgroundAndroid15Required
                        )
                    )
                }
                val rootConnected = snapshot.powerConnectionMode == PowerConnectionMode.Root &&
                    snapshot.shizukuState.isConnected
                val rootDeniedOrUnavailable = snapshot.powerConnectionMode == PowerConnectionMode.Root &&
                    (snapshot.shizukuState.status == ShizukuConnectionStatus.RootPermissionDenied ||
                        snapshot.shizukuState.status == ShizukuConnectionStatus.RootUnavailable)
                add(
                    GuidedPermissionItem(
                        id = GuidedPermissionId.Root,
                        required = true,
                        status = when {
                            rootConnected -> GuidedPermissionStatus.Granted
                            rootDeniedOrUnavailable -> GuidedPermissionStatus.ActionRequired
                            else -> GuidedPermissionStatus.Missing
                        },
                        action = if (rootConnected) GuidedPermissionAction.None else GuidedPermissionAction.RequestShizukuOrRoot,
                        hint = if (rootDeniedOrUnavailable) GuidedPermissionHint.RootDenied else GuidedPermissionHint.RootRequired
                    )
                )
                add(accessibilityItem)
            }
            PermissionGuideState(feature = feature, items = items)
        }

        GuidedFeature.Schedule -> {
            val items = buildList {
                if (snapshot.sdkInt >= 31) {
                    add(
                        GuidedPermissionItem(
                            id = GuidedPermissionId.ExactAlarm,
                            required = true,
                            status = if (snapshot.exactAlarmGranted) GuidedPermissionStatus.Granted else GuidedPermissionStatus.Missing,
                            action = if (snapshot.exactAlarmGranted) GuidedPermissionAction.None else GuidedPermissionAction.OpenExactAlarmSettings,
                            hint = GuidedPermissionHint.ExactAlarm
                        )
                    )
                }
                if (scheduleRequiresNotify) {
                    add(
                        GuidedPermissionItem(
                            id = GuidedPermissionId.Notifications,
                            required = true,
                            status = if (snapshot.notificationsGranted) GuidedPermissionStatus.Granted else GuidedPermissionStatus.Missing,
                            action = if (snapshot.notificationsGranted) GuidedPermissionAction.None else GuidedPermissionAction.RequestOrOpenNotifications,
                            hint = GuidedPermissionHint.Notifications
                        )
                    )
                }
            }
            PermissionGuideState(feature = feature, items = items)
        }
    }
}

private fun buildShizukuItem(shizukuState: ShizukuConnectionState, required: Boolean): GuidedPermissionItem =
    when {
        shizukuState.isConnected -> GuidedPermissionItem(
            id = GuidedPermissionId.Shizuku,
            required = required,
            status = GuidedPermissionStatus.Granted,
            action = GuidedPermissionAction.None,
            hint = GuidedPermissionHint.ShizukuPermissionRequired
        )

        shizukuState.status == ShizukuConnectionStatus.NotInstalled -> GuidedPermissionItem(
            id = GuidedPermissionId.Shizuku,
            required = required,
            status = GuidedPermissionStatus.ActionRequired,
            action = GuidedPermissionAction.OpenShizukuApp,
            hint = GuidedPermissionHint.ShizukuNotInstalled
        )

        shizukuState.status == ShizukuConnectionStatus.NotRunning -> GuidedPermissionItem(
            id = GuidedPermissionId.Shizuku,
            required = required,
            status = GuidedPermissionStatus.ActionRequired,
            action = GuidedPermissionAction.OpenShizukuApp,
            hint = GuidedPermissionHint.ShizukuNotRunning
        )

        shizukuState.status == ShizukuConnectionStatus.PermissionDenied -> GuidedPermissionItem(
            id = GuidedPermissionId.Shizuku,
            required = required,
            status = GuidedPermissionStatus.ActionRequired,
            action = GuidedPermissionAction.OpenShizukuApp,
            hint = GuidedPermissionHint.ShizukuPermissionDenied
        )

        shizukuState.status == ShizukuConnectionStatus.Connecting -> GuidedPermissionItem(
            id = GuidedPermissionId.Shizuku,
            required = required,
            status = GuidedPermissionStatus.ActionRequired,
            action = GuidedPermissionAction.None,
            hint = GuidedPermissionHint.ShizukuConnecting
        )

        shizukuState.status == ShizukuConnectionStatus.Unsupported -> GuidedPermissionItem(
            id = GuidedPermissionId.Shizuku,
            required = required,
            status = GuidedPermissionStatus.Unsupported,
            action = GuidedPermissionAction.OpenShizukuApp,
            hint = GuidedPermissionHint.ShizukuUnsupported
        )

        else -> GuidedPermissionItem(
            id = GuidedPermissionId.Shizuku,
            required = required,
            status = GuidedPermissionStatus.Missing,
            action = GuidedPermissionAction.RequestShizukuOrRoot,
            hint = GuidedPermissionHint.ShizukuPermissionRequired
        )
    }

private fun buildRootItem(shizukuState: ShizukuConnectionState, required: Boolean): GuidedPermissionItem =
    when {
        shizukuState.isConnected -> GuidedPermissionItem(
            id = GuidedPermissionId.Root,
            required = required,
            status = GuidedPermissionStatus.Granted,
            action = GuidedPermissionAction.None,
            hint = GuidedPermissionHint.RootRequired
        )

        shizukuState.status == ShizukuConnectionStatus.RootPermissionDenied ||
            shizukuState.status == ShizukuConnectionStatus.RootUnavailable -> GuidedPermissionItem(
            id = GuidedPermissionId.Root,
            required = required,
            status = GuidedPermissionStatus.ActionRequired,
            action = GuidedPermissionAction.RequestShizukuOrRoot,
            hint = GuidedPermissionHint.RootDenied
        )

        else -> GuidedPermissionItem(
            id = GuidedPermissionId.Root,
            required = required,
            status = GuidedPermissionStatus.Missing,
            action = GuidedPermissionAction.RequestShizukuOrRoot,
            hint = GuidedPermissionHint.RootRequired
        )
    }
