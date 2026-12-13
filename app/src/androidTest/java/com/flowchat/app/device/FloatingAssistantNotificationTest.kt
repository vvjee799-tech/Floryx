package com.flowchat.app.device

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.Context
import android.graphics.Point
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import com.flowchat.app.MainActivity
import com.flowchat.app.R
import com.flowchat.app.diagnostics.DeviceDiagnosticsEntryPoint
import com.flowchat.app.diagnostics.TerminalDiagnosticsEntryPoint
import com.flowchat.app.presentation.overlay.FloatingAssistantService
import com.flowchat.app.presentation.overlay.FloatingAssistantState
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test

class FloatingAssistantNotificationTest {
    @Test fun enabledOverlayOpensOutsideFloryxWithoutTheReadyNotification() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("runFloatingAssistantNotificationTest") == "true")
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val notifications = context.getSystemService(NotificationManager::class.java)
        check(Settings.canDrawOverlays(context)) { "The test app needs overlay permission." }
        check(notifications.areNotificationsEnabled()) { "The test app needs notification permission." }

        val settings = EntryPointAccessors.fromApplication(context, TerminalDiagnosticsEntryPoint::class.java).settings()
        val bridge = EntryPointAccessors.fromApplication(context, DeviceDiagnosticsEntryPoint::class.java).bridge()
        val originallyEnabled = settings.state.value.floatingBallEnabled
        val channelExisted = notifications.getNotificationChannel(LegacyChannel) != null
        fun hasReadyNotification() = notifications.activeNotifications.any {
            it.id == LegacyNotificationId || it.notification.channelId == LegacyChannel
        }
        fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(command)
        ).use { it.readBytes().decodeToString() }

        fun openFloryx() {
            val main = "${context.packageName}/${MainActivity::class.java.name}"
            check(shell("am start -W -n $main").contains("Status: ok"))
        }

        openFloryx()
        await("Floryx to open") { bridge.appInForeground.value }
        try {
            withContext(Dispatchers.Main) { settings.setFloatingBallEnabled(false) }
            await("disabled overlay service to stop") { overlayService(context) == null }
            if (!channelExisted) {
                notifications.createNotificationChannel(
                    NotificationChannel(LegacyChannel, "Legacy overlay", NotificationManager.IMPORTANCE_LOW)
                )
            }
            notifications.notify(
                LegacyNotificationId,
                Notification.Builder(context, LegacyChannel)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle("Legacy floating assistant ready")
                    .build()
            )
            await("legacy notification to be posted") { hasReadyNotification() }

            withContext(Dispatchers.Main) { settings.setFloatingBallEnabled(true) }
            await("bound overlay to remove the legacy notification") {
                overlayService(context) != null && !hasReadyNotification()
            }
            assertFalse(requireNotNull(overlayService(context)).foreground)

            val fixture = "${instrumentation.context.packageName}/${DeviceAutomationFixtureActivity::class.java.name}"
            check(shell("am start -W -n $fixture --ez overlay_probe true").contains("Status: ok"))
            await("Floryx to move to the background") { !bridge.appInForeground.value }
            val previousState = bridge.state.value
            try {
                bridge.publish(FloatingAssistantState(canChat = true, photoAnswerEnabled = false))
                await("the floating bubble to appear") { (overlayWidth() ?: 0) > 0 }
                val (position, collapsedWidth) = withContext(Dispatchers.Main) {
                    val bubble = requireNotNull(findOverlayWindow())
                    val location = IntArray(2)
                    bubble.getLocationOnScreen(location)
                    Point(location[0] + bubble.width / 2, location[1] + bubble.height / 2) to bubble.width
                }
                shell("input tap ${position.x} ${position.y}")
                await("the floating panel to expand") { (overlayWidth() ?: 0) > collapsedWidth }
                assertFalse(hasReadyNotification())
            } finally {
                bridge.publish(previousState)
            }

            openFloryx()
            await("the overlay window to hide inside Floryx") { bridge.appInForeground.value && overlayWidth() == null }
            withContext(Dispatchers.Main) { settings.setFloatingBallEnabled(false) }
            await("the overlay service to unbind") { overlayService(context) == null }
            assertFalse(hasReadyNotification())
        } finally {
            try {
                if (!bridge.appInForeground.value) openFloryx()
                withContext(Dispatchers.Main) { settings.setFloatingBallEnabled(originallyEnabled) }
            } finally {
                notifications.cancel(LegacyNotificationId)
                if (!channelExisted) notifications.deleteNotificationChannel(LegacyChannel)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun overlayService(context: Context): ActivityManager.RunningServiceInfo? =
        context.getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE)
            .firstOrNull { it.service.className == FloatingAssistantService::class.java.name }

    private suspend fun overlayWidth(): Int? = withContext(Dispatchers.Main) { findOverlayWindow()?.width }

    private fun findOverlayWindow(): View? = WindowInspector.getGlobalWindowViews().firstOrNull {
        (it.layoutParams as? WindowManager.LayoutParams)?.title == "FloryxOutput" && it.isShown
    }

    private suspend fun await(description: String, condition: suspend () -> Boolean) {
        checkNotNull(withTimeoutOrNull(8_000) {
            while (!condition()) delay(50)
        }) { "Timed out waiting for $description." }
    }

    private companion object {
        const val LegacyChannel = "floating_assistant"
        const val LegacyNotificationId = 1207
    }
}
