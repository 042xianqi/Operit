package com.ai.assistance.operit.data.collects

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

object ModelThinkingConfigDefaults {
    private val rules by lazy {
        OfficialThinkingPresets.rules + AdditionalThinkingPresets.rules
    }

    val DEFAULT_JSON: String by lazy { JSONArray(rules).toString() }

    private val byProvider by lazy {
        val result = linkedMapOf<String, JSONArray>()
        rules.forEach { rule ->
            val providers = rule.getJSONArray("providers")
            val savedRule = JSONObject(rule.toString()).apply { remove("providers") }
            for (index in 0 until providers.length()) {
                result.getOrPut(providers.getString(index), ::JSONArray).put(savedRule)
            }
        }
        result.mapValues { (_, value) -> value.toString() }
    }

    fun forProvider(providerTypeId: String): String =
        byProvider[providerTypeId.trim().uppercase(Locale.US)] ?: "[]"
}
