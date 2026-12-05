package com.ai.assistance.operit.data.api

import java.util.Locale

internal object AntigravityThinkingVariants {
    const val PARAMETER_PATH = "modelEffort"

    data class Group(
        val id: String,
        val name: String,
        val models: List<String>,
        val levels: List<String>,
        val includeThoughts: Boolean,
    ) {
        fun modelIds(): List<String> = models.flatMap { model ->
            listOf(model) + levels.map { level -> "$model-$level" } +
                AntigravityThinkingVariants.aliases.filterValues { it == model }.keys
        }
    }

    private val standardLevels = listOf("low", "medium", "high")
    private val aliases = mapOf(
        "gemini-3.1-pro" to "gemini-3.1-pro-preview",
        "gemini-3.7-flash-tiered" to "gemini-3.7-flash",
        "claude-opus-5-5-thinking" to "claude-opus-5-5",
        "claude-sonnet-5-5-thinking" to "claude-sonnet-5-5",
    )

    // Antigravity 的档位由模型变体决定，同一档位集合共用一条规则。
    val groups = listOf(
        Group(
            "gemini-extra", "Gemini 4 Neon / Hydrogen",
            listOf("gemini-4-neon", "gemini-4-hydrogen"), standardLevels + "xhigh", includeThoughts = true,
        ),
        Group(
            "gemini-standard", "Gemini 4 Carbon / Argon · Gemini Flash / Pro",
            listOf(
                "gemini-4-carbon", "gemini-4-argon", "gemini-3.8-flash", "gemini-3.7-flash",
                "gemini-3.6-flash", "gemini-3.1-pro-preview",
            ), standardLevels, includeThoughts = true,
        ),
        Group(
            "claude-55", "Claude Sonnet / Opus 5.5",
            listOf("claude-sonnet-5-5", "claude-opus-5-5"), standardLevels + "max", includeThoughts = false,
        ),
    )

    private data class Variant(val baseModel: String, val levels: List<String>, val level: String)

    private val byId = buildMap<String, Variant> {
        for (group in groups) {
            for (model in group.models) {
                put(model, Variant(model, group.levels, "medium"))
                for (level in group.levels) {
                    put("$model-$level", Variant(model, group.levels, level))
                }
            }
        }
        for ((alias, model) in aliases) {
            put(alias, getValue(model))
        }
    }

    fun defaultOptionId(modelName: String): String =
        byId[normalizedId(modelName)]?.level?.uppercase(Locale.ROOT).orEmpty()

    fun runtimeModelId(modelName: String, level: String): String {
        val variant = requireNotNull(byId[normalizedId(modelName)]) {
            "Antigravity model does not support effort variants: $modelName"
        }
        require(level in variant.levels) { "Antigravity model $modelName does not support effort $level" }
        return "${variant.baseModel}-$level"
    }

    private fun normalizedId(modelName: String): String = modelName.trim().substringAfterLast('/').lowercase(Locale.ROOT)
}
