package com.flowchat.app.device

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ActivityScenario
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.flowchat.app.domain.model.*
import com.flowchat.app.presentation.chat.MessageList
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import org.junit.Assert.*
import org.junit.Test

class ChatScrollTest {

    @Test fun historyScroll() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val history = (1..36).flatMap { i ->
            val answer = "## 第 $i 站 · 沿河散步\n\n傍晚从石桥出发，沿着河堤慢慢走。\n\n" +
                "- 桥边有一间茶馆\n- 走过柳树就是码头\n- 日落前回到石桥\n\n**小提示**　带上相机和一把伞。\n\n出门前看一眼天气。\n\n记得留出返程时间。\n\n祝你玩得开心！"
            listOf(Message("u$i", "scroll", MessageRole.User, "路线 $i 怎么走？"),
                Message("a$i", "scroll", MessageRole.Assistant, answer))
        }
        val label = mutableStateOf("聊天记录")
        var drag = 0f
        var fling = 0f
        var phase = "idle"
        val observer = object : NestedScrollConnection {
            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                phase = phase.substringBefore("/") + "/松手"
                label.value = phase
                return androidx.compose.ui.unit.Velocity.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) drag += consumed.y else fling += consumed.y
                return Offset.Zero
            }
        }
        // Use the Android frame clock. The Compose test clock can advance past an entire fling.
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var owner: RootForTest
            lateinit var view: android.view.View
            scenario.onActivity { activity ->
                view = activity.window.decorView
                activity.setContent {
                    owner = LocalView.current as RootForTest
                    FlowChatTheme(AppAppearance.Light) {
                        Surface {
                            Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
                                Text(label.value, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                                MessageList(history, null, null, false, Modifier.weight(1f).nestedScroll(observer))
                            }
                        }
                    }
                }
            }
            fun tree(node: SemanticsNode): Sequence<SemanticsNode> = sequence {
                if (!node.layoutInfo.isPlaced) return@sequence
                yield(node)
                for (child in node.children) yieldAll(tree(child))
            }
            fun nodes() = tree(owner.semanticsOwner.unmergedRootSemanticsNode)
            fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
            SystemClock.sleep(1200)
            val jumps = mutableListOf<String>()
            val rawFrames = mutableSetOf<String>()
            var previous = emptyMap<String, Float>()
            val listener = ViewTreeObserver.OnPreDrawListener {
                val current = mutableMapOf<String, Float>()
                for (node in nodes()) {
                    val text = node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
                    if (phase != "idle" && text?.startsWith("##") == true) rawFrames += phase
                    if (text != null && text.startsWith("路线 ") && node.boundsInRoot.height > 0f) current[text] = node.positionInRoot.y
                }
                for ((id, y) in current) {
                    val dy = y - (previous[id] ?: continue)
                    if (phase != "idle" && (if (phase.startsWith("快速上滑")) dy > 2f else dy < -2f))
                        jumps += "$phase $id dy=$dy y=$y"
                }
                previous = current
                true
            }
            scenario.onActivity { view.viewTreeObserver.addOnPreDrawListener(listener) }
            fun swipe(name: String, duration: Long, down: Boolean) {
                lateinit var rect: androidx.compose.ui.geometry.Rect
                scenario.onActivity { rect = checkNotNull(tagged("chat-message-list")).boundsInWindow }
                val y0 = rect.top + rect.height * (if (down) .18f else .82f)
                val distance = rect.height * (if (down) .64f else -.64f)
                scenario.onActivity { drag = 0f; fling = 0f; phase = "$name/拖动"; label.value = phase }
                SystemClock.sleep(240)
                val start = SystemClock.uptimeMillis()
                fun send(action: Int, offset: Float) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, rect.center.x, y0 + offset, 0)
                    event.source = InputDevice.SOURCE_TOUCHSCREEN
                    try { check(automation.injectInputEvent(event, false)) } finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, 0f)
                while (true) {
                    SystemClock.sleep(8)
                    val ms = SystemClock.uptimeMillis() - start
                    if (ms >= duration) break
                    send(MotionEvent.ACTION_MOVE, distance * ms / duration)
                }
                send(MotionEvent.ACTION_MOVE, distance)
                send(MotionEvent.ACTION_UP, distance)

                SystemClock.sleep(if (duration < 200 && down) 2400 else 1150)
                scenario.onActivity {
                    android.util.Log.i("ScrollCheck", "$name drag=$drag fling=$fling")
                    assertTrue(name, if (down) drag > 0 else drag < 0)
                    if (duration < 200) assertTrue("Inertia $name", if (down) fling > 100 else fling < -100)
                    phase = "idle"
                }
            }
            try {
                SystemClock.sleep(450)
                swipe("快速下滑", 72, true)
                swipe("慢速下滑", 1050, true)
                swipe("快速上滑", 165, false)
                scenario.onActivity { label.value = "回到最新" }
                scenario.onActivity {
                    check(tagged("jump-to-latest")!!.config[SemanticsActions.OnClick].action!!.invoke())
                }
                SystemClock.sleep(1300)
                scenario.onActivity {
                    assertNull(tagged("jump-to-latest"))
                    assertTrue(nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == "第 36 站 · 沿河散步" })
                }
                android.util.Log.i("ScrollCheck", "latest OK jumps=$jumps")
                SystemClock.sleep(800)
                assertTrue(jumps.toString(), jumps.isEmpty())
                assertTrue("Raw markup shown during $rawFrames", rawFrames.isEmpty())
            } finally {
                scenario.onActivity { view.viewTreeObserver.removeOnPreDrawListener(listener) }
            }
        }
    }
}
