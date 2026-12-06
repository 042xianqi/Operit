package com.ai.assistance.operit.data.collects

import java.security.MessageDigest
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal object LegacyThinkingPresets {
    // v6 按提供商保存了内置规则的副本。对象键顺序可能改变，数组顺序及字段类型参与比较。
    // 指纹取自 dev 65015314e 的 ModelThinkingConfigDefaults.forProvider。
    private val versionSixHashes = mapOf(
        "OPENAI" to
            "440276f88b552838529bc5013df18d6d8842aaa66393b416a7867852d32ef845",
        "OPENAI_GENERIC" to
            "ee70fc5c2bbfbf6f49766468e97fe3ad60a556707b4237e650e0747536f51e08",
        "OPENAI_RESPONSES" to
            "de1a044e6163358d9b1cf4976396c9f2a3fdbb1fdad58479d865ae2bfc5b930d",
        "OPENAI_RESPONSES_GENERIC" to
            "de1a044e6163358d9b1cf4976396c9f2a3fdbb1fdad58479d865ae2bfc5b930d",
        "OPENAI_CODEX" to
            "de1a044e6163358d9b1cf4976396c9f2a3fdbb1fdad58479d865ae2bfc5b930d",
        "GOOGLE" to
            "4c0511b254f3acb18e35513e0ff0cc483ba314f59d80e319a2155b0a261d332e",
        "GEMINI_GENERIC" to
            "4c0511b254f3acb18e35513e0ff0cc483ba314f59d80e319a2155b0a261d332e",
        "ANTIGRAVITY" to
            "4c0511b254f3acb18e35513e0ff0cc483ba314f59d80e319a2155b0a261d332e",
        "DEEPSEEK" to
            "6b93facb9e0c4b9a8de4dc59fe749546951d12174991a52a6e9bd8b2325fd023",
        "MOONSHOT" to
            "a23cf17d860656b584c30cfd356129b3f6306f0c20bcf1be09342dc449c7a45f",
        "MIMO" to
            "c5417bdf7ca108d9eeaceb35f2fd162971bf62b0313227bb6850d4dea736408d",
        "DOUBAO" to
            "8ff4ccf9aa68ff22bbd2fa85406b41253cddaa1df5ae072fdb4ffba2d7ff998b",
        "ALIYUN" to
            "127d625a67bc8799610ddcfd8bae983d307597d15fc3faf13b5e81b4f510f6f6",
        "SILICONFLOW" to
            "2d430fd9c75917809e2229c92d3f4cc3ac18a094c512548c496c6e0d3576815b",
        "ZHIPU" to
            "65222faa81a9a5f19f3d8e547ca87e475b0d55641ab691a706c7676fada40002",
        "ANTHROPIC" to
            "798435d508a2316ad0c1f1fa813b8b3ee354b6e441252f47a0ed916aa57d02db",
        "ANTHROPIC_GENERIC" to
            "798435d508a2316ad0c1f1fa813b8b3ee354b6e441252f47a0ed916aa57d02db",
        "OPENROUTER" to
            "920cdd06d03e9963b97cfa3e289396066e3fbc8daf2ba96e05035f12f395a46c",
        "NOUS_PORTAL" to
            "920cdd06d03e9963b97cfa3e289396066e3fbc8daf2ba96e05035f12f395a46c",
        "XAI" to
            "03f99e4798853adff44b977278c5bd3fa76d0b36e1da0f8cf928d55ea1da382b",
        "NVIDIA" to
            "d6b2c76107106191a100a67e7238bbe078ef4f3d43f79f8b5fdd7e4a0cde32f9",
        "MNN" to
            "cc1fa4cbe685469508ca056bff9109571970fa5e2e70faf5f1cf97ad81411d78",
        "LLAMA_CPP" to
            "cc1fa4cbe685469508ca056bff9109571970fa5e2e70faf5f1cf97ad81411d78",
        "OPENCODE" to
            "f41615f47de164eaccc4145f0212fbf67b7478ccbb324962ff922fa93f863657",
    )

    fun replacement(providerTypeId: String, stored: String): String? {
        val provider = providerTypeId.trim().uppercase(Locale.US)
        val previousHash = versionSixHashes[provider] ?: return null
        // 自定义规则、规则包装、空列表和损坏的 JSON 都留给原配置保管。
        val parsed = runCatching { Json.parseToJsonElement(stored) }.getOrNull() as? JsonArray ?: return null
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(canonical(parsed).toString().toByteArray(Charsets.UTF_8))
        val actualHash = bytes.joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
        if (actualHash != previousHash) return null
        return ModelThinkingConfigDefaults.forProvider(provider).takeUnless { it == "[]" }
    }

    private fun canonical(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.toSortedMap().mapValues { (_, child) -> canonical(child) })
        is JsonArray -> JsonArray(element.map(::canonical))
        else -> element
    }
}
