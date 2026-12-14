package com.flowchat.app.domain.schedule

import com.flowchat.app.domain.assistant.AssistantModelSelection
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.serialization.Serializable

const val Daily = 127
const val Weekdays = 31
const val Weekends = 96
const val GraceMillis = 10 * 60_000L

// Bit zero is Monday. Zero means a single occurrence on startDay.
// Persist a local date, so the wall clock follows the device across time zones.
@Serializable
data class Schedule(
    val title: String,
    val instruction: String,
    val model: AssistantModelSelection,
    val startDay: Long,
    val minute: Int,
    val days: Int,
    val notify: Boolean = true,
    val id: String = UUID.randomUUID().toString(),
    val enabled: Boolean = true,
    val nextDay: Long? = null,
    val subMinuteMillis: Int = 0
) {
    init { require(minute in 0..1439 && days in 0..Daily && subMinuteMillis in 0..59_999) }

    fun at(day: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDate.ofEpochDay(day).atTime(LocalTime.of(minute / 60, minute % 60))
            .atZone(zone).toInstant().toEpochMilli() + subMinuteMillis

    fun nextAt(zone: ZoneId = ZoneId.systemDefault()) = nextDay?.takeIf { enabled }?.let { at(it, zone) }

    fun matches(day: Long) = day >= startDay && if (days == 0) day == startDay
        else days and (1 shl (LocalDate.ofEpochDay(day).dayOfWeek.value - 1)) != 0

    fun planned(day: Long) = enabled && nextDay != null && day >= nextDay && matches(day)

    fun editedFrom(original: Schedule?, now: Long): Schedule {
        // Changes to the instruction or model must not undo a deliberate skip.
        if (original != null && original.enabled == enabled && original.days == days &&
            original.startDay == startDay && original.minute == minute && original.subMinuteMillis == subMinuteMillis) return copy(nextDay = original.nextDay)
        return scheduleAfter(now)
    }

    fun scheduleAfter(now: Long, zone: ZoneId = ZoneId.systemDefault(), floor: Long = startDay): Schedule {
        if (!enabled) return copy(nextDay = null)
        val first = maxOf(startDay, floor, Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay())
        val next = (first..first + 7).firstOrNull { matches(it) && at(it, zone) > now }
        return copy(nextDay = next, enabled = next != null)
    }
}

@Serializable
enum class RunStatus {
    Running, Completed, Review, Waiting, Stopped, Failed, Blocked, ModelUnavailable,
    Skipped, Missed, Interrupted, Busy, Locked
}

@Serializable
data class ScheduleRun(
    val planId: String,
    val title: String,
    val plannedAt: Long,
    val startedAt: Long,
    val status: RunStatus,
    val id: String = UUID.randomUUID().toString(),
    val owner: String? = null,
    val manual: Boolean = false
)

@Serializable
data class ScheduleBook(val plans: List<Schedule> = emptyList(), val runs: List<ScheduleRun> = emptyList()) {
    fun record(run: ScheduleRun): ScheduleBook {
        val updated = listOf(run) + runs.filterNot { it.id == run.id }
        return copy(runs = updated.filterIndexed { index, item -> index < 200 || item.status == RunStatus.Running })
    }

    fun replace(plan: Schedule) = copy(plans = plans.map { if (it.id == plan.id) plan else it })

    // Claim before dispatch. A repeated broadcast or a process restart must never replay an action.
    fun claim(id: String, now: Long, zone: ZoneId, manual: Boolean = false, skip: Boolean = false): ScheduleBook {
        val plan = plans.find { it.id == id } ?: return this
        var due = if (manual) now else plan.nextAt(zone) ?: return this
        if (!manual && !skip && due > now) return this
        // The phone may have been off for days. Coalesce older misses but allow today's
        // occurrence if it is still within the normal delivery window.
        var base = this
        if (!manual && !skip && now - due > GraceMillis && plan.days != 0) {
            val recent = plan.scheduleAfter(now - GraceMillis - 1, zone, requireNotNull(plan.nextDay) + 1)
                .nextAt(zone)
            if (recent != null && recent <= now) {
                base = record(ScheduleRun(id, plan.title, due, now, RunStatus.Missed))
                due = recent
            }
        }
        val busy = runs.any { it.planId == id && it.status == RunStatus.Running }
        if (manual && busy) return this
        val status = when {
            skip -> RunStatus.Skipped
            now - due > GraceMillis -> RunStatus.Missed
            busy -> RunStatus.Busy
            else -> RunStatus.Running
        }
        val advanced = if (manual) this else base.replace(plan.scheduleAfter(now, zone, requireNotNull(plan.nextDay) + 1))
        return advanced.record(ScheduleRun(id, plan.title, due, now, status, manual = manual))
    }
}
