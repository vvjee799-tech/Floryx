package com.flowchat.app.data.schedule

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flowchat.app.domain.assistant.AssistantModelSelection
import com.flowchat.app.domain.model.ChatToolCall
import com.flowchat.app.domain.schedule.*
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatScheduleSessionTest {
    private val store = ScheduleStore(ApplicationProvider.getApplicationContext<Context>())
    private val model = AssistantModelSelection("test", "mock")
    private val now = LocalDateTime.now()

    private suspend fun call(name: String, args: String, ids: List<String> = emptyList(),
        confirm: suspend (String, String) -> Boolean = { _, _ -> true }) =
        ChatScheduleSession(store, model, now, ids, true, null).execute(ChatToolCall("id", name, args), confirm)

    @Test fun chatCrudPreservesIdentityModelAndWeekdays() = runBlocking {
        val created = call(ScheduleTools.Create, """{"title":"简报","instruction":"整理今日新闻","time":"工作日08:00"}""")
        assertTrue(created.text, created.changed)
        val id = created.ids.single()
        assertEquals(Weekdays, store.book.value.plans.single().days)
        assertTrue(call(ScheduleTools.Manage, """{"action":"pause","target":"简报"}""").changed)
        assertNull(store.book.value.plans.single().nextAt())
        assertTrue(call(ScheduleTools.Manage, """{"action":"update","time":"10:30","instruction":"整理科技新闻"}""", created.ids).changed)
        assertFalse(store.book.value.plans.single().enabled)
        assertTrue(call(ScheduleTools.Manage, """{"action":"resume"}""", created.ids).changed)
        assertEquals(630, store.book.value.plans.single().minute)
        val restored = ScheduleStore(ApplicationProvider.getApplicationContext<Context>()).refresh().plans.single()
        assertEquals(id, restored.id)
        assertEquals(model, restored.model)
        assertEquals(630, restored.minute)
        assertEquals(Weekdays, restored.days)
        assertEquals("整理科技新闻", restored.instruction)
        assertNotNull(restored.nextAt())
        assertTrue(call(ScheduleTools.Manage, """{"action":"delete","target":"简报"}""").changed)
        assertTrue(store.book.value.plans.isEmpty())
    }

    @Test fun ambiguousMatchAndConcurrentEditNeverDeleteTheWrongPlan() = runBlocking {
        repeat(2) { call(ScheduleTools.Create, """{"title":"简报","instruction":"查新闻","time":"每天08:00"}""") }
        val ambiguous = call(ScheduleTools.Manage, """{"action":"delete","target":"简报"}""") { _, _ -> error("Ambiguous") }
        assertFalse(ambiguous.changed)
        assertEquals(2, ambiguous.ids.size)
        val changed = call(ScheduleTools.Manage, """{"action":"delete"}""", ambiguous.ids.take(1)) { _, _ ->
            store.change { it.replace(it.plans.first().copy(title = "保留")) }
            true
        }
        assertTrue(changed.error)
        assertEquals("保留", store.book.value.plans.first().title)
        assertEquals(2, store.book.value.plans.size)
    }

    @Test fun malformedOrMissingTimeCannotCreateAnAlarm() = runBlocking {
        for (time in listOf("", "25:88", "2月31号 10:00", "昨天", "10:00 或者下午三点")) {
            val result = call(ScheduleTools.Create, """{"time":"$time","instruction":"写日报"}""")
            assertTrue(time, result.error)
        }
        assertTrue(store.book.value.plans.isEmpty())
    }
}
