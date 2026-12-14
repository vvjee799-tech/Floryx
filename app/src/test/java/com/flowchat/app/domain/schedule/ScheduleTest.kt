package com.flowchat.app.domain.schedule

import com.flowchat.app.domain.assistant.AssistantModelSelection
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = LocalDateTime.parse("2026-12-14T09:41")
    private val today = now.toLocalDate()
    private val day = today.toEpochDay()
    private val millis = now.atZone(zone).toInstant().toEpochMilli()
    private val plan = Schedule("简报", "整理资讯", AssistantModelSelection("p", "m"), day,
        12 * 60 + 15, Weekdays).scheduleAfter(millis, zone)
    private val due = plan.nextAt(zone)!!
    private val initial = ScheduleBook(listOf(plan))

    @Test fun parsesTheChatExamplesAndKeepsTheInstruction() {
        val draft = ScheduleParser.parse("每个工作日早上 8 点，帮我汇总昨晚的未读邮件，标出需要我回复的。", today, now)
        assertEquals(ScheduleDraft("帮我汇总昨晚的未读邮件，标出需要我回复的", today, 480, Weekdays), draft)
        assertEquals(17 * 60 + 30, ScheduleParser.parse("每周五下午五点半整理周报", today, now).minute)
        assertEquals(21, ScheduleParser.parse("每周一、三、五 16:30 整理文件", today, now).days)
        assertEquals(Weekends, ScheduleParser.parse("每周末上午10点爬山", today, now).days)
        assertEquals(22 * 60, ScheduleParser.parse("每晚十点整理文章", today, now).minute)
        assertEquals(480, ScheduleParser.parse("Weekdays 8 am, summarize my agenda", today, now).minute)
        assertEquals(Weekdays, ScheduleParser.parse("每周一到周五 12:30 写日报", today, now).days)
        assertEquals(ScheduleDraft("整理明天的日程", today, 1200, 0),
            ScheduleParser.parse("晚上八点整理明天的日程", today, now))
        assertEquals(ScheduleDraft("喝水", today.plusDays(1), 480, 0),
            ScheduleParser.parse("明早八点喝水", today, now))
        assertNull(ScheduleParser.parse("2月31号 12:00 提醒我", today, now).minute)
    }

    @Test fun relativeTimeKeepsSecondsAcrossMidnightAndDoesNotScheduleQuestions() {
        val sent = LocalDateTime.parse("2026-12-14T23:59:53.321")
        val example = "设置个定时任务，三分钟后打开抖音刷两个视频并告诉我什么内容"
        val draft = ScheduleParser.parse(example, today, sent)
        assertEquals(ScheduleDraft("打开抖音刷两个视频并告诉我什么内容", today.plusDays(1), 2, 0, 53321), draft)
        val task = plan.copy(startDay = day + 1, days = 0, minute = 2, subMinuteMillis = draft.subMinuteMillis)
        assertEquals(sent.atZone(zone).toInstant().toEpochMilli() + 180000, task.at(day + 1, zone))
        assertEquals(ScheduleTools.Create, ScheduleTools.direct(example, sent)?.name)
        assertEquals(ScheduleTools.ListTasks, ScheduleTools.direct("查看我的定时任务", sent)?.name)
        assertTrue(ScheduleTools.matches("每个工作日早上八点整理新闻", emptyList()))
        assertTrue(ScheduleTools.matches("把它改到十点", listOf("id")))
        for (text in listOf("请不要设置定时任务", "解释定时任务", "怎么创建定时任务", "帮我查明天的天气", "翻译「三分钟后打开抖音」")) {
            assertFalse(text, ScheduleTools.matches(text, emptyList()))
            assertNull(ScheduleTools.direct(text, sent))
        }
        assertNull(ScheduleTools.direct("三分钟后打开抖音会怎样", sent))
    }

    @Test fun honorsSelectedDateUnlessAnotherDateIsExplicit() {
        val later = today.plusDays(3)
        assertEquals(later, ScheduleParser.parse("8:00 读书", later, now).date)
        assertEquals(today.plusDays(1), ScheduleParser.parse("明天上午10点预约", later, now).date)
        assertEquals(today.plusDays(1), ScheduleParser.parse("早上八点出发", today, now).date)
        assertEquals(today.plusDays(7), ScheduleParser.parse("下周一9点开会", today, now).date)
        assertEquals(today.plusDays(10), ScheduleParser.parse("12月24日 20:00 聚餐", today, now).date)
        assertEquals(596, ScheduleParser.parse("15分钟后提醒我", later, now).minute)
        assertNull(ScheduleParser.parse("明天 28:61 检查", today, now).minute)
        assertNull(ScheduleParser.parse("帮我整理笔记", today, now).minute)
    }

    @Test fun duplicateAlarmIsIdempotentEvenAcrossSerialization() {
        assertSame(initial, initial.claim(plan.id, due - 1, zone))
        val claimed = initial.claim(plan.id, due, zone)
        assertEquals(day + 1, claimed.plans.single().nextDay)
        assertEquals(RunStatus.Running, claimed.runs.single().status)
        val restored = Json.decodeFromString<ScheduleBook>(Json.encodeToString(claimed))
        assertEquals(claimed, restored)
        assertSame(restored, restored.claim(plan.id, due, zone))
        assertSame(restored, restored.claim(plan.id, due, zone, manual = true))
        assertEquals(RunStatus.Busy, restored.claim(plan.id, plan.at(day + 1, zone), zone).runs.first().status)
    }

    @Test fun skipAndManualRunsNeverConsumeTheWrongOccurrence() {
        val skipped = initial.claim(plan.id, millis, zone, skip = true)
        assertEquals(RunStatus.Skipped, skipped.runs.single().status)
        assertFalse(skipped.plans.single().planned(day))
        assertTrue(skipped.plans.single().planned(day + 1))
        val afterSkip = skipped.plans.single()
        assertEquals(day + 1, afterSkip.copy(title = "改名").editedFrom(afterSkip, millis).nextDay)
        assertEquals(plan, initial.claim(plan.id, millis, zone, manual = true).plans.single())
        val once = plan.copy(days = 0)
        val ended = ScheduleBook(listOf(once)).claim(once.id, due, zone).plans.single()
        assertFalse(ended.enabled)
        assertNull(ended.nextAt(zone))
        assertNull(plan.copy(enabled = false).scheduleAfter(millis, zone).nextDay)
    }

    @Test fun delayedWakeDoesNotReplayABacklogAndFridayAdvancesToMonday() {
        val friday = plan.at(day + 4, zone)
        val missed = initial.claim(plan.id, friday + GraceMillis + 1, zone)
        assertEquals(RunStatus.Missed, missed.runs.single().status)
        assertEquals(day + 7, missed.plans.single().nextDay)
        assertEquals(day + 7, plan.scheduleAfter(friday, zone).nextDay)
        assertEquals(RunStatus.Running, initial.claim(plan.id, due + GraceMillis, zone).runs.single().status)
        val reboot = initial.claim(plan.id, friday + 60_000L, zone)
        assertEquals(listOf(RunStatus.Running, RunStatus.Missed), reboot.runs.map { it.status })
        assertEquals(friday, reboot.runs.first().plannedAt)
        assertEquals(day + 7, reboot.plans.single().nextDay)
    }

    @Test fun dstOverlapFiresOnceAndSpringGapMovesForward() {
        val ny = ZoneId.of("America/New_York")
        val fall = java.time.LocalDate.parse("2026-11-01").toEpochDay()
        val spring = java.time.LocalDate.parse("2026-03-08").toEpochDay()
        val daily = plan.copy(days = Daily, minute = 90, startDay = spring)
        assertEquals(fall + 1, daily.scheduleAfter(daily.at(fall, ny), ny).nextDay)
        val gap = daily.copy(minute = 150)
        assertEquals(3, java.time.Instant.ofEpochMilli(gap.at(spring, ny)).atZone(ny).hour)
        assertNotEquals(plan.nextAt(zone), plan.nextAt(ny))
    }
}
