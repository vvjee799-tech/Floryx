package com.flowchat.app.domain.model

data class ContextBreakdown(val system: Int, val tools: Int, val messages: Int) {
    init {
        require(system >= 0 && tools >= 0 && messages >= 0)
    }

    val total get() = system + tools + messages
}

/** The current request's estimated context, separate from cumulative account or conversation usage. */
data class ContextWindowUsage(
    val usedTokens: Int,
    val totalTokens: Int,
    val isCompacting: Boolean = false,
    /** Null means a local fallback budget, not an identified model capability. */
    val modelWindowTokens: Int? = null,
    val outputReserveTokens: Int = 0,
    val breakdown: ContextBreakdown? = null
) {
    init {
        require(usedTokens >= 0 && totalTokens > 0)
        require(modelWindowTokens == null || modelWindowTokens >= totalTokens)
        require(outputReserveTokens >= 0)
        require(breakdown == null || breakdown.total == usedTokens)
    }

    val capacity get() = modelWindowTokens ?: totalTokens
    val fraction: Float get() = (usedTokens.toDouble() / capacity).coerceIn(0.0, 1.0).toFloat()
    val usedPercent: Int get() = ((usedTokens.toLong() * 100 + capacity / 2) / capacity)
        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
