package com.ai.assistance.operit.api.chat.model

import com.ai.assistance.operit.api.chat.llmprovider.OpenCodeRouting
import com.ai.assistance.operit.data.collects.ModelThinkingConfigDefaults
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    }

    private fun mapping(provider: String, model: String, endpoint: String) =
        ThinkingQualityMappingRegistry.resolve(provider, model, endpoint, ModelThinkingConfigDefaults.forProvider(provider))

    private fun body(provider: String, model: String, endpoint: String, option: String = "", enabled: Boolean = true): JSONObject =
        JSONObject().also {
            ThinkingConfigurationApplier.apply(it, provider, model, endpoint, ModelThinkingConfigDefaults.forProvider(provider), enabled, option)
        }
}