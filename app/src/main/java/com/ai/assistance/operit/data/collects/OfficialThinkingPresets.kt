package com.ai.assistance.operit.data.collects

import com.ai.assistance.operit.data.api.AntigravityThinkingVariants
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

// 文档给出同一组字段的模型共用规则。匹配仅接受标注的模型 ID 和已记录的快照形式。
internal object OfficialThinkingPresets {
    private val baseEfforts = listOf("low", "medium", "high")
    private val extraEfforts = baseEfforts + "xhigh"
    private val fullEfforts = extraEfforts + "max"
    private val openAiChat = listOf("OPENAI", "OPENAI_GENERIC")
    private val openAiResponses = listOf("OPENAI_RESPONSES", "OPENAI_RESPONSES_GENERIC")
    private val codexResponses = listOf("OPENAI_CODEX")
    private val gptRequiredModels = listOf("gpt-6-astra", "gpt-6.1-sol", "gpt-6.2-astra", "gpt-6.2-sol")
    private val gptOptionalSolTerraModels = listOf("gpt-5.6-sol", "gpt-5.6-terra", "gpt-6-sol", "gpt-6.1-terra")
    private val gptLunaModels = listOf("gpt-5.6-luna", "gpt-6-luna")
    private val responsesOutput = listOf(
        action("reasoning.summary", "auto"),
        action("include", JSONArray().put("reasoning.encrypted_content")),
    )
    private const val GEMINI_CONFIG = "generationConfig.thinkingConfig"
    private const val GEMINI_THOUGHTS = "$GEMINI_CONFIG.includeThoughts"
    private const val GEMINI_LEVEL = "$GEMINI_CONFIG.thinkingLevel"
    private const val GEMINI_BUDGET = "$GEMINI_CONFIG.thinkingBudget"

    val rules: List<JSONObject> get() = buildList {
        addAll(openAiRules())
        addAll(codexRules())
        addAll(geminiRules())
        addAll(antigravityRules())
        addAll(claudeRules())
        addAll(grokRules())
    }

    // https://developers.openai.com/api/docs/guides/reasoning
    private fun openAiRules() = buildList<JSONObject> {
        fun addModel(
            id: String,
            name: String,
            models: List<String>,
            efforts: List<String>,
            chatProviders: List<String> = openAiChat,
            canDisable: Boolean = false,
            proMode: Boolean = false,
            responsesModels: List<String> = models,
            responsesName: String = name,
        ) {
            if (chatProviders.isNotEmpty()) {
                add(rule(
                    "openai-chat-$id", name, chatProviders, models, "reasoning_effort",
                    options = efforts.map(::option),
                    required = !canDisable,
                    disable = if (canDisable) listOf(action("reasoning_effort", "none")) else emptyList(),
                ))
            }
            add(responsesRule(
                "openai-responses-$id", responsesName, openAiResponses, responsesModels, efforts,
                canDisable = canDisable, proMode = proMode,
            ))
        }
        addModel("latest-required", "GPT-6 Astra / 6.1 Sol / 6.2 Astra / 6.2 Sol", dated(*gptRequiredModels.toTypedArray()), fullEfforts, proMode = true)
        addModel("latest-optional", "GPT-5.6 Luna / Sol / Terra · GPT-6 Luna / Sol · 6.1 Terra", dated(*(gptLunaModels + gptOptionalSolTerraModels).toTypedArray()), fullEfforts, canDisable = true, proMode = true)
        addModel("extra-optional", "GPT-5.2 / 5.4 / 5.5", dated("gpt-5.2", "gpt-5.4", "gpt-5.4-mini", "gpt-5.4-nano", "gpt-5.5"), extraEfforts, canDisable = true)
        addModel("pro", "GPT-5.2 / 5.4 / 5.5 Pro", dated("gpt-5.2-pro", "gpt-5.4-pro", "gpt-5.5-pro"), extraEfforts.drop(1), chatProviders = emptyList())
        addModel("codex", "GPT-5.3 Codex", listOf("gpt-5[.]3-codex"), extraEfforts, chatProviders = emptyList())
        addModel("optional", "GPT-5.1", dated("gpt-5.1"), baseEfforts, canDisable = true)
        addModel("gpt-5", "GPT-5 / mini / nano", dated("gpt-5", "gpt-5-mini", "gpt-5-nano"), listOf("minimal") + baseEfforts)
        addModel(
            "o3", "o3", dated("o3"), baseEfforts,
            responsesModels = dated("o3", "o3-pro"),
            responsesName = "o3 / o3 Pro",
        )
        addModel("fixed-high", "GPT-5 Pro", dated("gpt-5-pro"), listOf("high"), chatProviders = emptyList())
    }

