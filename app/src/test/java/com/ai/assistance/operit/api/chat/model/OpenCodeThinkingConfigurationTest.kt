package com.ai.assistance.operit.api.chat.model

import com.ai.assistance.operit.data.collects.ModelThinkingConfigDefaults
import com.ai.assistance.operit.data.config.model.ApiProviderType
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenCodeThinkingConfigurationTest {
    private fun mapping(modelName: String): ThinkingQualityMapping =
        ThinkingQualityMappingRegistry.resolve(
            providerTypeId = ApiProviderType.OPENCODE.name,
            modelName = modelName,
            apiEndpoint = "https://opencode.ai/inference",
            thinkingConfigurations = ModelThinkingConfigDefaults.forProvider(ApiProviderType.OPENCODE.name)
        )

    @Test
    fun opencodeUsesItsOwnModelCatalogForGlmEffort() {
        val mapping = mapping("glm-5.3")

        assertEquals(ThinkingQualityControl.LEVELS, mapping.control)
        assertEquals("reasoning_effort", mapping.parameterLabel)
        assertEquals(listOf("low", "high", "max"), mapping.options.map { it.id })
    }

    @Test
    fun opencodeUsesThePublishedGeminiLevels() {
        val mapping = mapping("gemini-4-neon")

        assertEquals(ThinkingQualityControl.LEVELS, mapping.control)
        assertEquals("thinkingConfig.thinkingLevel", mapping.parameterLabel)
        assertEquals(listOf("LOW", "MEDIUM", "HIGH", "XHIGH"), mapping.options.map { it.id })
    }

    @Test
    fun anUncataloguedModelMayUseAnExplicitRule() {
        val mapping = mapping("custom-provider/custom-thinking-model")
        assertEquals(ThinkingQualityControl.UNSUPPORTED, mapping.control)
    }

    @Test
    fun customConfigurationControlsOpenCodeOptionCount() {
        val json =
            """
            [
              {
                "id": "opencode-custom",
                "providers": ["OPENCODE"],
                "control": "levels",
                "parameterLabel": "reasoning_effort",
                "options": [
                  {"id": "short", "label": "short", "path": "reasoning_effort", "value": "low"},
                  {"id": "long", "label": "long", "path": "reasoning_effort", "value": "high"}
                ]
              }
            ]
            """.trimIndent()

        val mapping =
            ThinkingQualityMappingRegistry.resolve(
                providerTypeId = ApiProviderType.OPENCODE.name,
                modelName = "anything",
                thinkingConfigurations = json
            )

        assertEquals(listOf("short", "long"), mapping.options.map { it.id })
    }
}
