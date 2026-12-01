package com.ai.assistance.operit.api.chat.llmprovider

import com.ai.assistance.operit.api.chat.keypool.ApiKeyProvider
import com.ai.assistance.operit.api.chat.protocol.StructuredToolCallBridge
import com.ai.assistance.operit.data.config.model.ApiProviderType
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject

class MistralProvider(
    apiEndpoint: String,
    apiKeyProvider: ApiKeyProvider,
    modelName: String,
    client: OkHttpClient,
    customHeaders: Map<String, String> = emptyMap(),
    providerType: ApiProviderType = ApiProviderType.MISTRAL,
    supportsVision: Boolean = false,
    supportsAudio: Boolean = false,
    supportsVideo: Boolean = false,
    enableToolCall: Boolean = false,
    thinkingConfigurations: String = "",
    thinkingOptionId: String = ""
) : OpenAIProvider(
        apiEndpoint = apiEndpoint,
        apiKeyProvider = apiKeyProvider,
        modelName = modelName,
        client = client,
        customHeaders = customHeaders,
        providerType = providerType,
        supportsVision = supportsVision,
        supportsAudio = supportsAudio,
        supportsVideo = supportsVideo,
        enableToolCall = enableToolCall,
        thinkingConfigurations = thinkingConfigurations,
        thinkingOptionId = thinkingOptionId
    ) {

    override fun parseXmlToolCalls(content: String): Pair<String, JSONArray?> =
        StructuredToolCallBridge.parseXmlToolCalls(content, callIdFactory = ::generateMistralToolCallId)

    private fun generateMistralToolCallId(toolName: String, params: JSONObject, index: Int): String {
        val raw = "$toolName:${params.toString()}:$index"
        val hash = raw.hashCode()
        val positive = if (hash == Int.MIN_VALUE) 0 else kotlin.math.abs(hash)
        var base = positive.toString(36)
        base = base.filter { it.isLetterOrDigit() }.lowercase()
        if (base.isEmpty()) base = "0"
        val padded = base.padStart(9, '0')
        return if (padded.length > 9) padded.takeLast(9) else padded
    }
}
