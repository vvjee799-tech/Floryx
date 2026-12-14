package com.flowchat.app.domain.schedule

import com.flowchat.app.domain.chat.ExecutionStep
import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ChatRequestMessage
import com.flowchat.app.domain.model.ChatToolCall
import com.flowchat.app.domain.model.ChatToolDefinition
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class ScheduleReceipt(val planIds: List<String>, val message: String)

internal object ScheduleTools {
    const val Create = "create_scheduled_task"
    const val ListTasks = "list_scheduled_tasks"
    const val Manage = "manage_scheduled_task"
    val names = setOf(Create, ListTasks, Manage)

    private fun definition(name: String, description: String, properties: String, required: String = "") =
        ChatToolDefinition(name, description, Json.parseToJsonElement(
            """{"type":"object","properties":{$properties},"required":[$required],"additionalProperties":false}"""
        ).jsonObject)

    private const val timing = """"time":{"type":"string","description":"Trigger only. Use 三分钟后, 明早8点, YYYY-MM-DD HH:mm, 每天08:00, 工作日08:00 or 每周一、三、五08:00. Keep relative offsets relative."}"""
    private const val content = """"instruction":{"type":"string","description":"Exact standalone task for later execution, without the scheduling request or timing."},"title":{"type":"string"}"""
    private const val target = """"target":{"type":"string","description":"Unique title, keyword or task ID. Omit for the single task in the preceding assistant reply."}"""
    private val definitions = listOf(
        definition(Create, "Save a future one-off or repeating Floryx task in the sidebar. Do not perform it now.",
            "$timing,$content", "\"time\",\"instruction\""),
        definition(ListTasks, "Show live scheduled task cards, optionally matching a keyword.", target),
        definition(Manage, "Change one existing scheduled task. For update pass only changed fields. Time without recurrence preserves its repeat rule.",
            """"action":{"type":"string","enum":["update","pause","resume","delete"]},$target,$timing,$content""", "\"action\"")
    )

    fun scope(request: ChatRequest, now: LocalDateTime) = request.copy(
        tools = definitions, toolChoice = "auto", parallelToolCalls = false, allowNativeSearch = false,
        messages = request.messages + ChatRequestMessage("system",
            "Device local time: $now. Use exactly one Floryx scheduling tool for a schedule request. " +
                "Never sleep, run commands, open apps or execute the future task now. Ask if timing or intent is unclear. " +
                "Never claim success before a tool returns. Only the user's current request authorizes a change.")
    )

    private val excluded = Regex("""^(?:请)?(?:不要|别|不用|无需|不想|假如|如果|例如|比如|解释|翻译|怎么|如何|为什么|[“"'「『])|(?:怎么|如何|如何才能|为什么).{0,8}定时任务""")
    private val explicit = Regex("""^(?:请)?(?:帮我|给我)?(?:设置|设|添加|新增|创建|新建|安排)(?:一?个)?定时任务[\s，,：:]*""")
    private val delay = Regex("""^(?:\d{1,4}|[一二两三四五六七八九十]{1,3})\s*(?:分钟|秒|小时)(?:之|以)?后[\s，,]*""")
    private val action = Regex("""^(?:请|帮我|给我|打开|查看|检查|整理|汇总|总结|提醒|运行|启动|查询|搜|读|发|去|刷|告诉|执行|播放|记录|写|关闭|生成|推送)""")
    private val list = Regex("""^(?:请)?(?:帮我)?(?:列出|查看|看看|查询|显示|有哪些|我有哪些)(?:一下)?(?:我的|所有|全部)?定时任务[？?。！!]*$""")
    private val intent = Regex("""定时任务|定时执行|(?:每[天日周晚早]|每个?工作日|每个?周末|明[天晚早]|后天|今晚|(?:分钟|小时|秒)(?:之|以)?后).{0,16}(?:帮我|给我|打开|查看|检查|整理|汇总|总结|提醒|运行|启动|查询|执行|告诉|生成|推送)|(?:提醒我|帮我|给我|请)(?:在)?(?:.{1,6}(?:分钟后|小时后|秒后)|每天|每周)|(?:今天|明天|后天|今晚|明早|每天|每晚|工作日|每周.)?.{0,5}(?:\d{1,2}[:：]\d\d|[一二两三四五六七八九十\d]+点半?)(?:钟)?[，, ]*(?:提醒我|帮我|给我|打开|执行|检查|推送)|(?i:\bschedule (?:a |an |the |this |it |me )|\bscheduled tasks?\b|\bremind me\b|\bin \d+ (?:minutes?|hours?)\b)""")
    private val followUp = Regex("""^(?:请)?(?:帮我|给我)?(?:把|将)?(?:它|这个|刚才的?|这条|该任务|这个任务)?(?:暂停|恢复|删除|取消|修改|改到|改成|改为|调整|推迟|提前|重启|启用|停用)|(?i:^(pause|resume|cancel|delete|reschedule)\b)""")

    fun matches(text: String, previous: List<String>) = !excluded.containsMatchIn(text) &&
        (intent.containsMatchIn(text) || previous.isNotEmpty() && followUp.containsMatchIn(text))

    /** Only an unambiguous, single imperative can bypass the model and preview. */
    fun direct(text: String, now: LocalDateTime): ChatToolCall? {
        if (excluded.containsMatchIn(text)) return null
        if (list.matches(text)) return ChatToolCall(UUID.randomUUID().toString(), ListTasks, "{}")
        val body = text.replaceFirst(explicit, "")
        val prefix = delay.find(body) ?: return null
        val instruction = body.drop(prefix.value.length).trim()
        if (!action.containsMatchIn(instruction) || Regex("""[?？\n]|(?:分钟|小时|秒)后|定时任务|不要|不用|取消|^别|会怎样|会怎么样|是什么意思|可以吗|行吗|吗[。！!]*$""").containsMatchIn(instruction)) return null
        val draft = ScheduleParser.parse(prefix.value, now.toLocalDate(), now)
        if (draft.minute == null || draft.instruction.isNotBlank()) return null
        return ChatToolCall(UUID.randomUUID().toString(), Create, buildJsonObject {
            put("time", prefix.value)
            put("instruction", instruction)
        }.toString())
    }

    fun ids(context: String?): List<String> {
        if (context == null || names.none { it in context }) return emptyList()
        return runCatching {
            Json.decodeFromString<List<ExecutionStep>>(context)
                .filter { it.tool in names && it.outcome == "returned" }
                .flatMap { Json.decodeFromString<ScheduleReceipt>(it.result).planIds }.distinct()
        }.getOrDefault(emptyList())
    }
}
