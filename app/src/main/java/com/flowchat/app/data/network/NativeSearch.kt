package com.flowchat.app.data.network

import com.flowchat.app.domain.model.ChatRequest
import com.flowchat.app.domain.model.ProviderConfig
import com.flowchat.app.domain.model.ThinkingEffort
import com.flowchat.app.domain.provider.apiHost

/** Hosted tools are advertised on the wire only. They must never enter the local function dispatcher. */
internal enum class NativeSearch(val responsesTool: String? = null) {
    Responses("web_search"), DeepSeekFlash("deepseek_web_search"), Claude, Google, DashScope, GLM
}

private val openAiSearch = Regex("""(?:gpt-[56](?:\.\d+)?(?:-(?:mini|nano|pro|codex|astra|sol|max))*|gpt-4\.1(?:-mini)?|gpt-4o(?:-mini)?|o3(?:-pro)?)(?:-\d{4}-\d{2}-\d{2})?""")
private val grokSearch = Regex("""grok-4(?:[.-].*)?""")
private val claudeSearch = Regex("""claude-(?:(?:opus|sonnet|haiku)-[45]|3-7-sonnet|mythos|fable)(?:[.-].*)?""")
private val geminiMixed = Regex("""gemini-[34](?:\.\d+)?-.*""")
private val dashScopeSearch = Regex("""(?:qwen-(?:plus|flash|max|turbo)|qwen3(?:\.[578])?|qwen4|deepseek-v4(?:\.1)?)(?:-.*)?""")
private val glmSearch = Regex("""glm-[45](?:\.\d+)?(?:-.*)?""")

internal fun ChatRequest.nativeSearch(provider: ProviderConfig): NativeSearch? {
    if (!allowNativeSearch || (toolChoice != null && toolChoice != "auto") ||
        tools.any { it.name == "web_search" || it.name == "deepseek_web_search" }) return null
    val name = model.lowercase().removePrefix("models/")
    return when (provider.apiHost()) {
        "api.openai.com" -> NativeSearch.Responses.takeIf {
            openAiSearch.matches(name) && thinkingEffort != ThinkingEffort.Minimal
        }
        "api.x.ai" -> NativeSearch.Responses.takeIf { grokSearch.matches(name) && "multi-agent" !in name }
        "api.deepseek.com" -> when (name) {
            "deepseek-flash" -> NativeSearch.DeepSeekFlash
            "deepseek-v4-pro" -> NativeSearch.Responses
            else -> null
        }
        "api.anthropic.com" -> NativeSearch.Claude.takeIf { claudeSearch.matches(name) }
        "generativelanguage.googleapis.com" -> NativeSearch.Google.takeIf {
            (geminiMixed.matches(name) || (tools.isEmpty() && name.startsWith("gemini-2.5-"))) &&
                listOf("image", "tts", "audio", "robotics").none { it in name }
        }
        "dashscope.aliyuncs.com", "dashscope-intl.aliyuncs.com", "dashscope-us.aliyuncs.com" ->
            NativeSearch.DashScope.takeIf { dashScopeSearch.matches(name) &&
                listOf("coder", "omni", "embedding", "rerank", "-vl").none { it in name } }
        "open.bigmodel.cn", "api.z.ai" -> NativeSearch.GLM.takeIf { glmSearch.matches(name) }
        else -> null
    }
}

private val rejectionStatus = Regex("""\bHTTP (400|403|422)\b""")
private val searchField = Regex("""web[_ ]?search|google[_ ]?search|enable_search|includeServerSideToolInvocations|server.side tools|built.in tools|联网搜索""", RegexOption.IGNORE_CASE)

internal fun ChatRequest.nativeSearchRejected(provider: ProviderConfig, error: String): Boolean =
    rejectionStatus.containsMatchIn(error) && searchField.containsMatchIn(error) && nativeSearch(provider) != null
