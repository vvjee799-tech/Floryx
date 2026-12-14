package com.flowchat.app.presentation.chat

import com.flowchat.app.domain.chat.AttachmentTools
import com.flowchat.app.domain.chat.TaskContextTools
import com.flowchat.app.domain.chat.TaskEffectRegistry
import com.flowchat.app.domain.device.CalendarEventSave
import com.flowchat.app.domain.device.CalendarTimeEdit
import com.flowchat.app.domain.device.DeviceScreenSnapshot
import com.flowchat.app.domain.device.DeviceUiElement
import com.flowchat.app.domain.device.PublicAppActions
import com.flowchat.app.domain.model.ToolStepStatus
import com.flowchat.app.domain.terminal.TerminalToolDefinitions
import com.flowchat.app.domain.tools.AgentToolDefinitions
import com.flowchat.app.domain.workspace.WorkspaceToolDefinitions
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class ToolFormatContext(
    val latestScreen: DeviceScreenSnapshot? = null,
    val resultScreen: DeviceScreenSnapshot? = null,
    val resolvedAppLabel: String? = null,
    val packageLabelResolver: (String) -> String? = { null },
    val chinese: Boolean = true
)

internal object ToolStepFormatter {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MaxLabelLength = 14
    private const val MaxCommandLength = 18
    private const val MaxNotificationLength = 48

    private val sensitiveFieldKeywords = listOf(
        "password", "passwd", "pwd", "passcode", "pin", "otp", "token", "secret",
        "apikey", "api_key", "captcha", "verify_code", "cvv", "cvc",
        "密码", "口令", "验证码", "支付", "银行卡", "身份证"
    )
    private val secretValueRegex = Regex(
        """(sk-[A-Za-z0-9]{10,}|AIza[A-Za-z0-9_\-]{16,}|ghp_[A-Za-z0-9]{16,}|Bearer\s+\S+)""",
        RegexOption.IGNORE_CASE
    )
    private val commandRedactRegex = Regex(
        """((?:--?(?:password|passwd|pwd|token|secret|api[-_]?key)|Authorization\s*:|API_KEY\s*=|TOKEN\s*=)\s*[=:]?\s*)\S+""",
        RegexOption.IGNORE_CASE
    )

    fun format(
        toolName: String,
        argumentsJson: String,
        status: ToolStepStatus,
        context: ToolFormatContext = ToolFormatContext()
    ): String {
        val baseName = toolName.substringBefore(':')
        val args = parseObject(argumentsJson)
        return if (context.chinese) {
            formatChinese(baseName, toolName, args, status, context)
        } else {
            formatEnglish(baseName, toolName, args, status, context)
        }
    }

