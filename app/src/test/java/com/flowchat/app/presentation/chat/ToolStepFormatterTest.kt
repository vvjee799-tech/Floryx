package com.flowchat.app.presentation.chat

import com.flowchat.app.domain.device.DeviceBounds
import com.flowchat.app.domain.device.DeviceScreenSnapshot
import com.flowchat.app.domain.device.DeviceUiElement
import com.flowchat.app.domain.model.ToolStepStatus
import com.flowchat.app.domain.terminal.TerminalToolDefinitions
import com.flowchat.app.domain.tools.AgentToolDefinitions
import com.flowchat.app.domain.workspace.WorkspaceToolDefinitions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolStepFormatterTest {
    private fun screen(
        packageName: String = "com.vivo.notes",
        sensitive: Boolean = false,
        elements: List<DeviceUiElement> = emptyList()
    ) = DeviceScreenSnapshot(
        packageName = packageName,
        activityName = "MainActivity",
        elements = elements,
        sensitive = sensitive
    )

    private fun element(
        index: Int,
        text: String? = null,
        desc: String? = null,
        hint: String? = null,
        resourceId: String? = null,
        password: Boolean = false,
        focused: Boolean = false
    ) = DeviceUiElement(
        index = index,
        className = "android.widget.Button",
        text = text,
        contentDescription = desc,
        resourceId = resourceId,
        bounds = DeviceBounds(0, 0, 100, 100),
        clickable = true,
        editable = false,
        scrollable = false,
        enabled = true,
        password = password,
        focused = focused,
        hint = hint
    )

    @Test
    fun formatsOpenAppAndTapControlsWithSemanticLabels() {
        val currentScreen = screen(
            elements = listOf(
                element(index = 3, text = "新建笔记"),
                element(index = 4, desc = "更多操作按钮"),
                element(index = 5, resourceId = "com.vivo.notes:id/btn_save")
            )
        )
        val ctx = ToolFormatContext(
            latestScreen = currentScreen,
            packageLabelResolver = { if (it == "com.vivo.notes") "原子笔记" else null },
            chinese = true
        )

        assertEquals(
            "正在打开「原子笔记」…",
            ToolStepFormatter.format(AgentToolDefinitions.OpenAppToolName, """{"app_name":"原子笔记"}""", ToolStepStatus.Running, ctx)
        )
        assertEquals(
            "已打开「原子笔记」",
            ToolStepFormatter.format(AgentToolDefinitions.OpenAppToolName, """{"app_name":"notes"}""", ToolStepStatus.Success, ctx.copy(resolvedAppLabel = "原子笔记"))
        )
        assertEquals(
            "未能打开「不存在的笔记」",
            ToolStepFormatter.format(AgentToolDefinitions.OpenAppToolName, """{"app_name":"不存在的笔记"}""", ToolStepStatus.Failed, ctx)
        )

        assertEquals(
            "正在点击「新建笔记」…",
            ToolStepFormatter.format(AgentToolDefinitions.TapUiElementToolName, """{"screen_id":"s","index":3,"long_press":false}""", ToolStepStatus.Running, ctx)
        )
        assertEquals(
            "已长按「更多操作按钮」",
            ToolStepFormatter.format(AgentToolDefinitions.TapUiElementToolName, """{"screen_id":"s","index":4,"long_press":true}""", ToolStepStatus.Success, ctx)
        )
        assertEquals(
            "已点击「btn_save」",
            ToolStepFormatter.format(AgentToolDefinitions.TapUiElementToolName, """{"screen_id":"s","index":5,"long_press":false}""", ToolStepStatus.Success, ctx)
        )
        assertEquals(
            "正在读取「原子笔记」页面…",
            ToolStepFormatter.format(AgentToolDefinitions.ObserveScreenToolName, "{}", ToolStepStatus.Running, ctx)
        )
    }

    @Test
    fun truncatesNormalTextAndRedactsSensitiveInputs() {
        val normalScreen = screen(elements = listOf(element(index = 1, hint = "笔记正文")))
        val normalCtx = ToolFormatContext(latestScreen = normalScreen, chinese = true)
        val longInput = """{"screen_id":"s","index":1,"text":"周三待办：下午三点开项目评审会并整理纪要"}"""
        val normalFormatted = ToolStepFormatter.format(AgentToolDefinitions.InputTextToolName, longInput, ToolStepStatus.Success, normalCtx)
        assertEquals("已输入「周三待办：下午三点开项目评审…」", normalFormatted)
        assertFalse(normalFormatted.contains("整理纪要"))

        val passwordScreen = screen(elements = listOf(element(index = 2, hint = "请输入密码", password = true)))
        val passwordFormatted = ToolStepFormatter.format(
            AgentToolDefinitions.InputTextToolName,
            """{"screen_id":"s","index":2,"text":"MySecret123"}""",
            ToolStepStatus.Success,
            ToolFormatContext(latestScreen = passwordScreen, chinese = true)
        )
        assertEquals("已输入敏感内容", passwordFormatted)
        assertFalse(passwordFormatted.contains("MySecret123"))

        val tokenFormatted = ToolStepFormatter.format(
            AgentToolDefinitions.PasteFocusedTextToolName,
            """{"screen_id":"s","text":"sk-proj1234567890abcdef"}""",
            ToolStepStatus.Running,
            normalCtx
        )
        assertEquals("正在粘贴敏感内容…", tokenFormatted)
        assertFalse(tokenFormatted.contains("sk-proj"))
    }

    @Test
    fun formatsCommandsWorkspaceAndEnglishLabelsCleanly() {
        val redactedCmd = ToolStepFormatter.format(
            TerminalToolDefinitions.Run,
            """{"command":"curl -H Authorization: Bearer secret123 https://api.test","environment":"linux"}""",
            ToolStepStatus.Running,
            ToolFormatContext(chinese = true)
        )
        assertFalse(redactedCmd.contains("secret123"))

        assertEquals(
            "已写入「todo.md」",
            ToolStepFormatter.format(WorkspaceToolDefinitions.Write, """{"path":"notes/todo.md","content":"hi"}""", ToolStepStatus.Success, ToolFormatContext(chinese = true))
        )
        assertEquals(
            "Opening \"Notes\"...",
            ToolStepFormatter.format(AgentToolDefinitions.OpenAppToolName, """{"app_name":"Notes"}""", ToolStepStatus.Running, ToolFormatContext(chinese = false))
        )
    }
}
