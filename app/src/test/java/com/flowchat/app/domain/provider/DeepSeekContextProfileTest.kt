package com.flowchat.app.domain.provider

import com.flowchat.app.data.network.toOpenAiRequest
import com.flowchat.app.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class DeepSeekContextProfileTest {
    private val provider = ProviderConfig(displayName = "Custom", baseUrl = "https://api.deepseek.com", defaultModel = "ignored")
    private val request = ChatRequest("deepseek-flash", listOf(ChatRequestMessage("user", "hello")), 0.7, 1.0, null)

    @Test fun knownModelsAndOfficialPathsAreRecognizedWithoutUsingDisplayNames() {
        for (model in listOf("deepseek-flash", "deepseek-v4-pro", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp",
            "deepseek-v4.1-flash-1214")) {
            for (path in listOf("", "/", "/v1", "/v1/", "/beta/")) {
                val selected = provider.copy(baseUrl = "https://api.deepseek.com$path")
                val profile = requireNotNull(DeepSeekContextProfile.resolve(selected, request.copy(model = model)))
                assertEquals(1_000_000, profile.windowTokens)
                assertEquals(65_536, profile.outputTokens)
            }
        }
    }

    @Test fun thirdPartyV41AndKnownVersionedAliasesUseTheSameCapacityWithoutRewritingModelIds() {
        val models = listOf("deepseek-v4.1-flash", "deepseek-v4.1-flash-1017", "deepseek-v4-pro-0813",
            "deepseek-v4-flash-0731", "DeepSeek-V4.1-Flash-1017", "deepseek-ai/DeepSeek-V4.1-Flash",
            "deepseek/deepseek-v4.1-flash-1017", "DeepSeek-Flash", "deepseek/deepseek-flash",
            "deepseek-v4.1-flash-1214", "deepseek-ai/DeepSeek-V4.1-Flash-1214", "deepseek/deepseek-v4.1-flash-1214")
        val urls = listOf("https://gateway.test/v1", "https://gateway.test:8443/custom/compatible-mode/v1",
            "https://openrouter.ai/api/v1", "https://workspace.cn-beijing.maas.aliyuncs.com/compatible-mode/v1",
            "http://127.0.0.1:8181/v1")
        for (url in urls) for (model in models) {
            val gateway = provider.copy(baseUrl = url)
            val selected = request.copy(model = model)
            val profile = requireNotNull(DeepSeekContextProfile.resolve(gateway, selected))
            assertEquals(1_000_000, profile.windowTokens)
            assertEquals(941_808, profile.inputTokens)
            assertEquals(model, selected.toOpenAiRequest(gateway).model)
            assertEquals(65_536, selected.toOpenAiRequest(gateway).maxTokens)
        }
    }

    @Test fun invalidEndpointsOtherProtocolsAndUnknownModelsDoNotAcquireTheCapacity() {
        val urls = listOf("ftp://gateway.test", "https://user@api.deepseek.com", "https://api.deepseek.com?v=1",
            "https://gateway.test/v1#fragment", "not a URL", "https://api.anthropic.com", "https://generativelanguage.googleapis.com")
        urls.forEach { assertNull(it, DeepSeekContextProfile.resolve(provider.copy(baseUrl = it), request)) }
        listOf("deepseek-chat", "deepseek-reasoner", "deepseek-v3.2", "deepseek-r1", "deepseek-v5", "deepseek/flash",
            "deepseek-v4.1-pro", "deepseek-v4.1-flash-free", "deepseek-v4.1-flash-distill", "not-deepseek-v4.1-flash",
            "deepseek-ai/DeepSeek-V4.1-Flash-1214-32k").forEach {
            for (url in listOf(provider.baseUrl, "https://gateway.test/v1")) {
                assertNull(it, DeepSeekContextProfile.resolve(provider.copy(baseUrl = url), request.copy(model = it)))
            }
        }
        assertNull(DeepSeekContextProfile.resolve(null, request))
    }

    @Test fun outputDefaultsAndExplicitLimitsMatchTheActualWirePayload() {
        val cases = listOf(
            request to 65_536,
            request.copy(thinkingEffort = ThinkingEffort.Max) to 131_072,
            request.copy(thinkingEffort = ThinkingEffort.XHigh) to 65_536,
            request.copy(enableThinking = false, thinkingEffort = ThinkingEffort.Max) to 8_192,
            request.copy(maxTokens = 256) to 256,
            request.copy(maxTokens = 393_216) to 393_216,
            request.copy(enableThinking = false, maxTokens = 4_096) to 4_096
        )
        for (endpoint in listOf(provider, provider.copy(baseUrl = "https://proxy.test/v1"))) {
            cases.forEach { (selected, expected) ->
                val profile = requireNotNull(DeepSeekContextProfile.resolve(endpoint, selected))
                assertEquals(expected, profile.outputTokens)
                assertEquals(expected, selected.toOpenAiRequest(endpoint).maxTokens)
                assertEquals(1_000_000 - minOf(expected, 8_192) - 50_000, profile.inputTokens)
            }
        }
    }

    @Test fun invalidExplicitOutputIsRejectedBeforeSendingAndNeverClamped() {
        listOf(0, -1, 393_217, Int.MAX_VALUE).forEach { value ->
            val invalid = request.copy(maxTokens = value)
            for (endpoint in listOf(provider, provider.copy(baseUrl = "https://proxy.test/v1"))) {
                assertThrows(IllegalArgumentException::class.java) { DeepSeekContextProfile.resolve(endpoint, invalid) }
                assertThrows(IllegalArgumentException::class.java) { invalid.toOpenAiRequest(endpoint) }
            }
        }
    }
}
