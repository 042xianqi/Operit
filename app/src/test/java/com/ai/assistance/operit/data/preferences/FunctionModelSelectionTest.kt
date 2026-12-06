package com.ai.assistance.operit.data.preferences

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.ai.assistance.operit.api.chat.llmprovider.CodexModelVariant
import com.ai.assistance.operit.data.config.model.getModelList
import com.ai.assistance.operit.data.model.FunctionType
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class FunctionModelSelectionTest {
    @Test
    fun `migrated chat binding survives a shorter catalog with fast at the old index`() {
        val normal = "gpt-5.6-luna"
        val fast = "$normal-fast"
        val previousList = "demo-a, demo-b, $normal, demo-c, $fast"
        val refreshedList = "$normal, demo-c, $fast"
        val binding = migrate(
            """{"CHAT":{"configId":"codex","modelIndex":2,"enableThinking":true,"thinkingOptionId":"high"}}""",
            mapOf("codex" to previousList),
        ).getValue(FunctionType.CHAT)

        assertEquals("codex", binding.configId)
        assertEquals(2, binding.modelIndex)
        assertEquals(true, binding.enableThinking)
        assertEquals("high", binding.thinkingOptionId)
        assertEquals(fast, getModelList(refreshedList)[binding.modelIndex])
        assertEquals(normal, binding.modelId)
        assertEquals(0, binding.resolveModelIndex(refreshedList))

        val requestModel = binding.resolveModelId(refreshedList)
        val request = JSONObject().put("model", requestModel)
        CodexModelVariant.applyRequestParameters(request, requestModel)
        assertEquals(normal, request.getString("model"))
        assertFalse(request.has("service_tier"))
    }

    @Test
    fun `an explicit fast selection stays fast after reordering`() {
        val normal = "gpt-5.6-luna"
        val fast = "$normal-fast"
        val binding = FunctionConfigMapping(configId = "codex", modelIndex = 2, modelId = fast)
        val refreshedList = " $fast, $normal, demo "

        assertEquals(0, binding.resolveModelIndex(refreshedList))
        val requestModel = binding.resolveModelId(refreshedList)
        val request = JSONObject().put("model", requestModel)
        CodexModelVariant.applyRequestParameters(request, requestModel)
        assertEquals(normal, request.getString("model"))
        assertEquals("priority", request.getString("service_tier"))
    }

    @Test
    fun `migration uses the bound profile to resolve each old index`() {
        val mapping = migrate(
            """{"CHAT":{"configId":"profile-a","modelIndex":1},"IMAGE_RECOGNITION":{"configId":"profile-b","modelIndex":1}}""",
            mapOf("profile-a" to "a, shared", "profile-b" to "shared, b"),
        )

        assertEquals("shared", mapping.getValue(FunctionType.CHAT).modelId)
        assertEquals("b", mapping.getValue(FunctionType.IMAGE_RECOGNITION).modelId)
        assertEquals(0, mapping.getValue(FunctionType.CHAT).resolveModelIndex("shared, a"))
        assertEquals(0, mapping.getValue(FunctionType.IMAGE_RECOGNITION).resolveModelIndex("b, shared"))
    }

    @Test
    fun `migration preserves the effective chat model for an old out of range index`() {
        val mapping = migrate(
            """{"CHAT":{"configId":"profile","modelIndex":2},"MEMORY_EMBEDDING":{"configId":"profile","modelIndex":2}}""",
            mapOf("profile" to "a, b"),
        )

        assertEquals("a", mapping.getValue(FunctionType.CHAT).resolveModelId("b, c, a"))
        val embedding = mapping.getValue(FunctionType.MEMORY_EMBEDDING)
        assertNull(embedding.modelId)
        assertEquals(2, embedding.preferredModelIndex(listOf("a", "b")))
    }

    @Test
    fun `a missing model keeps the previous index policy without changing the saved identity`() {
        val binding = FunctionConfigMapping(configId = "profile", modelIndex = 1, modelId = "original")

        assertEquals("replacement", binding.resolveModelId("first, replacement"))
        assertEquals("first", binding.resolveModelId("first"))
        assertEquals("", binding.resolveModelId(""))
        assertEquals("original", binding.resolveModelId("original, first"))
    }

    private fun migrate(raw: String, models: Map<String, String>): Map<FunctionType, FunctionConfigMapping> {
        val key = FunctionalConfigManager.FUNCTION_CONFIG_MAPPING
        val preferences = mutablePreferencesOf(key to raw)
        FunctionalConfigManager.migratePreferencesFromVersionOne(preferences, models)
        return Json.decodeFromString<Map<String, FunctionConfigMapping>>(requireNotNull(preferences[key]))
            .mapKeys { (name, _) -> FunctionType.valueOf(name) }
    }
}
