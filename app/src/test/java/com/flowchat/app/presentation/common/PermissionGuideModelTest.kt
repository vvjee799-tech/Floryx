package com.flowchat.app.presentation.common

import com.flowchat.app.domain.device.AccessibilityConnectionState
import com.flowchat.app.domain.device.AccessibilityConnectionStatus
import com.flowchat.app.domain.device.PowerConnectionMode
import com.flowchat.app.domain.device.ShizukuConnectionState
import com.flowchat.app.domain.device.ShizukuConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionGuideModelTest {

    private val connectedAccessibility = AccessibilityConnectionState(
        status = AccessibilityConnectionStatus.Connected,
        enabled = true
    )

    private val disconnectedAccessibility = AccessibilityConnectionState(
        status = AccessibilityConnectionStatus.Disabled,
        enabled = false
    )

    @Test
    fun floatingBallPromptsWhenOverlayMissingAndPassesWhenGranted() {
        val missing = buildPermissionGuideState(
            GuidedFeature.FloatingBall,
            PermissionGuideSnapshot(overlayGranted = false)
        )
        assertTrue(missing.shouldPrompt)
        assertFalse(missing.allRequiredGranted)
        assertEquals(1, missing.remainingRequiredCount)
        assertEquals(GuidedPermissionId.Overlay, missing.items.single().id)
        assertEquals(GuidedPermissionAction.OpenOverlaySettings, missing.firstActionableItem?.action)

        val granted = buildPermissionGuideState(
            GuidedFeature.FloatingBall,
            PermissionGuideSnapshot(overlayGranted = true)
        )
        assertFalse(granted.shouldPrompt)
        assertTrue(granted.allRequiredGranted)
        assertTrue(granted.allItemsGranted)
        assertEquals(0, granted.remainingRequiredCount)
        assertNull(granted.firstActionableItem)
    }

    @Test
    fun photoAnswerChecksOverlayAccessibilityAndSyncFloatingBallNote() {
        val state = buildPermissionGuideState(
            GuidedFeature.PhotoAnswer,
            PermissionGuideSnapshot(
                overlayGranted = true,
                accessibilityState = disconnectedAccessibility,
                floatingBallEnabled = false,
                sdkInt = 34
            )
        )
        assertTrue(state.shouldPrompt)
        assertTrue(state.syncFloatingBallNote)
        assertEquals(1, state.remainingRequiredCount)
        assertEquals(GuidedPermissionStatus.Granted, state.items[0].status)
        assertEquals(GuidedPermissionStatus.Missing, state.items[1].status)
        assertEquals(GuidedPermissionAction.OpenAccessibilitySettings, state.firstActionableItem?.action)

        val ready = buildPermissionGuideState(
            GuidedFeature.PhotoAnswer,
            PermissionGuideSnapshot(
                overlayGranted = true,
                accessibilityState = connectedAccessibility,
                floatingBallEnabled = true,
                sdkInt = 34
            )
        )
        assertFalse(ready.shouldPrompt)
        assertFalse(ready.syncFloatingBallNote)
    }

    @Test
    fun photoAnswerMarksAccessibilityUnsupportedBelowAndroid11() {
        val state = buildPermissionGuideState(
            GuidedFeature.PhotoAnswer,
            PermissionGuideSnapshot(
                overlayGranted = true,
                accessibilityState = disconnectedAccessibility,
                sdkInt = 29
            )
        )
        assertTrue(state.shouldPrompt)
        assertTrue(state.hasUnsupportedRequired)
        assertEquals(GuidedPermissionStatus.Unsupported, state.items[1].status)
        assertEquals(GuidedPermissionHint.AccessibilityAndroid11Required, state.items[1].hint)
        assertEquals(GuidedPermissionAction.None, state.items[1].action)
    }

    @Test
    fun powerModeHandlesAllShizukuAndRootStatesAndOptionalContinue() {
        val shizukuStatusCases = listOf(
            ShizukuConnectionStatus.NotInstalled to Triple(
                GuidedPermissionStatus.ActionRequired,
                GuidedPermissionAction.OpenShizukuApp,
                GuidedPermissionHint.ShizukuNotInstalled
            ),
            ShizukuConnectionStatus.NotRunning to Triple(
                GuidedPermissionStatus.ActionRequired,
                GuidedPermissionAction.OpenShizukuApp,
                GuidedPermissionHint.ShizukuNotRunning
            ),
            ShizukuConnectionStatus.PermissionRequired to Triple(
                GuidedPermissionStatus.Missing,
                GuidedPermissionAction.RequestShizukuOrRoot,
                GuidedPermissionHint.ShizukuPermissionRequired
            ),
            ShizukuConnectionStatus.PermissionDenied to Triple(
                GuidedPermissionStatus.ActionRequired,
                GuidedPermissionAction.OpenShizukuApp,
                GuidedPermissionHint.ShizukuPermissionDenied
            ),
            ShizukuConnectionStatus.Connecting to Triple(
                GuidedPermissionStatus.ActionRequired,
                GuidedPermissionAction.None,
                GuidedPermissionHint.ShizukuConnecting
            ),
            ShizukuConnectionStatus.Unsupported to Triple(
                GuidedPermissionStatus.Unsupported,
                GuidedPermissionAction.OpenShizukuApp,
                GuidedPermissionHint.ShizukuUnsupported
            )
        )

        for ((status, expected) in shizukuStatusCases) {
            val state = buildPermissionGuideState(
                GuidedFeature.PowerMode,
                PermissionGuideSnapshot(
                    accessibilityState = connectedAccessibility,
                    shizukuState = ShizukuConnectionState(status = status),
                    powerConnectionMode = PowerConnectionMode.Shizuku
                )
            )
            assertTrue(state.allRequiredGranted)
            assertFalse(state.allItemsGranted)
            assertTrue(state.shouldPrompt)
            assertFalse(state.hasUnsupportedRequired)
            val shizukuItem = state.items[1]
            assertEquals(GuidedPermissionId.Shizuku, shizukuItem.id)
            assertFalse(shizukuItem.required)
            assertEquals(expected.first, shizukuItem.status)
            assertEquals(expected.second, shizukuItem.action)
            assertEquals(expected.third, shizukuItem.hint)
        }

        val shizukuReady = buildPermissionGuideState(
            GuidedFeature.PowerMode,
            PermissionGuideSnapshot(
                accessibilityState = connectedAccessibility,
                shizukuState = ShizukuConnectionState(status = ShizukuConnectionStatus.ConnectedAdb),
                powerConnectionMode = PowerConnectionMode.Shizuku
            )
        )
        assertFalse(shizukuReady.shouldPrompt)

        val rootDenied = buildPermissionGuideState(
            GuidedFeature.PowerMode,
            PermissionGuideSnapshot(
                accessibilityState = disconnectedAccessibility,
                shizukuState = ShizukuConnectionState(status = ShizukuConnectionStatus.RootPermissionDenied),
                powerConnectionMode = PowerConnectionMode.Root
            )
        )
        assertFalse(rootDenied.allRequiredGranted)
        assertEquals(GuidedPermissionAction.OpenAccessibilitySettings, rootDenied.firstActionableItem?.action)
        assertEquals(GuidedPermissionId.Root, rootDenied.items[1].id)
        assertEquals(GuidedPermissionHint.RootDenied, rootDenied.items[1].hint)

        val rootReady = buildPermissionGuideState(
            GuidedFeature.PowerMode,
            PermissionGuideSnapshot(
                accessibilityState = connectedAccessibility,
                shizukuState = ShizukuConnectionState(status = ShizukuConnectionStatus.ConnectedDirectRoot),
                powerConnectionMode = PowerConnectionMode.Root
            )
        )
        assertFalse(rootReady.shouldPrompt)
    }

    @Test
    fun backgroundExecutionRequiresAndroid15RootAndAccessibility() {
        val below15 = buildPermissionGuideState(
            GuidedFeature.BackgroundExecution,
            PermissionGuideSnapshot(
                accessibilityState = connectedAccessibility,
                shizukuState = ShizukuConnectionState(status = ShizukuConnectionStatus.ConnectedDirectRoot),
                powerConnectionMode = PowerConnectionMode.Root,
                sdkInt = 34
            )
        )
        assertTrue(below15.hasUnsupportedRequired)
        assertEquals(GuidedPermissionId.Android15, below15.items.first().id)

        val ready = buildPermissionGuideState(
            GuidedFeature.BackgroundExecution,
            PermissionGuideSnapshot(
                accessibilityState = connectedAccessibility,
                shizukuState = ShizukuConnectionState(status = ShizukuConnectionStatus.RootReady),
                powerConnectionMode = PowerConnectionMode.Root,
                sdkInt = 35
            )
        )
        assertFalse(ready.shouldPrompt)
        assertTrue(ready.allRequiredGranted)
    }

    @Test
    fun scheduleChecksExactAlarmAndNotificationsAccordingToSdkAndNotifyFlag() {
        val missingBoth = buildPermissionGuideState(
            GuidedFeature.Schedule,
            PermissionGuideSnapshot(exactAlarmGranted = false, notificationsGranted = false, sdkInt = 34),
            scheduleRequiresNotify = true
        )
        assertTrue(missingBoth.shouldPrompt)
        assertEquals(2, missingBoth.remainingRequiredCount)
        assertEquals(GuidedPermissionAction.OpenExactAlarmSettings, missingBoth.firstActionableItem?.action)

        val notifyOffOnSdk30 = buildPermissionGuideState(
            GuidedFeature.Schedule,
            PermissionGuideSnapshot(exactAlarmGranted = false, notificationsGranted = false, sdkInt = 30),
            scheduleRequiresNotify = false
        )
        assertFalse(notifyOffOnSdk30.shouldPrompt)
        assertTrue(notifyOffOnSdk30.items.isEmpty())

        val notifyOffOnSdk34ExactGranted = buildPermissionGuideState(
            GuidedFeature.Schedule,
            PermissionGuideSnapshot(exactAlarmGranted = true, notificationsGranted = false, sdkInt = 34),
            scheduleRequiresNotify = false
        )
        assertFalse(notifyOffOnSdk34ExactGranted.shouldPrompt)
    }
}
