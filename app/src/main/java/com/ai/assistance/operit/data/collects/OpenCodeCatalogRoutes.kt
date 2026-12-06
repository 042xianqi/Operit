package com.ai.assistance.operit.data.collects

import com.ai.assistance.operit.data.config.model.ApiProviderType

// OpenCode Console 和 Go 的公开模型目录给出推荐协议。Gemini 使用目录公布的 GenerateContent 路由。
internal object OpenCodeCatalogRoutes {
    private val console = routes(
        ApiProviderType.OPENAI_GENERIC to """
            big-pickle
            deepseek-v4-pro
            deepseek-v4.1-flash
            deepseek-v4.1-flash-free
            flint-40b-free
            glm-5.3
            glm-5.3-flash
            hy4-flash-free
            iceman-free
            kimi-k3
            kimi-k3.1-pro
            mimo-v2.6-flash-free
            minimax-m2.5
            minimax-m2.7
            minimax-m3
            mistral-large-4
            nemotron-3.5-lightning-free
            nemotron-3.5-super-vl-free
            qwen3.8-max
            seaglass-alpha-free
        """,
        ApiProviderType.ANTHROPIC_GENERIC to """
            claude-fable-5
            claude-fable-5-1
            claude-fable-5-2
            claude-haiku-4-5
            claude-haiku-5-5
            claude-opus-4-5
            claude-opus-4-6
            claude-opus-4-7
            claude-opus-4-8
            claude-opus-5
            claude-opus-5-5
            claude-sonnet-4-5
            claude-sonnet-4-6
            claude-sonnet-5
            claude-sonnet-5-5
            qwen3.5-plus
            qwen3.6-plus
            qwen3.8-flash
        """,
        ApiProviderType.GEMINI_GENERIC to """
            gemini-3.5-flash
            gemini-3.5-flash-lite
            gemini-3.6-flash
            gemini-3.7-flash
            gemini-3.8-flash
            gemini-4-argon
            gemini-4-carbon
            gemini-4-hydrogen
            gemini-4-neon
        """,
        ApiProviderType.OPENAI_RESPONSES_GENERIC to """
            gpt-5
            gpt-5-codex
            gpt-5-nano
            gpt-5.1
            gpt-5.1-codex
            gpt-5.1-codex-max
            gpt-5.1-codex-mini
            gpt-5.2
            gpt-5.2-codex
            gpt-5.3-codex
            gpt-5.3-codex-spark
            gpt-5.4
            gpt-5.4-mini
            gpt-5.4-nano
            gpt-5.4-pro
            gpt-5.5
            gpt-5.5-pro
            gpt-5.6-luna
            gpt-5.6-sol
            gpt-5.6-terra
            gpt-6-astra
            gpt-6-luna
            gpt-6-sol
            gpt-6.1-sol
            gpt-6.2-astra
            gpt-6.2-sol
            grok-4.5
            grok-4.6
            grok-4.7
            grok-build-0.1
            muse-ember-1.0
            muse-spark-1.2
            muse-spark-1.3
            muse-wonder-1.0
            subq-savant-1.4-free
            tinsel-alpha-free
        """,
    )

    private val go = routes(
        ApiProviderType.OPENAI_GENERIC to """
            beam-contributor
            deepseek-v4-pro
            deepseek-v4.1-flash
            glm-5.3
            glm-5.3-flash
            glm-5.4
            hy3
            hy4
            hy4-flash
            hy4-preview
            iceman-contributor-free
            kimi-k3
            kimi-k3.1-pro
            longcat-2.5
            mimo-v2.6-flash
            mimo-v2.6-pro
            minimax-m3.1-flash
            minimax-m4
            step-5
        """,
        ApiProviderType.OPENAI_RESPONSES_GENERIC to """
            gpt-5.6-luna
            gpt-6-luna
            grok-4.7
            muse-spark-1.2-contributor
            muse-spark-1.3-contributor
        """,
        ApiProviderType.ANTHROPIC_GENERIC to """
            claude-haiku-5-5
            minimax-m3
            qwen3.7-plus
            qwen3.8-flash
            qwen3.8-max
            qwen4-max
        """,
        ApiProviderType.GEMINI_GENERIC to """
            gemini-4-argon
        """,
    )

    fun protocol(modelId: String, isGo: Boolean): ApiProviderType? =
        (if (isGo) go else console)[modelId]

    private fun routes(vararg groups: Pair<ApiProviderType, String>): Map<String, ApiProviderType> = buildMap {
        groups.forEach { (provider, ids) ->
            ids.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { id ->
                put(id, provider)
            }
        }
    }
}