    private fun responsesRule(
        id: String,
        name: String,
        providers: List<String>,
        models: List<String>,
        efforts: List<String>,
        canDisable: Boolean = false,
        proMode: Boolean = false,
    ): JSONObject = rule(
        id, name, providers, models, "reasoning.effort",
        options = efforts.map(::option) + if (proMode) efforts.map { effort ->
            option(effort, "pro-$effort", "Pro · $effort", listOf(action("reasoning.mode", "pro")))
        } else emptyList(),
        required = !canDisable,
        enable = responsesOutput,
        disable = if (canDisable) listOf(action("reasoning.effort", "none")) else emptyList(),
    )

    // Codex 共用 Responses 字段。订阅模型目录独立限定 ultra，并统一使用标准模式。
    private fun codexRules(): List<JSONObject> {
        fun variants(ids: List<String>) = ids.map { it.replace(".", "[.]") + "(?:-fast)?" }
        return listOf(
            responsesRule(
                "codex-ultra", "GPT-5.6 / GPT-6 · ultra", codexResponses,
                variants(gptRequiredModels + gptOptionalSolTerraModels), fullEfforts + "ultra",
            ),
            responsesRule(
                "codex-max", "GPT-5.6 Luna / GPT-6 Luna · max", codexResponses,
                variants(gptLunaModels), fullEfforts,
            ),
        )
    }

    // https://ai.google.dev/gemini-api/docs/generate-content/thinking
    private fun geminiRules() = buildList<JSONObject> {
        val google = listOf("GOOGLE", "GEMINI_GENERIC")
        fun addLevels(id: String, name: String, models: List<String>, levels: List<String>) {
            add(rule(
                "gemini-$id", name, google, models, GEMINI_LEVEL,
                options = levels.map { option(it.uppercase(Locale.US)) },
                required = true,
                enable = listOf(action(GEMINI_THOUGHTS, true)),
            ))
        }
        addLevels("4-neon-hydrogen", "Gemini 4 Neon / Hydrogen", listOf("gemini-4-(neon|hydrogen)"), extraEfforts)
        // 2.5 Pro 和 3.7 Flash 的 Google 直连别名已指向 3.8 Flash。
        addLevels("standard-levels", "Gemini 4 Carbon / Argon · Gemini Flash / Pro · LOW–HIGH", listOf("gemini-4-(carbon|argon)", "gemini-3[.](7|8)-flash", "gemini-2[.]5-pro", "gemini-3[.]1-pro-preview(?:-customtools)?"), baseEfforts)
        // 2.5 Flash 的 Google 直连别名已指向 3.5 Flash-Lite。
        addLevels("minimal-levels", "Gemini Flash / Lite / Robotics · MINIMAL–HIGH", listOf("gemini-3[.]6-flash", "gemini-3[.]5-flash(?:-lite)?", "gemini-3[.]1-flash-lite", "gemini-3-flash-preview", "gemini-2[.]5-flash", "gemini-robotics-er-2-preview"), listOf("minimal") + baseEfforts)
        addLevels("flash-lite-image", "Gemini 3.1 Flash-Lite Image", listOf("gemini-3[.]1-flash-lite-image"), listOf("minimal", "high"))
        fun addBudget(id: String, name: String, models: List<String>, minimum: Int) {
            add(rule(
                "gemini-$id", name, google, models, GEMINI_BUDGET,
                options = (listOf(minimum, 1024, 4096, 8192, 16_384, 24_576).distinct()).map { option(it) } +
                    option(-1, "-1", "Dynamic (-1)"),
                enable = listOf(action(GEMINI_THOUGHTS, true)),
                disable = listOf(action(GEMINI_THOUGHTS, false), action(GEMINI_BUDGET, 0)),
            ))
        }
        addBudget("25-flash-lite-budget", "Gemini 2.5 Flash-Lite · Token Budget", listOf("gemini-2[.]5-flash-lite(?:-preview-09-2025)?"), 512)
        addBudget("robotics-16-budget", "Gemini Robotics ER 1.6 · Token Budget", listOf("gemini-robotics-er-1[.]6-preview"), 1)
    }

