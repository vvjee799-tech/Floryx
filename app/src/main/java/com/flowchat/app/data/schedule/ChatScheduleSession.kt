package com.flowchat.app.data.schedule

import com.flowchat.app.domain.assistant.AssistantModelSelection
import com.flowchat.app.domain.model.ChatToolCall
import com.flowchat.app.domain.schedule.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

internal data class ScheduleReply(val text: String, val ids: List<String> = emptyList(),
    val changed: Boolean = false, val error: Boolean = false, val cancelled: Boolean = false) {
    fun evidence() = Json.encodeToString(ScheduleReceipt(ids, text))
}

/** A session belongs to one user turn. Never wait for confirmation while holding the store lock. */
internal class ChatScheduleSession(
    private val store: ScheduleStore,
    private val model: AssistantModelSelection,
    val now: LocalDateTime,
    private val previous: List<String>,
    private val chinese: Boolean,
    val direct: ChatToolCall?
) {
    private fun local(zh: String, en: String) = if (chinese) zh else en
    private fun fail(zh: String, en: String) = ScheduleReply(local(zh, en), error = true)
    fun invalid() = fail("没有更改定时任务。请明确一项操作、任务内容和执行时间。",
        "No changes made. Specify one task, action and trigger time.")
    private fun expired() = fail("没有保存，请指定一个未来的执行时间。", "Not saved. Please choose a future time.")
    private fun describe(plan: Schedule): String {
        val time = LocalDateTime.of(java.time.LocalDate.ofEpochDay(plan.nextDay ?: plan.startDay),
            java.time.LocalTime.of(plan.minute / 60, plan.minute % 60, plan.subMinuteMillis / 1000))
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        val frequency = when (plan.days) {
            0 -> local("仅一次", "Once")
            Daily -> local("每天", "Daily")
            Weekdays -> local("工作日", "Weekdays")
            Weekends -> local("周末", "Weekends")
            else -> (0..6).filter { plan.days and (1 shl it) != 0 }.joinToString(", ") {
                if (chinese) "周${"一二三四五六日"[it]}" else java.time.DayOfWeek.of(it + 1).name
            }
        }
        return "$frequency · $time" + if (plan.enabled) "" else local(" · 已暂停", " · Paused")
    }

    suspend fun execute(call: ChatToolCall, confirm: suspend (String, String) -> Boolean): ScheduleReply = try {
        apply(call, confirm)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IllegalArgumentException) {
        invalid()
    } catch (_: Exception) {
        fail("无法确认保存结果，请在定时任务中核对。", "Could not verify the change. Check Scheduled tasks.")
    }

    private suspend fun apply(call: ChatToolCall, confirm: suspend (String, String) -> Boolean): ScheduleReply {
        val args = Json.parseToJsonElement(call.arguments).jsonObject
        fun field(key: String) = args[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.let {
            require(it.isString)
            it.content.trim().takeIf(String::isNotEmpty)
        }
        val operation = when (call.name) {
            ScheduleTools.ListTasks -> "list"
            ScheduleTools.Create -> "create"
            ScheduleTools.Manage -> field("action")?.takeIf { it in setOf("update", "pause", "resume", "delete") }
                ?: return invalid()
            else -> return invalid()
        }
        val plans = store.refresh().plans
        val query = field("target")
        val matches = when {
            query == null && operation == "list" -> plans
            query == null -> plans.filter { it.id in previous }
            else -> plans.filter { it.id == query || it.title.equals(query, true) }.ifEmpty {
                plans.filter { it.title.contains(query, true) || it.instruction.contains(query, true) }
            }
        }
        val ids = matches.take(10).map { it.id }
        if (operation == "list") {
            val count = matches.size
            val more = if (count <= 10) "" else local("下方展示前 10 个。", " Showing the first 10.")
            return ScheduleReply(local("找到 $count 个定时任务。", "Found $count scheduled tasks.") + more, ids)
        }
        val old = if (operation == "create") null else matches.singleOrNull() ?: return ScheduleReply(
            if (matches.isEmpty()) local("请指定要操作的定时任务名称。", "Please specify the scheduled task name.")
            else local("匹配到多个任务，请选择要修改的任务。", "Several tasks match. Select one to change."), ids)
        val timing = field("time")
        val instruction = field("instruction")
        val title = field("title")
        val draft = timing?.let { ScheduleParser.parse(it, now.toLocalDate(), now) }
        if (draft != null && (draft.minute == null || draft.instruction.isNotBlank())) return invalid()
        val timestamp = System.currentTimeMillis()
        val candidate = when (operation) {
            "create" -> Schedule(title ?: instruction?.take(22) ?: return invalid(), instruction ?: return invalid(),
                model, draft?.date?.toEpochDay() ?: return invalid(), draft.minute ?: return invalid(),
                draft.days, subMinuteMillis = draft.subMinuteMillis)
            "pause", "resume" -> requireNotNull(old).copy(enabled = operation == "resume")
            "delete" -> null
            else -> {
                if (timing == null && title == null && instruction == null) return invalid()
                requireNotNull(old).copy(title = title ?: old.title, instruction = instruction ?: old.instruction,
                    startDay = draft?.date?.toEpochDay() ?: old.startDay, minute = draft?.minute ?: old.minute,
                    days = draft?.days?.takeIf { it != 0 } ?: old.days,
                    subMinuteMillis = draft?.subMinuteMillis ?: old.subMinuteMillis)
            }
        }
        val next = candidate?.editedFrom(old, timestamp)
        if (candidate?.enabled == true && next?.enabled != true) return expired()
        val subject = requireNotNull(next ?: old)
        val action = when (operation) {
            "create" -> local("创建", "Create")
            "pause" -> local("暂停", "Pause")
            "resume" -> local("恢复", "Resume")
            "delete" -> local("删除", "Delete")
            else -> local("修改", "Update")
        }
        val heading = if (old != null && old.title != subject.title) "${old.title} → ${subject.title}" else subject.title
        val preview = "$heading\n${describe(subject)}\n\n${subject.instruction}"
        if (call !== direct && !confirm(local("${action}定时任务", "$action scheduled task"), preview)) {
            return ScheduleReply(local("已取消，定时任务没有变动。", "Cancelled. No changes made."), cancelled = true)
        }
        var saved = false
        store.change { state ->
            if (state.plans.find { it.id == subject.id } != old ||
                (next?.nextAt() ?: Long.MAX_VALUE) <= System.currentTimeMillis()) return@change state
            saved = true
            when {
                next == null -> state.copy(plans = state.plans - requireNotNull(old))
                old == null -> state.copy(plans = state.plans + next)
                else -> state.replace(next)
            }
        }
        if (!saved) return fail("任务或执行时间已变化，请重新确认。", "The task or trigger time changed. Please review it again.")
        val note = when {
            store.unavailable.value -> local("系统调度异常，请在定时任务中检查。", " Check the system alarm in Scheduled tasks.")
            next?.enabled != true -> ""
            !store.exact() -> local("未开启精确闹钟，执行可能延迟。", " Exact alarms are off. Execution may be delayed.")
            else -> ""
        }
        val details = if (next?.enabled == true) " ${describe(next)}" else ""
        return ScheduleReply(local("已${action}定时任务。", "$action successful.") + details +
            (if (note.isEmpty()) "" else "\n$note"),
            listOfNotNull(next?.id), changed = true)
    }
}
