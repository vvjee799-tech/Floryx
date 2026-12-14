package com.flowchat.app.data.schedule

import android.app.AlarmManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.flowchat.app.data.applauncher.AndroidAppLauncher
import com.flowchat.app.data.appusage.AndroidAppUsageReader
import com.flowchat.app.data.db.FlowChatDatabase
import com.flowchat.app.data.network.ChatCompletionClient
import com.flowchat.app.data.preferences.AppSettings
import com.flowchat.app.data.preferences.AppSettingsStore
import com.flowchat.app.data.repository.FileMemoryRepository
import com.flowchat.app.data.repository.FilePromptProfileRepository
import com.flowchat.app.data.repository.RoomChatRepository
import com.flowchat.app.data.task.TaskRunJournal
import com.flowchat.app.domain.assistant.AssistantModelSelection
import com.flowchat.app.domain.model.ChatDelta
import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ChatToolCall
import com.flowchat.app.domain.model.ProviderConfig
import com.flowchat.app.domain.repository.ProviderRepository
import com.flowchat.app.domain.schedule.*
import com.flowchat.app.presentation.chat.ChatTaskRuntime
import java.time.LocalDateTime
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleDispatchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val model = AssistantModelSelection("local-test", "mock", false)
    private val now = LocalDateTime.now()
    private val day = now.toLocalDate().toEpochDay()
    private val plan = Schedule("Morning", "Generate summary", model, day, now.hour * 60 + now.minute,
        Daily, notify = false, nextDay = day)

    @Test fun rescheduleRestoresOnlyTheNextAlarmAndPauseCancelsIt() = runBlocking {
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val store = ScheduleStore(context)
        val future = plan.copy(nextDay = day + 1)
        store.change { ScheduleBook(listOf(future, future.copy(id = "later", nextDay = day + 2))) }
        assertEquals(future.nextAt(), alarms.scheduledAlarms.single().triggerAtMs)
        assertEquals(0L, alarms.scheduledAlarms.single().windowLengthMs)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val restored = ScheduleStore(context)
        restored.refresh()
        assertEquals(future, restored.book.value.plans.first())
        assertEquals(1, alarms.scheduledAlarms.size)
        assertNotEquals(0L, alarms.scheduledAlarms.single().windowLengthMs)
        restored.change { it.copy(plans = it.plans.map { p -> p.copy(enabled = false, nextDay = null) }) }
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test fun restartMarksClaimInterruptedWithoutReplayingIt() = runBlocking {
        val store = ScheduleStore(context)
        store.change { ScheduleBook(listOf(plan)).claim(plan.id, System.currentTimeMillis(), java.time.ZoneId.systemDefault()) }
        val restored = ScheduleStore(context).refresh()
        assertEquals(RunStatus.Interrupted, restored.runs.single().status)
        assertEquals(day + 1, restored.plans.single().nextDay)
    }

    @Test fun duplicateDeliveryUsesOneRealRoomChatAndOneModelRequest() {
        val db = Room.inMemoryDatabaseBuilder(context, FlowChatDatabase::class.java).allowMainThreadQueries().build()
        val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(dispatcher)
        val store = ScheduleStore(context)
        val chats = RoomChatRepository(db.conversationDao(), db.messageDao())
        val journal = TaskRunJournal(db.taskRunDao())
        val config = ProviderConfig(id = model.providerId, displayName = "Test", baseUrl = "https://example.invalid",
            defaultModel = model.modelName)
        val providers = object : ProviderRepository {
            override fun observeProviders() = flowOf(listOf(config))
            override suspend fun getProvidersOnce() = listOf(config)
            override suspend fun getProvider(id: String) = config.takeIf { it.id == id }
            override suspend fun upsertProvider(config: ProviderConfig, apiKey: String?) = Unit
            override suspend fun deleteProvider(id: String) = Unit
            override suspend fun ensureTemplates() = Unit
            override suspend fun getApiKey(config: ProviderConfig) = "mock"
        }
        val calls = AtomicInteger()
        var nextCalls = emptyList<ChatToolCall>()
        val requests = mutableListOf<ChatRequest>()
        val client = object : ChatCompletionClient {
            override fun streamChat(request: ChatRequest, provider: ProviderConfig, apiKey: String?) =
                flowOf(if (nextCalls.isEmpty()) ChatDelta.Content("Summary ready") else ChatDelta.ToolCalls(nextCalls),
                    ChatDelta.Done).also { calls.incrementAndGet(); requests.add(request) }
        }
        try {
            runBlocking(dispatcher) {
                val runtime = ChatTaskRuntime(chats, providers, client, AndroidAppUsageReader(context), AndroidAppLauncher(context),
                    promptProfileRepository = FilePromptProfileRepository(context), memoryRepository = FileMemoryRepository(context),
                    appSettingsStore = AppSettingsStore(AppSettings(installId = "test")), taskJournal = journal, scheduleStore = store)
                try {
                    val runner = ScheduleRunner(context, store, chats, providers, journal, runtime)
                    store.change { ScheduleBook(listOf(plan)) }
                    runner.fire()
                    runner.fire()
                    val result = withTimeout(15_000) { store.book.first { it.runs.single().status != RunStatus.Running } }
                    val run = result.runs.single()
                    assertEquals(RunStatus.Completed, run.status)
                    assertEquals(1, calls.get())
                    assertEquals(day + 1, result.plans.single().nextDay)
                    val owner = requireNotNull(run.owner)
                    assertEquals("Summary ready", chats.getMessages(owner).last().content)
                    assertEquals("Completed", journal.latest(owner)?.state)
                    assertFalse(chats.getConversation(owner)!!.enableThinking)
                    store.change { ScheduleBook(listOf(plan.copy(model = model.copy(providerId = "deleted")))) }
                    runner.fire()
                    assertEquals(RunStatus.ModelUnavailable, store.book.value.runs.single().status)
                    assertEquals(1, calls.get())
                    assertTrue(requests.single().tools.none { it.name in ScheduleTools.names })
                    store.change { ScheduleBook() }
                    runtime.selectConversation(owner)
                    suspend fun chat(text: String, approve: Boolean? = null): com.flowchat.app.domain.model.Message {
                        runtime.updateInput(text)
                        runtime.send()
                        withTimeout(12_000) {
                            if (approve != null) {
                                while (!runtime.isWaitingForUserConfirmation(owner) && owner in runtime.activeConversations.value) delay(10)
                                assertTrue(runtime.isWaitingForUserConfirmation(owner))
                                if (approve) runtime.confirmDeviceAction() else runtime.cancelDeviceAction()
                            }
                            runtime.activeConversations.first { owner !in it }
                        }
                        return chats.getMessages(owner).last()
                    }
                    val sent = System.currentTimeMillis()
                    val receipt = chat("设置个定时任务，三分钟后打开抖音刷两个视频并告诉我什么内容")
                    assertTrue(receipt.content, receipt.content.contains("已创建定时任务"))
                    val created = store.book.value.plans.single()
                    assertEquals("打开抖音刷两个视频并告诉我什么内容", created.instruction)
                    assertEquals(0, created.days)
                    assertTrue(created.nextAt()!! in sent + 180_000..System.currentTimeMillis() + 180_000)
                    assertEquals(listOf(created.id), ScheduleTools.ids(receipt.executionContext))
                    assertEquals(1, calls.get())
                    assertEquals(listOf(created.id), ScheduleTools.ids(chat("列出定时任务").executionContext))
                    nextCalls = listOf(ChatToolCall("pause", ScheduleTools.Manage, """{"action":"pause"}"""))
                    chat("暂停这个任务", true)
                    assertEquals(ScheduleTools.names, requests.last().tools.map { it.name }.toSet())
                    assertFalse(store.book.value.plans.single().enabled)
                    nextCalls = listOf(ChatToolCall("delete", ScheduleTools.Manage, """{"target":"抖音","action":"delete"}"""))
                    chat("删除抖音定时任务", false)
                    assertEquals(1, store.book.value.plans.size)
                    nextCalls = nextCalls + ChatToolCall("bad", "run_command", """{"command":"sleep 180"}""")
                    val rejected = chat("请删除抖音定时任务")
                    assertTrue(rejected.content, rejected.content.contains("没有更改"))
                    assertEquals(1, store.book.value.plans.size)
                } finally { runtime.close() }
            }
        } finally {
            Dispatchers.resetMain()
            dispatcher.close()
            db.close()
        }
    }
}
