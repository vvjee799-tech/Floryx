package com.flowchat.app.presentation.chat

import android.graphics.Bitmap
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.drawToBitmap
import com.flowchat.app.domain.model.Conversation
import com.flowchat.app.ui.theme.FlowChatTheme
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h480dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HistoryTitleTest {
    @Test fun drawerWaitsUntilOpenThenReplacesTheLeftSideFirstAndPlaysOnlyOnce() {
        val resolver = org.robolectric.RuntimeEnvironment.getApplication().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val chat = Conversation(title = "Resolve Android login timeout", providerId = "test", modelName = "test")
            val reveals = mutableStateOf(mapOf(chat.id to TitleReveal("Can you help me fix this issue?", chat.title)))
            val open = mutableStateOf(false)
            var played = 0
            activity.setContent {
                FlowChatTheme {
                    ConversationHistory(listOf(chat), chat.id, {}, { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {},
                        titleReveals = reveals.value, drawerOpen = open.value,
                        onTitleRevealed = { played++; reveals.value = reveals.value - it })
                }
            }
            val main = Looper.getMainLooper()
            fun advance(millis: Long) = shadowOf(main).idleFor(millis, TimeUnit.MILLISECONDS)
            fun frame() = activity.findViewById<View>(android.R.id.content).drawToBitmap()
            advance(1200)
            val before = frame()
            assertEquals(0, played)
            lateinit var during: Bitmap
            android.os.Handler(main).postDelayed({ during = frame() }, 360)
            open.value = true
            advance(1400)
            val after = frame()
            assertEquals(1, played)
            fun differences(a: Bitmap, b: Bitmap, xs: IntRange): Int =
                xs.sumOf { x -> (0 until a.height).count { y -> a.getPixel(x, y) != b.getPixel(x, y) } }
            val left = 28..68
            val right = 170..203
            assertTrue(differences(during, after, left) < differences(during, before, left))
            assertTrue(differences(during, before, right) < differences(during, after, right))
            open.value = false
            advance(100)
            open.value = true
            advance(1300)
            assertTrue(after.sameAs(frame()))
            assertEquals(1, played)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
