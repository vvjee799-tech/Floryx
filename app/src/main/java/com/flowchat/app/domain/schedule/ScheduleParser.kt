package com.flowchat.app.domain.schedule

import java.time.LocalDate
import java.time.LocalDateTime

data class ScheduleDraft(val instruction: String, val date: LocalDate, val minute: Int?, val days: Int, val subMinuteMillis: Int = 0)

/** Shared by the editor and chat. Relative times use the original request timestamp. */
object ScheduleParser {
    private val time = Regex("""(?:(凌晨|早上|上午|中午|下午|晚上|傍晚|早|晚)\s*)?(?<!\d)(\d{1,2}|[零一二两三四五六七八九十]{1,3})\s*(?:[:：](\d{1,2})|[点时](半|\d{1,2}|[零一二两三四五六七八九十]{1,3})?分?|(?i:\s*(am|pm)))(?!\d)""")
    private val repeat = Regex("""每个?工作日|工作日|每周末|每个?周末|每天|每日|每晚|每早|每个?星期[一二三四五六日天]|每周[一二三四五六日天](?:[、,，和](?:周)?[一二三四五六日天])*|(?i:\bevery day\b|\bdaily\b|\bweekdays\b|\bweekends\b)""")
    private val relative = Regex("""今天|明天|后天|明早|明晚|今晚|今早|(?i:\btomorrow\b|\btoday\b)""")
    private val weekday = Regex("""(下周|本周|周|星期)([一二三四五六日天])""")
    private val weekdayRange = Regex("""每?(?:周|星期)([一二三四五六日天])\s*[至到\-~]\s*(?:周|星期)?([一二三四五六日天])""")
    private val calendar = Regex("""(?:(\d{4})[年/-])?(\d{1,2})[月/-](\d{1,2})[日号]?""")
    private val offset = Regex("""(?<![\d零一二两三四五六七八九十百千])(\d{1,4}|[一二两三四五六七八九]?十[一二三四五六七八九]?|[一二两三四五六七八九])\s*(分钟|小时|秒)(?:之|以)?后""")

    private fun number(s: String): Int {
        s.toIntOrNull()?.let { return it }
        val text = s.replace('两', '二')
        fun unit(c: Char?) = if (c == null) 0 else "零一二三四五六七八九".indexOf(c)
        return when {
            text == "半" -> 30
            '十' in text -> (if (text.startsWith('十')) 1 else unit(text.first())) * 10 +
                unit(text.substringAfter('十').firstOrNull())
            else -> unit(text.lastOrNull())
        }
    }

    fun parse(input: String, selected: LocalDate, now: LocalDateTime): ScheduleDraft {
        var text = input.trim().replaceFirst(Regex("""^(?:请)?(?:帮我|给我)?(?:设置|设|添加|新增|创建|新建|安排)(?:一?个)?定时任务[\s，,：:]*"""), "")
        fun take(pattern: Regex): String? {
            val match = pattern.find(text) ?: return null
            text = text.removeRange(match.range)
            return match.value
        }
        val delay = offset.find(text)
        if (delay != null) {
            val seconds = number(delay.groupValues[1]).toLong() * when (delay.groupValues[2]) {
                "小时" -> 3600
                "分钟" -> 60
                else -> 1
            }
            val target = now.plusSeconds(seconds)
            return ScheduleDraft(text.removeRange(delay.range).trimStart(' ', '，', ','), target.toLocalDate(),
                target.hour * 60 + target.minute, 0, target.second * 1000 + target.nano / 1_000_000)
        }
        val range = take(weekdayRange)?.let { weekdayRange.matchEntire(it) }
        val frequency = if (range == null) take(repeat)?.lowercase() else null
        val days = if (range != null) {
            val (start, end) = range.destructured
            fun index(value: String) = "一二三四五六日天".indexOf(value) % 7
            val first = index(start)
            (0..(index(end) - first + 7) % 7).fold(0) { mask, offset ->
                mask or (1 shl ((first + offset) % 7))
            }
        } else when (frequency) {
            null -> 0
            "工作日", "每工作日", "每个工作日", "weekdays" -> Weekdays
            "每周末", "每个周末", "weekends" -> Weekends
            "每天", "每日", "每晚", "每早", "every day", "daily" -> Daily
            else -> frequency.replace('天', '日').fold(0) { mask, c ->
                val i = "一二三四五六日".indexOf(c)
                if (i < 0) mask else mask or (1 shl i)
            }
        }
        val today = now.toLocalDate()
        // "晚上八点整理明天的日程" refers to tomorrow in the instruction, not the trigger.
        val prefix = text.take(time.find(text)?.range?.first ?: text.length)
        val relativeDay = if (days == 0 && (relative.find(text)?.range?.first ?: Int.MAX_VALUE) < prefix.length)
            take(relative)?.lowercase() else null
        val specified = if (days == 0 && relativeDay == null && calendar.containsMatchIn(prefix)) take(calendar) else null
        val week = if (days == 0 && relativeDay == null && specified == null && weekday.containsMatchIn(prefix)) take(weekday) else null
        var date = when {
            specified != null -> {
                val (_, year, month, day) = calendar.matchEntire(specified)!!.groupValues
                runCatching {
                    val value = LocalDate.of(year.toIntOrNull() ?: today.year, month.toInt(), day.toInt())
                    if (year.isBlank() && value < today) value.plusYears(1) else value
                }.getOrElse { return ScheduleDraft(input, selected, null, 0) }
            }
            week != null -> {
                val delta = "一二三四五六日".indexOf(week.last().let { if (it == '天') '日' else it }) + 1 - today.dayOfWeek.value
                today.plusDays((delta + if (week.startsWith("下周") || delta < 0) 7 else 0).toLong())
            }
            relativeDay != null -> today.plusDays(when (relativeDay) {
                "明天", "明晚", "明早", "tomorrow" -> 1L
                "后天" -> 2L
                else -> 0L
            })
            else -> maxOf(today, selected)
        }
        val clock = time.find(text)
        val minute = clock?.let {
            val (period, h, m, zhMinute, suffix) = it.destructured
            var hour = number(h)
            if (hour < 12 && (period in setOf("下午", "傍晚", "晚上", "晚") || period == "中午" && hour < 6 ||
                    suffix.equals("pm", true) || frequency == "每晚" || relativeDay in setOf("今晚", "明晚"))) hour += 12
            if (hour == 12 && (period == "凌晨" || suffix.equals("am", true))) hour = 0
            val minutes = number(m.ifBlank { zhMinute })
            if (hour !in 0..23 || minutes !in 0..59) return@let null
            text = text.removeRange(it.range)
            hour * 60 + minutes
        }
        if (minute != null && days == 0 && date == today && relativeDay == null && specified == null &&
            week == null && minute <= now.hour * 60 + now.minute) date = today.plusDays(1)
        return ScheduleDraft(text.trim(' ', '，', ',', '。', '、'), date, minute, days)
    }
}