    // https://antigravity.google/docs/cli/commands/effort
    private fun antigravityRules() = buildList<JSONObject> {
        val provider = listOf("ANTIGRAVITY")
        for (group in AntigravityThinkingVariants.groups) {
            add(rule(
                "antigravity-${group.id}-variant", group.name, provider, group.modelIds().map { it.replace(".", "[.]") },
                AntigravityThinkingVariants.PARAMETER_PATH,
                options = group.levels.map { level ->
                    val id = level.uppercase(Locale.ROOT)
                    option(value = level, id = id, label = id)
                },
                required = true,
                enable = if (group.includeThoughts) listOf(action(GEMINI_THOUGHTS, true)) else emptyList(),
            ))
        }
        add(rule(
            "antigravity-claude-46-fixed", "Claude Opus / Sonnet 4.6 Thinking", provider,
            listOf("claude-(?:opus|sonnet)-4-6(?:-thinking)?"), "", required = true,
        ))
    }

    // https://platform.claude.com/docs/en/build-with-claude/effort
    private fun claudeRules() = buildList<JSONObject> {
        val claude = listOf("ANTHROPIC", "ANTHROPIC_GENERIC")
        val adaptive = listOf(action("thinking.type", "adaptive"), action("thinking.display", "summarized"))
        val off = listOf(action("thinking.type", "disabled"))
        fun addEffort(id: String, name: String, models: List<String>, efforts: List<String>, offActions: List<JSONObject> = off) {
            add(rule(
                "claude-$id", name, claude, models, "output_config.effort",
                options = efforts.map(::option), required = offActions.isEmpty(),
                enable = adaptive, disable = offActions,
            ))
        }
        addEffort("always-adaptive", "Claude Fable / Mythos / Opus 5.5", listOf("claude-(?:fable|mythos)-5(?:-[12])?", "claude-mythos-preview", "claude-opus-5-5"), fullEfforts, emptyList())
        addEffort("sonnet-55", "Claude Sonnet 5.5", listOf("claude-sonnet-5-5"), fullEfforts, listOf(action("thinking.type", "between_tools")))
        addEffort("opus-sonnet-haiku", "Claude Opus 4.7–5 / Sonnet 5 / Haiku 5.5", listOf("claude-opus-(?:5|4[-.][78])", "claude-sonnet-5", "claude-haiku-5-5"), fullEfforts)
        addEffort("46", "Claude Opus / Sonnet 4.6", listOf("claude-(?:opus|sonnet)-4[-.]6"), baseEfforts + "max")
        // Messages 的手动预算必须低于 max_tokens，默认请求允许选择到 8192。
        val budgets = listOf(1024, 4096, 8192)
        add(rule(
            "claude-haiku-45-budget", "Claude Haiku 4.5 · Token Budget", claude, listOf("claude-haiku-4-5(?:-20251001)?", "claude-haiku-4[.]5"), "thinking.budget_tokens",
            options = budgets.map { option(it) },
            enable = listOf(action("thinking.type", "enabled")), disable = off,
        ))
        add(rule(
            "claude-opus-45-budget-effort", "Claude Opus 4.5 · Budget / Effort", claude, listOf("claude-opus-4-5(?:-20251101)?", "claude-opus-4[.]5"), "thinking.budget_tokens",
            options = budgets.map { option(it) } + baseEfforts.map { effort ->
                option(1024, "effort-$effort", "Effort · $effort", listOf(action("output_config.effort", effort)))
            },
            enable = listOf(action("thinking.type", "enabled")), disable = off,
        ))
    }

