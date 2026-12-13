package com.flowchat.app.data.preferences

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertEquals
import com.flowchat.app.domain.device.ExecutionPermissionMode
import com.flowchat.app.domain.device.PowerConnectionMode

class AppSettingsStoreTest {
    @Test
    fun choosingRootDoesNotChangePowerModeToggle() {
        val store = AppSettingsStore(AppSettings())
        assertEquals(PowerConnectionMode.Shizuku, store.state.value.powerConnectionMode)
        store.setPowerConnectionMode(PowerConnectionMode.Root)
        assertEquals(PowerConnectionMode.Root, store.state.value.powerConnectionMode)
        assertFalse(store.state.value.powerModeEnabled)
        store.setPowerModeEnabled(true)
        store.setPowerConnectionMode(PowerConnectionMode.Shizuku)
        assertTrue(store.state.value.powerModeEnabled)
    }

    @Test
    fun powerModeControlsEveryDeviceAssistantFeatureFromOneSetting() {
        val store = AppSettingsStore(AppSettings(installId = "test-install"))

        assertFalse(store.state.value.memoryEnabled)
        assertFalse(store.state.value.powerModeEnabled)

        store.setMemoryEnabled(true)
        store.setPowerModeEnabled(true)

        assertTrue(store.state.value.memoryEnabled)
        assertTrue(store.state.value.powerModeEnabled)
        assertFalse(store.state.value.webSearchDisclosureAccepted)

        store.setMemoryEnabled(false)
        store.setPowerModeEnabled(false)

        assertFalse(store.state.value.memoryEnabled)
        assertFalse(store.state.value.powerModeEnabled)
    }

    @Test
    fun executionPermissionModeDefaultsToReviewAndSwitchesToFullAccess() {
        val store = AppSettingsStore(AppSettings())
        assertEquals(ExecutionPermissionMode.RequestReview, store.state.value.executionPermissionMode)
        store.setExecutionPermissionMode(ExecutionPermissionMode.FullAccess)
        assertEquals(ExecutionPermissionMode.FullAccess, store.state.value.executionPermissionMode)
        store.setExecutionPermissionMode(ExecutionPermissionMode.RequestReview)
        assertEquals(ExecutionPermissionMode.RequestReview, store.state.value.executionPermissionMode)
    }

    @Test
    fun freshInstallDefaultsAllAppSwitchesOffAndToggles() {
        val store = AppSettingsStore(AppSettings())
        val initial = store.state.value
        assertFalse(initial.memoryEnabled)
        assertFalse(initial.photoAnswerEnabled)
        assertFalse(initial.floatingBallEnabled)
        assertFalse(initial.usageTrackingEnabled)
        assertFalse(initial.powerModeEnabled)
        assertFalse(initial.backgroundExecutionEnabled)
        assertFalse(initial.commandExecutionEnabled)
        assertTrue(initial.behaviorPolicyEnabled)

        store.setBehaviorPolicyEnabled(false)
        assertFalse(store.state.value.behaviorPolicyEnabled)
        store.setBehaviorPolicyEnabled(true)
        assertTrue(store.state.value.behaviorPolicyEnabled)
    }
}
