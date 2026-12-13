package com.flowchat.app.device

import android.app.UiAutomation
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.children
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.flowchat.app.R
import com.flowchat.app.data.preferences.AppSettings
import com.flowchat.app.domain.device.AccessibilityConnectionState
import com.flowchat.app.domain.device.ShizukuConnectionState
import com.flowchat.app.presentation.chat.AppSettingsScreen
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class SettingsFeedbackTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun feedbackOpensFromSettingsShowsItsMeadowAndHandlesBothMailRoutes() {
        val requests = mutableListOf<Intent>()
        var copiedAddress: AnnotatedString? = null
        val clipboard = object : ClipboardManager {
            override fun getText() = copiedAddress
            override fun setText(annotatedString: AnnotatedString) { copiedAddress = annotatedString }
        }
        val mailContext = object : ContextWrapper(compose.activity) {
            override fun startActivity(intent: Intent) {
                requests += intent
                if (intent.`package` == "com.tencent.androidqqmail") throw ActivityNotFoundException()
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalContext provides mailContext, LocalClipboardManager provides clipboard) {
                FlowChatTheme(AppAppearance.Dark) {
                    AppSettingsScreen(
                        appSettings = AppSettings(), memories = emptyList(), shizukuState = ShizukuConnectionState(),
                        accessibilityState = AccessibilityConnectionState(), onOpenAccessibilitySettings = {},
                        appAppearance = AppAppearance.Dark, onAppAppearanceChange = {}, onOpenProviders = {},
                        onOpenTerminal = {}, onMemoryEnabledChange = {}, onPowerModeEnabledChange = {},
                        onPowerConnectionModeChange = {}, onRequestShizukuPermission = {}, onRefreshShizuku = {},
                        onDeleteMemory = {}, onUpdateMemory = { _, _ -> }, onClearMemories = {}, onDismiss = {}
                    )
                }
            }
        }
        val gmail = compose.activity.getString(R.string.settings_feedback_gmail)
        val qqMail = compose.activity.getString(R.string.settings_feedback_qq)
        val entry = compose.onNodeWithTag("settings_feedback")
        val dialog = compose.onNodeWithTag("settings_feedback_dialog")

        entry.performScrollTo().performClick()
        dialog.assertIsDisplayed()
        compose.onNodeWithText(gmail).assertIsDisplayed()
        compose.onNodeWithText(qqMail).assertIsDisplayed()
        assertMeadowIsRunning()
        compose.onNodeWithText(gmail).performClick()
        dialog.assertDoesNotExist()
        assertEquals("com.google.android.gm", requests.single().`package`)
        assertEquals("mailto:annyw333@gmail.com", requests.single().dataString)

        entry.performClick()
        compose.onNodeWithText(qqMail).performClick()
        assertEquals("com.tencent.androidqqmail", requests.last().`package`)
        assertEquals("mailto:3257660870@qq.com", requests.last().dataString)
        compose.onNodeWithText("3257660870@qq.com").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.settings_feedback_copy_address)).performClick()
        assertEquals("3257660870@qq.com", copiedAddress?.text)
        compose.onNodeWithText(compose.activity.getString(R.string.copied_message)).assertIsDisplayed()
    }

    private fun assertMeadowIsRunning() {
        val webView = compose.runOnIdle {
            requireNotNull(WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull { it.findWebView() })
        }
        compose.runOnIdle {
            assertTrue(webView.settings.blockNetworkLoads)
            assertFalse(webView.settings.allowFileAccess)
            assertFalse(webView.settings.allowContentAccess)
        }
        val scene = """
            (() => {
                const stage = document.querySelector('.bg-stage');
                const cloud = document.querySelector('.clouds-track')?.getAnimations()[0];
                const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;
                return stage && Math.abs(stage.getBoundingClientRect().height - innerHeight) < 1 &&
                    document.querySelectorAll('.flower-sway').length === 16 &&
                    cloud?.playState === (reduced ? 'paused' : 'running');
            })()
        """.trimIndent()
        compose.waitUntil(10_000) {
            val result = CompletableFuture<String>()
            webView.post { webView.evaluateJavascript(scene) { result.complete(it) } }
            result.get(3, TimeUnit.SECONDS) == "true"
        }

        val frame = compose.runOnIdle {
            val position = IntArray(2).also(webView::getLocationOnScreen)
            Rect(position[0], position[1], position[0] + webView.width, position[1] + webView.height)
        }
        compose.waitUntil(5_000) { hasVisibleMeadow(frame) }
    }

    private fun hasVisibleMeadow(frame: Rect): Boolean {
        if (frame.width() < 1 || frame.height() < 1) return false
        val automation = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val image = automation.takeScreenshot() ?: return false
        return try {
            (2..8).any { x ->
                (7..9).any { y ->
                    val pixel = image.getPixel(frame.left + frame.width() * x / 10, frame.top + frame.height() * y / 10)
                    Color.green(pixel) > Color.red(pixel) + 12 && Color.green(pixel) > Color.blue(pixel) + 12
                }
            }
        } finally {
            image.recycle()
        }
    }

    private fun View.findWebView(): WebView? = when (this) {
        is WebView -> this
        is ViewGroup -> children.firstNotNullOfOrNull { it.findWebView() }
        else -> null
    }
}