    // https://docs.grok.com/developers/model-capabilities/text/reasoning
    private fun grokRules() = buildList<JSONObject> {
        fun addEffort(
            id: String,
            name: String,
            models: List<String>,
            efforts: List<String>,
            canDisable: Boolean = false,
            responsesModels: List<String> = models,
            responsesName: String = name,
        ) {
            val options = efforts.map(::option)
            add(rule(
                "grok-chat-$id", "$name · Chat", listOf("XAI"), models, "reasoning_effort", options,
                endpointSuffix = listOf("/chat/completions"),
                required = !canDisable,
                disable = if (canDisable) listOf(action("reasoning_effort", "none")) else emptyList(),
            ))
            add(rule(
                "grok-responses-$id", "$responsesName · Responses", listOf("XAI"),
                responsesModels, "reasoning.effort", options,
                endpointSuffix = listOf("/responses"),
                required = !canDisable,
                disable = if (canDisable) listOf(action("reasoning.effort", "none")) else emptyList(),
            ))
        }
        addEffort(
            "46-47", "Grok 4.6 / 4.7", listOf("grok-4[.][67]"), extraEfforts,
            responsesModels = listOf("grok-4[.][67]", "grok-4[.]20-multi-agent(?:-0309)?"),
            responsesName = "Grok 4.6 / 4.7 / 4.20 Multi-Agent",
        )
        addEffort("45", "Grok 4.5", listOf("grok-4[.]5"), baseEfforts)
        addEffort("43", "Grok 4.3", listOf("grok-4[.]3"), listOf("low", "medium"), canDisable = true)
        add(rule(
            "grok-420-fixed-reasoning", "Grok 4.20 Reasoning", listOf("XAI"),
            listOf("grok-4[.]20(?:-0309)?-reasoning"), "", required = true,
        ))
    }

    private fun dated(vararg ids: String): List<String> = ids.map { id ->
        id.replace(".", "[.]") + "(?:-[0-9]{4}-[0-9]{2}-[0-9]{2})?"
    }

    private fun modelMatch(models: List<String>, endpointSuffix: List<String>): JSONObject = JSONObject().apply {
        put("lastSegmentRegex", JSONArray(models.map { "^(?:$it)$" }))
        if (endpointSuffix.isNotEmpty()) put("endpointSuffix", JSONArray(endpointSuffix))
    }

    private fun rule(
        id: String,
        name: String,
        providers: List<String>,
        models: List<String>,
        path: String,
        options: List<JSONObject> = emptyList(),
        required: Boolean = false,
        enable: List<JSONObject> = emptyList(),
        disable: List<JSONObject> = emptyList(),
        endpointSuffix: List<String> = emptyList(),
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("providers", JSONArray(providers))
        put("match", modelMatch(models, endpointSuffix))
        put("control", if (options.isEmpty()) "toggle_only" else "levels")
        put("parameterLabel", path)
        if (options.isNotEmpty()) put("options", JSONArray(options))
        if (required) put("required", true)
        if (enable.isNotEmpty()) put("enable", JSONArray(enable))
        if (disable.isNotEmpty()) put("disable", JSONArray(disable))
    }

    private fun action(path: String, value: Any): JSONObject = JSONObject().put("path", path).put("value", value)

    private fun option(value: Any): JSONObject = option(value, value.toString(), value.toString())

    private fun option(value: Any, id: String, label: String, actions: List<JSONObject> = emptyList()): JSONObject =
        JSONObject().put("id", id).put("label", label).put("value", value).apply {
            if (actions.isNotEmpty()) put("actions", JSONArray(actions))
        }
}
