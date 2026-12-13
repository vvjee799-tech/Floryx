package com.flowchat.app.device

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.flowchat.app.domain.model.MessageBlock
import com.flowchat.app.domain.model.ToolStepStatus
import com.flowchat.app.presentation.chat.ToolStepBlockRow
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.FlowChatTheme
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ToolMotionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val samples = listOf(
        "web_search" to "联网搜索", "observe_screen" to "读取屏幕",
        "tap_ui_element" to "点击控件", "double_tap_ui_element" to "双击控件",
        "scroll_container" to "滚动页面", "swipe_screen" to "滑动屏幕",
        "input_text" to "输入文字", "open_app" to "打开应用",
        "workspace_read" to "读取文件", "workspace_write" to "写入文件",
        "run_command" to "运行命令", "wait_for_screen" to "等待页面"
    )

    @Test fun eachActiveIconMovesAndSettledRowsStayStill() {
        val status = mutableStateOf(ToolStepStatus.Running)
        val capture = InstrumentationRegistry.getArguments().getString("captureToolMotion") == "true"
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FlowChatTheme(AppAppearance.Light) {
                Column(Modifier.testTag("samples").background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                    samples.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { (tool, title) ->
                                Box(Modifier.weight(1f).testTag(tool)) {
                                    ToolStepBlockRow(MessageBlock.ToolStep(tool, tool, tool, title, status = status.value))
                                }
                            }
                        }
                    }
                }
            }
        }
        fun snapshot(tag: String) = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(48L)
        val initial = samples.associate { it.first to snapshot(it.first) }
        if (capture) {
            val folder = File(compose.activity.cacheDir, "motion").apply { mkdirs() }
            repeat(53) { i ->
                File(folder, "frame-$i.png").outputStream().use {
                    snapshot("samples").compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                compose.mainClock.advanceTimeBy(32L)
            }
        }
        compose.mainClock.advanceTimeBy(240L)
        for ((name, before) in initial) {
            val unchanged = before.sameAs(snapshot(name))
            if (ValueAnimator.areAnimatorsEnabled()) assertFalse("No motion for $name", unchanged)
            else assertTrue("Unexpected motion for $name", unchanged)
        }
        for (result in listOf(ToolStepStatus.Success, ToolStepStatus.Failed, ToolStepStatus.Cancelled)) {
            compose.runOnUiThread { status.value = result }
            compose.mainClock.advanceTimeBy(600L)
            val settled = snapshot("samples")
            compose.mainClock.advanceTimeBy(400L)
            assertTrue("Idle animation after $result", settled.sameAs(snapshot("samples")))
        }
    }
}