    fun sanitizeForNotification(summary: String): String {
        val singleLine = summary.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= MaxNotificationLength) singleLine
        else singleLine.take(MaxNotificationLength - 1) + "…"
    }

    private fun formatChinese(
        baseName: String,
        rawToolName: String,
        args: JsonObject?,
        status: ToolStepStatus,
        context: ToolFormatContext
    ): String = when (baseName) {
        AgentToolDefinitions.OpenAppToolName -> {
            val label = (if (status == ToolStepStatus.Success) context.resolvedAppLabel else null)
                ?: args.string("app_name")
                ?: rawToolName.substringAfter(':', "").takeIf { it.isNotBlank() }
            if (label != null) phraseZh(status, "打开「${clip(label)}」") else phraseZh(status, "打开应用")
        }
        AgentToolDefinitions.ForceStopAppToolName -> {
            val label = args.string("app_name") ?: rawToolName.substringAfter(':', "").takeIf { it.isNotBlank() }
            if (label != null) phraseZh(status, "停止「${clip(label)}」") else phraseZh(status, "停止应用")
        }
        AgentToolDefinitions.TapUiElementToolName -> {
            val index = args.int("index")
            val longPress = args.boolean("long_press") == true
            val verb = if (longPress) "长按" else "点击"
            val element = index?.let { idx -> context.latestScreen?.elements?.firstOrNull { it.index == idx } }
            val label = element?.extractLabel()
            when {
                label != null -> phraseZh(status, "$verb「${clip(label)}」")
                index != null -> phraseZh(status, "${verb}控件 #$index")
                else -> phraseZh(status, "${verb}页面控件")
            }
        }
        AgentToolDefinitions.TapUiTargetToolName -> {
            val target = args?.get("target") as? JsonObject
            val label = target.string("text")
                ?: target.string("description")
                ?: target.string("resource_id")?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            if (label != null) phraseZh(status, "点击「${clip(label)}」") else phraseZh(status, "点击目标控件")
        }
        AgentToolDefinitions.TapVisualTargetToolName -> {
            val desc = args.string("target_description")
            val verb = if (args.boolean("long_press") == true) "长按" else "点击"
            if (desc != null) phraseZh(status, "$verb「${clip(desc)}」") else phraseZh(status, "${verb}画面目标")
        }
        AgentToolDefinitions.InputTextToolName -> {
            val index = args.int("index")
            val element = index?.let { idx -> context.latestScreen?.elements?.firstOrNull { it.index == idx } }
            val text = args.string("text").orEmpty()
            if (isSensitiveInput(text, element, context.latestScreen)) {
                phraseZh(status, "输入敏感内容")
            } else {
                val preview = normalizePreview(text)
                if (preview.isNotEmpty()) phraseZh(status, "输入「$preview」") else phraseZh(status, "填写文字")
            }
        }
        AgentToolDefinitions.PasteFocusedTextToolName -> {
            val text = args.string("text").orEmpty()
            val focused = context.latestScreen?.elements?.firstOrNull { it.focused }
            if (isSensitiveInput(text, focused, context.latestScreen)) {
                phraseZh(status, "粘贴敏感内容")
            } else {
                val preview = normalizePreview(text)
                if (preview.isNotEmpty()) phraseZh(status, "粘贴「$preview」") else phraseZh(status, "粘贴文字")
            }
        }
        AgentToolDefinitions.ObserveScreenToolName -> {
            val appName = resolveScreenAppLabel(context)
            if (appName != null) phraseZh(status, "读取「${clip(appName)}」页面") else phraseZh(status, "读取当前页面")
        }
        AgentToolDefinitions.WaitForScreenToolName -> {
            val condition = args?.get("condition") as? JsonObject
            val elem = condition?.get("element") as? JsonObject
            val target = elem.string("text")
                ?: elem.string("description")
                ?: condition.string("package_name")?.let { pkg -> context.packageLabelResolver(pkg) ?: pkg.substringAfterLast('.') }
            if (target != null) phraseZh(status, "等待「${clip(target)}」") else phraseZh(status, "等待页面加载")
        }
        AgentToolDefinitions.ScrollContainerToolName,
        AgentToolDefinitions.SwipeScreenToolName -> {
            val dir = directionZh(args.string("direction"))
            val target = (args?.get("target") as? JsonObject)?.let { it.string("text") ?: it.string("description") }
            when {
                dir != null && target != null -> phraseZh(status, "${dir}滑动查找「${clip(target)}」")
                dir != null -> phraseZh(status, "${dir}滑动页面")
                else -> phraseZh(status, "滑动页面")
            }
        }
        AgentToolDefinitions.DragUiElementToolName -> phraseZh(status, "拖拽页面控件")
        AgentToolDefinitions.DoubleTapUiElementToolName -> {
            val index = args.int("index")
            val label = index?.let { idx -> context.latestScreen?.elements?.firstOrNull { it.index == idx } }?.extractLabel()
            if (label != null) phraseZh(status, "双击「${clip(label)}」") else phraseZh(status, "双击控件")
        }
        AgentToolDefinitions.AdjustRangeToolName -> phraseZh(status, "调整滑块数值")
        AgentToolDefinitions.SetTextSelectionToolName -> phraseZh(status, "调整光标选区")
        AgentToolDefinitions.PerformEditorActionToolName -> {
            val label = args.string("expected_label")
            if (label != null) phraseZh(status, "执行「${clip(label)}」") else phraseZh(status, "执行输入操作")
        }
        AgentToolDefinitions.PressBackToolName -> phraseZh(status, "返回上一页")
        AgentToolDefinitions.PressHomeToolName -> phraseZh(status, "回到桌面")
        AgentToolDefinitions.WebSearchToolName -> {
            val query = args.string("query")
            if (query != null) phraseZh(status, "搜索「${clip(query)}」") else phraseZh(status, "联网搜索")
        }
        AgentToolDefinitions.AppUsageSummaryToolName -> phraseZh(status, "查看应用使用情况")
        AgentToolDefinitions.RecentAppActivityToolName -> phraseZh(status, "查看最近应用活动")
        AgentToolDefinitions.DeviceStatusToolName -> phraseZh(status, "查看设备状态")
        com.flowchat.app.domain.schedule.ScheduleTools.Create -> phraseZh(status, "创建定时任务")
        com.flowchat.app.domain.schedule.ScheduleTools.ListTasks -> phraseZh(status, "查看定时任务")
        com.flowchat.app.domain.schedule.ScheduleTools.Manage -> phraseZh(status, "管理定时任务")
        AgentToolDefinitions.DeviceTimeToolName -> phraseZh(status, "查看当前时间")
        AgentToolDefinitions.ForegroundAppToolName -> phraseZh(status, "查看当前应用")
        AgentToolDefinitions.SetBrightnessToolName -> {
            val pct = args.int("percent")
            if (pct != null) phraseZh(status, "调整亮度至 $pct%") else phraseZh(status, "调整屏幕亮度")
        }
        AgentToolDefinitions.SetMediaVolumeToolName -> {
            val pct = args.int("percent")
            if (pct != null) phraseZh(status, "调整音量至 $pct%") else phraseZh(status, "调整媒体音量")
        }
        PublicAppActions.Dialer -> phraseZh(status, "打开拨号界面")
        PublicAppActions.Calendar -> {
            val title = args.string("title")
            if (title != null) phraseZh(status, "填写日程「${clip(title)}」") else phraseZh(status, "打开日程编辑")
        }
        CalendarEventSave.ToolName -> {
            val title = args.string("title")
            if (title != null) phraseZh(status, "保存日程「${clip(title)}」") else phraseZh(status, "保存日程")
        }
        CalendarTimeEdit.ToolName -> phraseZh(status, "修改日程时间")
        TaskEffectRegistry.VerifyToolName -> phraseZh(status, "核验操作结果")
        TaskContextTools.Read -> phraseZh(status, "回读历史记录")
        AttachmentTools.Read -> phraseZh(status, "读取附件")
        TerminalToolDefinitions.Run -> {
            val cmd = args.string("command")?.let(::sanitizeCommand)
            if (cmd != null) phraseZh(status, "运行命令「$cmd」") else phraseZh(status, "运行命令")
        }
        TerminalToolDefinitions.Status -> phraseZh(status, "检查命令环境")
        TerminalToolDefinitions.Read -> phraseZh(status, "查看命令输出")
        TerminalToolDefinitions.Stop -> phraseZh(status, "停止命令")
        WorkspaceToolDefinitions.Status -> phraseZh(status, "检查工作区")
        WorkspaceToolDefinitions.ListFiles -> phraseZh(status, "查看文件列表")
        WorkspaceToolDefinitions.Read -> workspaceFilePhraseZh(status, "读取", args)
        WorkspaceToolDefinitions.Stat -> workspaceFilePhraseZh(status, "查看", args)
        WorkspaceToolDefinitions.Search -> {
            val query = args.string("query")
            if (query != null) phraseZh(status, "搜索「${clip(query)}」") else phraseZh(status, "搜索工作区")
        }
        WorkspaceToolDefinitions.Write -> workspaceFilePhraseZh(status, "写入", args)
        WorkspaceToolDefinitions.Rename -> workspaceFilePhraseZh(status, "重命名", args)
        WorkspaceToolDefinitions.Import -> workspaceFilePhraseZh(status, "准备处理", args)
        WorkspaceToolDefinitions.Publish -> workspaceFilePhraseZh(status, "保存", args)
        WorkspaceToolDefinitions.InspectExecution -> phraseZh(status, "查看执行目录")
        WorkspaceToolDefinitions.AnswerCompatibility -> phraseZh(status, "整理兼容性结论")
        else -> phraseZh(status, "执行 $baseName")
    }

    private fun formatEnglish(
        baseName: String,
        rawToolName: String,
        args: JsonObject?,
        status: ToolStepStatus,
        context: ToolFormatContext
    ): String = when (baseName) {
        com.flowchat.app.domain.schedule.ScheduleTools.Create -> phraseEn(status, "creating a scheduled task", "create a scheduled task")
        com.flowchat.app.domain.schedule.ScheduleTools.ListTasks -> phraseEn(status, "listing scheduled tasks", "list scheduled tasks")
        com.flowchat.app.domain.schedule.ScheduleTools.Manage -> phraseEn(status, "managing a scheduled task", "manage a scheduled task")
        AgentToolDefinitions.OpenAppToolName -> {
            val label = (if (status == ToolStepStatus.Success) context.resolvedAppLabel else null)
                ?: args.string("app_name")
                ?: rawToolName.substringAfter(':', "").takeIf { it.isNotBlank() }
            if (label != null) phraseEn(status, "opening \"${clip(label)}\"", "open \"${clip(label)}\"")
            else phraseEn(status, "opening app", "open app")
        }
        AgentToolDefinitions.ForceStopAppToolName -> {
            val label = args.string("app_name") ?: rawToolName.substringAfter(':', "").takeIf { it.isNotBlank() }
            if (label != null) phraseEn(status, "stopping \"${clip(label)}\"", "stop \"${clip(label)}\"")
            else phraseEn(status, "stopping app", "stop app")
        }
        AgentToolDefinitions.TapUiElementToolName -> {
            val index = args.int("index")
            val longPress = args.boolean("long_press") == true
            val label = index?.let { idx -> context.latestScreen?.elements?.firstOrNull { it.index == idx } }?.extractLabel()
            val ing = if (longPress) "long-pressing" else "tapping"
            val base = if (longPress) "long-press" else "tap"
            when {
                label != null -> phraseEn(status, "$ing \"${clip(label)}\"", "$base \"${clip(label)}\"")
                index != null -> phraseEn(status, "$ing control #$index", "$base control #$index")
                else -> phraseEn(status, "$ing control", "$base control")
            }
        }
        AgentToolDefinitions.TapUiTargetToolName -> {
            val target = args?.get("target") as? JsonObject
            val label = target.string("text") ?: target.string("description")
                ?: target.string("resource_id")?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            if (label != null) phraseEn(status, "tapping \"${clip(label)}\"", "tap \"${clip(label)}\"")
            else phraseEn(status, "tapping target", "tap target")
        }
        AgentToolDefinitions.TapVisualTargetToolName -> {
            val desc = args.string("target_description")
            if (desc != null) phraseEn(status, "tapping \"${clip(desc)}\"", "tap \"${clip(desc)}\"")
            else phraseEn(status, "tapping visual target", "tap visual target")
        }
        AgentToolDefinitions.InputTextToolName -> {
            val index = args.int("index")
            val element = index?.let { idx -> context.latestScreen?.elements?.firstOrNull { it.index == idx } }
            val text = args.string("text").orEmpty()
            if (isSensitiveInput(text, element, context.latestScreen)) {
                phraseEn(status, "entering sensitive text", "enter sensitive text")
            } else {
                val preview = normalizePreview(text)
                if (preview.isNotEmpty()) phraseEn(status, "entering \"$preview\"", "enter \"$preview\"")
                else phraseEn(status, "entering text", "enter text")
            }
        }
        AgentToolDefinitions.PasteFocusedTextToolName -> {
            val text = args.string("text").orEmpty()
            val focused = context.latestScreen?.elements?.firstOrNull { it.focused }
            if (isSensitiveInput(text, focused, context.latestScreen)) {
                phraseEn(status, "pasting sensitive text", "paste sensitive text")
            } else {
                val preview = normalizePreview(text)
                if (preview.isNotEmpty()) phraseEn(status, "pasting \"$preview\"", "paste \"$preview\"")
                else phraseEn(status, "pasting text", "paste text")
            }
        }
        AgentToolDefinitions.ObserveScreenToolName -> {
            val appName = resolveScreenAppLabel(context)
            if (appName != null) phraseEn(status, "reading \"${clip(appName)}\" screen", "read \"${clip(appName)}\" screen")
            else phraseEn(status, "reading current screen", "read current screen")
        }
        AgentToolDefinitions.WaitForScreenToolName -> {
            val condition = args?.get("condition") as? JsonObject
            val elem = condition?.get("element") as? JsonObject
            val target = elem.string("text") ?: elem.string("description")
            if (target != null) phraseEn(status, "waiting for \"${clip(target)}\"", "wait for \"${clip(target)}\"")
            else phraseEn(status, "waiting for screen", "wait for screen")
        }
        AgentToolDefinitions.ScrollContainerToolName,
        AgentToolDefinitions.SwipeScreenToolName -> {
            val dir = args.string("direction")
            if (dir != null) phraseEn(status, "scrolling $dir", "scroll $dir")
            else phraseEn(status, "scrolling screen", "scroll screen")
        }
        AgentToolDefinitions.PerformEditorActionToolName -> {
            val label = args.string("expected_label")
            if (label != null) phraseEn(status, "running \"$label\"", "run \"$label\"")
            else phraseEn(status, "submitting input", "submit input")
        }
        AgentToolDefinitions.PressBackToolName -> phraseEn(status, "going back", "go back")
        AgentToolDefinitions.PressHomeToolName -> phraseEn(status, "returning Home", "return Home")
        AgentToolDefinitions.WebSearchToolName -> {
            val query = args.string("query")
            if (query != null) phraseEn(status, "searching \"${clip(query)}\"", "search \"${clip(query)}\"")
            else phraseEn(status, "searching the web", "search the web")
        }
        TerminalToolDefinitions.Run -> {
            val cmd = args.string("command")?.let(::sanitizeCommand)
            if (cmd != null) phraseEn(status, "running \"$cmd\"", "run \"$cmd\"")
            else phraseEn(status, "running command", "run command")
        }
        else -> phraseEn(status, "running $baseName", "run $baseName")
    }

    private fun phraseZh(status: ToolStepStatus, action: String): String = when (status) {
        ToolStepStatus.Running -> "正在$action…"
        ToolStepStatus.Success -> "已$action"
        ToolStepStatus.Failed -> "未能$action"
        ToolStepStatus.Cancelled -> "已取消$action"
    }

    private fun phraseEn(status: ToolStepStatus, gerund: String, base: String): String = when (status) {
        ToolStepStatus.Running -> "${gerund.replaceFirstChar { it.uppercaseChar() }}..."
        ToolStepStatus.Success -> "Finished $gerund"
        ToolStepStatus.Failed -> "Could not $base"
        ToolStepStatus.Cancelled -> "Cancelled $gerund"
    }

    private fun workspaceFilePhraseZh(status: ToolStepStatus, verb: String, args: JsonObject?): String {
        val fileName = args.string("path")?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        return if (fileName != null) phraseZh(status, "$verb「${clip(fileName)}」") else phraseZh(status, "${verb}文件")
    }

    private fun resolveScreenAppLabel(context: ToolFormatContext): String? {
        val pkg = (context.resultScreen ?: context.latestScreen)?.packageName?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        return context.packageLabelResolver(pkg)?.takeIf { it.isNotBlank() }
    }

    private fun isSensitiveInput(
        text: String,
        element: DeviceUiElement?,
        screen: DeviceScreenSnapshot?
    ): Boolean {
        if (screen?.sensitive == true) return true
        if (element?.password == true) return true
        val metadata = listOfNotNull(element?.text, element?.contentDescription, element?.hint, element?.resourceId)
            .joinToString(" ")
        if (metadata.isNotBlank() && sensitiveFieldKeywords.any { metadata.contains(it, ignoreCase = true) }) {
            return true
        }
        if (secretValueRegex.containsMatchIn(text)) return true
        return false
    }

    private fun sanitizeCommand(raw: String): String {
        val firstLine = raw.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val redacted = commandRedactRegex.replace(firstLine) { "${it.groupValues[1]}***" }
            .let { secretValueRegex.replace(it, "***") }
        return clip(redacted, MaxCommandLength)
    }

    private fun DeviceUiElement.extractLabel(): String? =
        text?.trim()?.takeIf { it.isNotEmpty() }
            ?: contentDescription?.trim()?.takeIf { it.isNotEmpty() }
            ?: hint?.trim()?.takeIf { it.isNotEmpty() }
            ?: resourceId?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }

    private fun normalizePreview(text: String): String {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        return clip(normalized, MaxLabelLength)
    }

    private fun clip(value: String, limit: Int = MaxLabelLength): String {
        val clean = value.replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= limit) clean else clean.take(limit) + "…"
    }

    private fun directionZh(direction: String?): String? = when (direction?.lowercase()) {
        "up" -> "向上"
        "down" -> "向下"
        "left" -> "向左"
        "right" -> "向右"
        "forward" -> "向前"
        "backward" -> "向后"
        else -> null
    }

    private fun parseObject(raw: String): JsonObject? =
        raw.takeIf { it.isNotBlank() }?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }

    private fun JsonObject?.string(key: String): String? =
        this?.get(key)?.let { it as? kotlinx.serialization.json.JsonPrimitive }
            ?.takeIf { it.isString }
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun JsonObject?.int(key: String): Int? =
        this?.get(key)?.jsonPrimitive?.intOrNull

    private fun JsonObject?.boolean(key: String): Boolean? =
        this?.get(key)?.jsonPrimitive?.booleanOrNull
}
