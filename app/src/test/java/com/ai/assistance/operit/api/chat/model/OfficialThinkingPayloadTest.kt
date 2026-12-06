package com.ai.assistance.operit.api.chat.model

import com.ai.assistance.operit.api.chat.llmprovider.OpenCodeRouting
import com.ai.assistance.operit.api.chat.llmprovider.antigravityRequestModel
import com.ai.assistance.operit.api.chat.llmprovider.applyGeminiThinkingConfiguration
import com.ai.assistance.operit.data.collects.ModelThinkingConfigDefaults
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialThinkingPayloadTest {
    @Test
    fun responsesAndChatCarryTheSameEffortUsingDifferentFields() {
        val chat = body("OPENAI", "gpt-6.1-sol", "https://api.openai.com/v1/chat/completions", "xhigh")
        assertEquals("xhigh", chat.getString("reasoning_effort"))
        assertFalse(chat.has("reasoning"))
        val responses = body("OPENAI_RESPONSES", "gpt-6.1-sol", "https://api.openai.com/v1/responses", "pro-xhigh")
        assertEquals("xhigh", responses.getJSONObject("reasoning").getString("effort"))
        assertEquals("pro", responses.getJSONObject("reasoning").getString("mode"))
        assertFalse(responses.has("reasoning_effort"))
    }

    @Test
    fun gptGenerationsKeepDifferentLevelsAndToggleBehavior() {
        val original = mapping("OPENAI", "gpt-5", "")
        assertEquals(listOf("minimal", "low", "medium", "high"), original.options.map { it.id })
        val required = mapping("OPENAI", "gpt-6.2-sol", "")
        val optional = mapping("OPENAI", "gpt-5.6-luna", "")
        assertEquals(listOf("low", "medium", "high", "xhigh", "max"), required.options.map { it.id })
        assertTrue(required.reasoningRequired)
        assertFalse(optional.reasoningRequired)
        assertEquals("none", optional.disabledValue)
        assertEquals(listOf("low", "medium", "high"), mapping("OPENAI", "gpt-5.1", "").options.map { it.id })
        assertEquals(listOf("low", "medium", "high", "xhigh"), mapping("OPENAI", "gpt-5.4-mini", "").options.map { it.id })
        assertEquals("max", body("OPENAI", "gpt-6.2-astra", "", "max", enabled = false).getString("reasoning_effort"))
        assertEquals("none", body("OPENAI_RESPONSES", "gpt-6.1-terra", "", enabled = false).getJSONObject("reasoning").getString("effort"))
    }

    @Test
    fun equalRequestShapesShareRulesAcrossModelFamilies() {
        val args = ModelThinkingConfigDefaults.forProvider("OPENAI_RESPONSES")
        val o3 = ThinkingQualityMappingRegistry.resolveMatch("OPENAI_RESPONSES", "o3", "", args)
        val pro = ThinkingQualityMappingRegistry.resolveMatch("OPENAI_RESPONSES", "o3-pro", "", args)
        assertEquals(requireNotNull(o3).index, requireNotNull(pro).index)

        val endpoint = "https://ark.cn-beijing.volces.com/api/v3/chat/completions"
        val ark = ModelThinkingConfigDefaults.forProvider("DOUBAO")
        val glm = ThinkingQualityMappingRegistry.resolveMatch("DOUBAO", "glm-5-4-261123", endpoint, ark)
        val kimi = ThinkingQualityMappingRegistry.resolveMatch("DOUBAO", "kimi-k3-1-pro-261024", endpoint, ark)
        assertEquals(requireNotNull(glm).index, requireNotNull(kimi).index)
        assertEquals(listOf("low", "high", "max"), glm.mapping.options.map { it.id })
    }

    @Test
    fun geminiUsesModelSpecificLevelsAndKeepsBudgetsNumeric() {
        val argon = mapping("GOOGLE", "gemini-4-argon", "")
        assertEquals(listOf("LOW", "MEDIUM", "HIGH"), argon.options.map { it.id })
        val neon = body("GOOGLE", "gemini-4-neon", "", "XHIGH").getJSONObject("generationConfig").getJSONObject("thinkingConfig")
        assertEquals("XHIGH", neon.getString("thinkingLevel"))
        assertFalse(neon.has("thinkingBudget"))
        val flashLite = body("GOOGLE", "gemini-2.5-flash-lite", "", "-1").getJSONObject("generationConfig").getJSONObject("thinkingConfig")
        assertEquals(-1, flashLite.get("thinkingBudget"))
        assertFalse(flashLite.has("thinkingLevel"))
    }

    @Test
    fun kimiAndMimoUseDistinctControls() {
        val chat = "https://api.moonshot.cn/v1/chat/completions"
        val kimi = body("MOONSHOT", "kimi-k3", chat, "max")
        assertEquals("max", kimi.getString("reasoning_effort"))
        assertFalse(kimi.has("thinking"))
        val mimo = body("MIMO", "mimo-v2.6-pro", "https://api.xiaomimimo.com/v1/responses", enabled = false)
        assertEquals("none", mimo.getJSONObject("reasoning").getString("effort"))
        assertFalse(mimo.has("thinking"))
    }

    @Test
    fun sparkModelKeepsItsEndpointSpecificContract() {
        val host = "https://spark-api-open.xf-yun.com"
        val x2 = body("XUNFEI", "spark-x", "$host/x2/chat/completions", "auto")
        assertEquals("auto", x2.getJSONObject("thinking").getString("type"))
        val x15 = body("XUNFEI", "spark-x", "$host/v2/chat/completions", enabled = false)
        assertFalse(x15.has("thinking"))
    }

    @Test
    fun openRouterUsesFullCatalogIdAndDoesNotSendFieldsForAutoRouter() {
        val endpoint = "https://openrouter.ai/api/v1/chat/completions"
        val family = body("OPENROUTER", "openai/gpt-6.2-sol", endpoint, "xhigh")
        assertEquals("xhigh", family.getJSONObject("reasoning").getString("effort"))
        assertEquals(0, body("OPENROUTER", "openrouter/auto", endpoint, "high").length())
        assertEquals(0, body("OPENROUTER", "example/gpt-6.2-sol", endpoint, "high").length())
    }

    @Test
    fun openCodeKeepsConsoleAndGoRequestContractsDistinct() {
        val console = "https://opencode.ai/inference"
        val go = "$console/go"
        assertEquals(listOf("low", "high", "max"), mapping("OPENCODE", "kimi-k3", console).options.map { it.id })
        assertEquals(listOf("max"), mapping("OPENCODE", "opencode-go/kimi-k3", go).options.map { it.id })
        assertEquals("$console/openai/v1/chat/completions", OpenCodeRouting.endpointFor(console, "qwen3.8-max"))
        assertEquals("$go/anthropic/v1/messages", OpenCodeRouting.endpointFor(go, "qwen3.8-max"))
        assertEquals("$console/google/v1beta/models/gemini-4-neon", OpenCodeRouting.endpointFor(console, "gemini-4-neon"))
        assertEquals("$console/openai/v1/responses", OpenCodeRouting.endpointFor("https://opencode.ai/zen", "grok-4.7"))
        assertEquals("$go/v1/models", OpenCodeRouting.modelsEndpoint("https://opencode.ai/zen/go"))
        assertEquals("https://relay.example/zen/v1/responses", OpenCodeRouting.endpointFor("https://relay.example/zen", "grok-4.7"))
    }

    @Test
    fun codexClientCatalogOffersItsOwnEffortLevels() {
        val codex = mapping("OPENAI_CODEX", "gpt-6.2-sol-fast", "")
        assertTrue(codex.reasoningRequired)
        assertEquals("ultra", codex.options.last().id)
        assertFalse(mapping("OPENAI_RESPONSES", "gpt-6.2-sol", "").options.any { it.id == "ultra" })
        assertFalse(codex.options.any { it.id.startsWith("pro-") })
        val luna = mapping("OPENAI_CODEX", "gpt-6-luna", "")
        assertEquals("max", luna.options.last().id)
        assertNull(luna.disabledValue)
        val request = body("OPENAI_CODEX", "gpt-6-sol-fast", "", "ultra", enabled = false)
        assertEquals("ultra", request.getJSONObject("reasoning").getString("effort"))
        assertFalse(request.getJSONObject("reasoning").has("mode"))
        assertEquals("auto", request.getJSONObject("reasoning").getString("summary"))
        assertEquals(ThinkingQualityControl.UNSUPPORTED, mapping("OPENAI_CODEX", "gpt-5.5", "").control)
        assertTrue(mapping("OPENAI_RESPONSES", "gpt-5.5", "").options.any { it.id == "xhigh" })
    }

    @Test
    fun grokPresetsStayWithXaiAndLeaveTheCompatibleO3Rule() {
        val chat = "https://api.x.ai/v1/chat/completions"
        val responses = "https://api.x.ai/v1/responses"
        for (provider in listOf("OPENAI", "OPENAI_GENERIC", "OPENAI_RESPONSES", "OPENAI_RESPONSES_GENERIC")) {
            assertFalse(ModelThinkingConfigDefaults.forProvider(provider).contains("grok", ignoreCase = true))
            assertEquals(ThinkingQualityControl.UNSUPPORTED, mapping(provider, "grok-4.5", chat).control)
            assertEquals(ThinkingQualityControl.UNSUPPORTED, mapping(provider, "grok-4.6", responses).control)
        }
        assertEquals("high", body("XAI", "grok-4.5", chat, "high").getString("reasoning_effort"))
        assertEquals("xhigh", body("XAI", "grok-4.6", responses, "xhigh").getJSONObject("reasoning").getString("effort"))
        assertEquals("high", body("OPENAI_GENERIC", "o3", chat, "high").getString("reasoning_effort"))
    }

    @Test
    fun antigravityGeminiUsesTheModelVariantAndKeepsItsThoughtDisplayFlag() {
        val argon = mapping("ANTIGRAVITY", "gemini-4-argon", "")
        assertEquals(listOf("LOW", "MEDIUM", "HIGH"), argon.options.map { it.id })
        assertEquals("MEDIUM", argon.resolveOptionId(""))
        val hydrogen = mapping("ANTIGRAVITY", "gemini-4-hydrogen", "")
        assertEquals(listOf("LOW", "MEDIUM", "HIGH", "XHIGH"), hydrogen.options.map { it.id })
        assertEquals("HIGH", mapping("ANTIGRAVITY", "gemini-3.8-flash-high", "").resolveOptionId(""))
        val neonBody = JSONObject()
        applyGeminiThinkingConfiguration(
            neonBody, "ANTIGRAVITY", "gemini-4-neon", "",
            ModelThinkingConfigDefaults.forProvider("ANTIGRAVITY"), false, "XHIGH",
        )
        assertEquals("gemini-4-neon-xhigh", antigravityRequestModel("gemini-4-neon", neonBody))
        assertFalse(neonBody.has("modelEffort"))
        val thoughts = neonBody.getJSONObject("generationConfig").getJSONObject("thinkingConfig")
        assertFalse(thoughts.getBoolean("includeThoughts"))
        assertFalse(thoughts.has("thinkingLevel"))
        val flashBody = body("ANTIGRAVITY", "gemini-3.8-flash-high", "")
        assertEquals("gemini-3.8-flash-high", antigravityRequestModel("gemini-3.8-flash-high", flashBody))
        val proBody = body("ANTIGRAVITY", "gemini-3.1-pro", "", "LOW")
        assertEquals("gemini-3.1-pro-preview-low", antigravityRequestModel("gemini-3.1-pro", proBody))
    }

    @Test
    fun antigravityClaudeUsesItsOwnLevelsAndKeepsLegacyFixedThinking() {
        val model = "claude-sonnet-5-5-high"
        assertEquals(listOf("LOW", "MEDIUM", "HIGH", "MAX"), mapping("ANTIGRAVITY", model, "").options.map { it.id })
        val request = body("ANTIGRAVITY", model, "", "MAX")
        assertEquals("claude-sonnet-5-5-max", antigravityRequestModel(model, request))
        assertEquals(0, request.length())
        val legacy = mapping("ANTIGRAVITY", "claude-opus-4-6", "")
        assertEquals(ThinkingQualityControl.TOGGLE_ONLY, legacy.control)
        assertTrue(legacy.reasoningRequired)
        assertEquals("claude-opus-4-6-thinking", antigravityRequestModel("claude-opus-4-6", JSONObject()))
        assertEquals(ThinkingQualityControl.UNSUPPORTED, mapping("ANTIGRAVITY", "orchestrator", "").control)
    }

    private fun mapping(provider: String, model: String, endpoint: String) =
        ThinkingQualityMappingRegistry.resolve(provider, model, endpoint, ModelThinkingConfigDefaults.forProvider(provider))

    private fun body(provider: String, model: String, endpoint: String, option: String = "", enabled: Boolean = true): JSONObject =
        JSONObject().also {
            ThinkingConfigurationApplier.apply(it, provider, model, endpoint, ModelThinkingConfigDefaults.forProvider(provider), enabled, option)
        }
}