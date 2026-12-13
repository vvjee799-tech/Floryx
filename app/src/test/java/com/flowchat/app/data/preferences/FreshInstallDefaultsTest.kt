package com.flowchat.app.data.preferences

import android.content.Context
import com.flowchat.app.ui.theme.AppAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FreshInstallDefaultsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(AppSettingsStore.PreferencesName, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("app_appearance", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun freshInstallAppearanceFirstDefaultsToLightAndAllSwitchesOff() {
        val appearance = AppAppearance.load(context)
        val settings = AppSettingsStore(context).state.value

        assertEquals(AppAppearance.Light, appearance)
        assertAllSwitchesOff(settings)
        assertEquals(AppAppearance.Light, AppAppearance.load(context))
        assertAllSwitchesOff(AppSettingsStore(context).state.value)
    }

    @Test
    fun freshInstallSettingsFirstDefaultsToLightAndAllSwitchesOff() {
        val settings = AppSettingsStore(context).state.value
        val appearance = AppAppearance.load(context)

        assertAllSwitchesOff(settings)
        assertEquals(AppAppearance.Light, appearance)
        assertEquals(AppAppearance.Light, AppAppearance.load(context))
        assertAllSwitchesOff(AppSettingsStore(context).state.value)
    }

    @Test
    fun overwriteInstallWithUntouchedLegacyDefaultsPreservesLegacyStateAppearanceFirst() {
        seedLegacyUntouchedInstall()

        val appearance = AppAppearance.load(context)
        val settings = AppSettingsStore(context).state.value

        assertLegacyUntouchedState(appearance, settings)
        assertLegacyUntouchedState(AppAppearance.load(context), AppSettingsStore(context).state.value)
    }

    @Test
    fun overwriteInstallWithUntouchedLegacyDefaultsPreservesLegacyStateSettingsFirst() {
        seedLegacyUntouchedInstall()

        val settings = AppSettingsStore(context).state.value
        val appearance = AppAppearance.load(context)

        assertLegacyUntouchedState(appearance, settings)
        assertLegacyUntouchedState(AppAppearance.load(context), AppSettingsStore(context).state.value)
    }

    @Test
    fun overwriteInstallWithExplicitUserPreferencesPreservesEveryValueVerbatim() {
        context.getSharedPreferences("app_appearance", Context.MODE_PRIVATE)
            .edit()
            .putString("appearance", AppAppearance.System.storageValue)
            .commit()
        context.getSharedPreferences(AppSettingsStore.PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString("install_id", "legacy-custom")
            .putBoolean("memory_enabled", false)
            .putBoolean("photo_answer_enabled", false)
            .putBoolean("floating_ball_enabled", false)
            .putBoolean("usage_tracking_enabled", true)
            .putBoolean("power_mode_enabled", true)
            .putBoolean("background_execution_enabled", true)
            .putBoolean("command_execution_enabled", true)
            .putBoolean("behavior_policy_enabled", true)
            .commit()

        val appearance = AppAppearance.load(context)
        val settings = AppSettingsStore(context).state.value

        assertEquals(AppAppearance.System, appearance)
        assertFalse(settings.memoryEnabled)
        assertFalse(settings.photoAnswerEnabled)
        assertFalse(settings.floatingBallEnabled)
        assertTrue(settings.usageTrackingEnabled)
        assertTrue(settings.powerModeEnabled)
        assertTrue(settings.backgroundExecutionEnabled)
        assertTrue(settings.commandExecutionEnabled)
        assertTrue(settings.behaviorPolicyEnabled)
    }

    private fun seedLegacyUntouchedInstall() {
        context.getSharedPreferences(AppSettingsStore.PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString("install_id", "legacy-install-123")
            .commit()
    }

    private fun assertAllSwitchesOff(settings: AppSettings) {
        assertFalse(settings.memoryEnabled)
        assertFalse(settings.photoAnswerEnabled)
        assertFalse(settings.floatingBallEnabled)
        assertFalse(settings.usageTrackingEnabled)
        assertFalse(settings.powerModeEnabled)
        assertFalse(settings.backgroundExecutionEnabled)
        assertFalse(settings.commandExecutionEnabled)
        assertTrue(settings.behaviorPolicyEnabled)
    }

    private fun assertLegacyUntouchedState(appearance: AppAppearance, settings: AppSettings) {
        assertEquals(AppAppearance.Dark, appearance)
        assertTrue(settings.memoryEnabled)
        assertTrue(settings.photoAnswerEnabled)
        assertTrue(settings.floatingBallEnabled)
        assertFalse(settings.usageTrackingEnabled)
        assertFalse(settings.powerModeEnabled)
        assertFalse(settings.backgroundExecutionEnabled)
        assertFalse(settings.commandExecutionEnabled)
        assertFalse(settings.behaviorPolicyEnabled)
    }
}
