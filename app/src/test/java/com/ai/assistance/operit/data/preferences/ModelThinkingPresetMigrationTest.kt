package com.ai.assistance.operit.data.preferences

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ai.assistance.operit.data.collects.ModelThinkingConfigDefaults
import com.ai.assistance.operit.data.config.model.ApiProviderType
import com.ai.assistance.operit.data.config.model.ModelConfigData
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelThinkingPresetMigrationTest {
    private val oldRules = """
        [
          {
            "control": "levels",
            "id": "xai-grok-reasoning-effort",
            "match": {"modelContains": ["grok"]},
            "required": true,
            "parameterLabel": "reasoning_effort",
            "options": [
              {"id": "low", "label": "low", "path": "reasoning_effort", "value": "low"},
              {"id": "medium", "label": "medium", "path": "reasoning_effort", "value": "medium"},
              {"id": "high", "label": "high", "path": "reasoning_effort", "value": "high"},
              {"id": "xhigh", "label": "xhigh", "path": "reasoning_effort", "value": "xhigh"}
            ]
          }
        ]
    """.trimIndent()

    @Test
    fun upgradesUntouchedDefaultsKeepsValidPreferenceAndPreservesUnknownConfigFields() {
        val migrated = migrate(storedConfig(oldRules))
        assertEquals(ModelThinkingConfigDefaults.forProvider("XAI"), migrated.getValue("thinkingConfigurations").jsonPrimitive.content)
        assertEquals("medium", migrated.getValue("thinkingOptionId").jsonPrimitive.content)
        assertEquals(JsonPrimitive(42), migrated["futureMetadata"])
    }

    @Test
    fun preservesAnyUserEditedOrExplicitlyDisabledRuleList() {
        val customRules = oldRules.replace("\"value\": \"xhigh\"", "\"value\": \"custom\"")
        val wrappedRules = """{"rules":$oldRules,"marker":true}"""
        for (rules in listOf(customRules, "[]", wrappedRules)) {
            val original = storedConfig(rules)
            assertEquals(original, migrate(original))
        }
    }

    @Test
    fun preservesConfigWithOmittedDefaultRuleList() {
        val original = storedConfig()
        assertEquals(null, original["thinkingConfigurations"])
        assertEquals(original, migrate(original))
    }

    private fun storedConfig(rules: String? = null): JsonObject {
        val json = ModelConfigManager.json
        val config = ModelConfigData(
            id = "grok", name = "Grok", apiProviderType = ApiProviderType.XAI,
            apiEndpoint = "https://api.x.ai/v1/chat/completions", modelName = "grok-4.7",
            thinkingOptionId = "medium",
        )
        val fields = json.parseToJsonElement(json.encodeToString(config)).jsonObject.toMutableMap()
        fields["futureMetadata"] = JsonPrimitive(42)
        if (rules != null) {
            // 测试显式保存的空列表时，需要写入序列化器会省略的默认字段。
            fields["thinkingConfigurations"] = JsonPrimitive(rules)
        }
        return JsonObject(fields)
    }

    private fun migrate(original: JsonObject): JsonObject {
        val json = ModelConfigManager.json
        val key = stringPreferencesKey("config_grok")
        val preferences = mutablePreferencesOf(
            ModelConfigManager.CONFIG_LIST_KEY to "[\"grok\"]",
            key to original.toString(),
        )
        ModelConfigManager.migratePreferencesFromVersionSix(preferences)
        val first = preferences[key]!!
        ModelConfigManager.migratePreferencesFromVersionSix(preferences)
        assertEquals(first, preferences[key])
        return json.parseToJsonElement(first).jsonObject
    }
}