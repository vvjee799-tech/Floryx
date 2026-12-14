package com.flowchat.app.presentation.schedule

import android.os.Looper
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.view.descendants
import androidx.lifecycle.ViewModelProvider
import com.flowchat.app.MainActivity
import com.flowchat.app.domain.assistant.AssistantModelSelection
import com.flowchat.app.domain.schedule.Daily
import com.flowchat.app.domain.schedule.ScheduleTools
import com.flowchat.app.domain.model.Message
import com.flowchat.app.domain.model.MessageRole
import com.flowchat.app.domain.chat.TaskExecutionHistory
import com.flowchat.app.domain.chat.ExecutionStep
import com.flowchat.app.data.schedule.ScheduleReply
import com.flowchat.app.presentation.chat.MessageList
import com.flowchat.app.domain.schedule.Schedule
import com.flowchat.app.presentation.chat.ChatViewModel
import com.flowchat.app.ui.theme.FlowChatTheme
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w390dp-h844dp")
class ScheduleScreenTest {
    @Test fun nativeAgendaAndAllTasksUseTheSameStoredPlan() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        app.applicationInfo.nativeLibraryDir = app.filesDir.absolutePath
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[ScheduleViewModel::class.java]
        val chat = ViewModelProvider(activity)[ChatViewModel::class.java]
        try {
            activity.setContent { FlowChatTheme { ScheduleScreen(vm, chat, false, {}, {}, {}) } }
            val plan = Schedule("测试日程", "测试", AssistantModelSelection("test", "mock"),
                LocalDate.now().toEpochDay(), 1439, Daily, notify = false)
            vm.save(null, plan) {}
            val main = shadowOf(Looper.getMainLooper())
            fun settle() = main.idleFor(180, TimeUnit.MILLISECONDS)
            repeat(40) {
                if (vm.book.value.plans.isEmpty()) { settle(); Thread.sleep(10) }
            }
            settle()
            fun tree(): List<SemanticsNode> {
                val root = (activity.window.decorView as ViewGroup).descendants.filterIsInstance<ViewRootForTest>().first()
                fun collect(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::collect)
                return collect(root.semanticsOwner.unmergedRootSemanticsNode)
            }
            fun tagged(tag: String) = tree().first { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } == tag }
            fun hasPlan() = tree().any { node ->
                node.config.getOrElseNullable(SemanticsProperties.Text) { null }?.any { it.text == plan.title } == true
            }
            assertTrue(vm.book.value.plans.isNotEmpty())
            assertTrue(hasPlan())
            assertTrue(tagged("schedule-all").config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            assertTrue(hasPlan())
            assertTrue(tagged("schedule-draft").config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            val step = ExecutionStep(ScheduleTools.Create, "{}", "returned", ScheduleReply("已创建", listOf(plan.id)).evidence())
            val reply = Message(conversationId = "chat", role = MessageRole.Assistant, content = "已创建",
                executionContext = TaskExecutionHistory.encode(listOf(step)))
            var selected = ""
            activity.setContent {
                FlowChatTheme {
                    MessageList(listOf(reply), null, null, false, scheduleCards = { evidence ->
                        ScheduleCards(evidence, vm, chat) { id, action -> selected = "$id/$action" }
                    })
                }
            }
            settle()
            assertTrue(hasPlan())
            fun hasText(text: String) = tree().any { node ->
                node.config.getOrElseNullable(SemanticsProperties.Text) { null }?.any { it.text == text } == true
            }
            assertTrue(hasText(activity.getString(com.flowchat.app.R.string.schedule_cancel_task)))
            val button = tree().first { node ->
                node.config.getOrElseNullable(SemanticsProperties.Text) { null }?.any {
                    it.text == activity.getString(com.flowchat.app.R.string.edit)
                } == true
            }
            generateSequence(button) { it.parent }.first {
                it.config.contains(SemanticsActions.OnClick)
            }.config[SemanticsActions.OnClick].action!!.invoke()
            assertTrue(selected == "${plan.id}/edit")
            val original = vm.book.value.plans.single()
            vm.save(original, original.copy(title = "改名后")) {}
            repeat(40) {
                if (vm.book.value.plans.single().title != "改名后") { settle(); Thread.sleep(10) }
            }
            settle()
            assertTrue(hasText("改名后"))
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
