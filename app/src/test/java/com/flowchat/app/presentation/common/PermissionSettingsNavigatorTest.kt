package com.flowchat.app.presentation.common

import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.flowchat.app.data.device.FlowChatAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PermissionSettingsNavigatorTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun overlayIntentsTargetAppPackageFirstWithFallbacks() {
        val intents = PermissionSettingsNavigator.overlayIntents(context.packageName)
        assertEquals(3, intents.size)
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, intents[0].action)
        assertEquals("package:${context.packageName}", intents[0].data.toString())
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, intents[1].action)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intents[2].action)
    }

    @Test
    fun accessibilityIntentsIncludeHighlightComponentExtras() {
        val intents = PermissionSettingsNavigator.accessibilityIntents(context)
        val expectedComponent = ComponentName(context, FlowChatAccessibilityService::class.java).flattenToString()
        val primary = intents.first()
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, primary.action)
        assertEquals(expectedComponent, primary.getStringExtra(PermissionSettingsNavigator.ExtraFragmentArgsKey))
        val args: Bundle? = primary.getBundleExtra(PermissionSettingsNavigator.ExtraShowFragmentArgs)
        assertEquals(expectedComponent, args?.getString(PermissionSettingsNavigator.ExtraFragmentArgsKey))
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, intents[1].action)
        assertEquals(Settings.ACTION_SETTINGS, intents[2].action)
    }

    @Test
    fun exactAlarmIntentsRespectApi31Threshold() {
        assertTrue(PermissionSettingsNavigator.exactAlarmIntents(context.packageName, Build.VERSION_CODES.R).isEmpty())

        val api31Intents = PermissionSettingsNavigator.exactAlarmIntents(context.packageName, Build.VERSION_CODES.S)
        assertEquals(3, api31Intents.size)
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, api31Intents[0].action)
        assertEquals("package:${context.packageName}", api31Intents[0].data.toString())
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, api31Intents[1].action)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, api31Intents[2].action)
    }

    @Test
    fun notificationIntentsTargetAppNotificationSettingsDirectly() {
        val intents = PermissionSettingsNavigator.notificationIntents(context.packageName)
        assertEquals(2, intents.size)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, intents[0].action)
        assertEquals(context.packageName, intents[0].getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intents[1].action)
    }

    @Test
    fun usageAccessIntentsIncludePackageScopedIntentOnApi29Plus() {
        val api28 = PermissionSettingsNavigator.usageAccessIntents(context.packageName, Build.VERSION_CODES.P)
        assertEquals(2, api28.size)
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, api28[0].action)

        val api29 = PermissionSettingsNavigator.usageAccessIntents(context.packageName, Build.VERSION_CODES.Q)
        assertEquals(3, api29.size)
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, api29[0].action)
        assertEquals("package:${context.packageName}", api29[0].data.toString())
    }
}
