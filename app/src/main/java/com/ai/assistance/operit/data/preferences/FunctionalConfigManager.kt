package com.ai.assistance.operit.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.ai.assistance.operit.data.config.model.getModelList
import com.ai.assistance.operit.data.config.model.getPreferredModelIndex
import com.ai.assistance.operit.data.config.model.getValidModelIndex
import com.ai.assistance.operit.data.model.FunctionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// 为功能配置创建专用的DataStore
private val Context.functionalConfigDataStore: DataStore<Preferences> by
        versionedPreferencesDataStore(
                name = "functional_configs",
                currentVersion = 2,
        ) { appContext ->
            preferenceSchemaMigration { version, preferences ->
                when (version) {
                    0 -> FunctionalConfigManager.migratePreferencesFromVersionZero(preferences)
                    1 -> {
                        val configs = ModelConfigManager(appContext).configSummariesFlow.first()
                        FunctionalConfigManager.migratePreferencesFromVersionOne(
                            preferences,
                            configs.associate { it.id to it.modelName },
                        )
                    }
                    else -> missingPreferencesSchemaMigration(version)
                }
            }
        }

/** 功能绑定以配置 ID 和模型 ID 标识所选模型，保留旧索引以兼容既有数据。 */
@Serializable
data class FunctionConfigMapping(
    val configId: String = FunctionalConfigManager.DEFAULT_CONFIG_ID,
    val modelIndex: Int = 0,
    val enableThinking: Boolean = false,
    val thinkingOptionId: String = "",
    val modelId: String? = null,
) {
    internal fun resolveModelIndex(modelName: String): Int =
        getValidModelIndex(modelName, modelIndex, modelId)

    internal fun resolveModelId(modelName: String): String {
        val models = getModelList(modelName)
        return models.getOrNull(getValidModelIndex(models, modelIndex, modelId)).orEmpty()
    }

    internal fun preferredModelIndex(models: List<String>): Int =
        getPreferredModelIndex(models, modelIndex, modelId)
}

internal data class FunctionConfigMappingRepair(
    val mapping: Map<FunctionType, FunctionConfigMapping>,
    val affectedFunctions: List<FunctionType>,
)

internal fun remapDeletedConfigReferences(
    mapping: Map<FunctionType, FunctionConfigMapping>,
    deletedConfigId: String,
): FunctionConfigMappingRepair {
    val updatedMapping = mapping.toMutableMap()
    val affectedFunctions = mapping
        .filterValues { it.configId == deletedConfigId }
        .keys
        .sortedBy { it.name }

    affectedFunctions.forEach { functionType ->
        updatedMapping[functionType] = FunctionConfigMapping(
            configId = if (functionType == FunctionType.MEMORY_EMBEDDING) "" else FunctionalConfigManager.DEFAULT_CONFIG_ID,
            modelIndex = 0,
        )
    }

    return FunctionConfigMappingRepair(
        mapping = updatedMapping,
        affectedFunctions = affectedFunctions,
    )
}

/** 管理不同功能使用的模型配置 这个类用于将FunctionType映射到对应的ModelConfigID */
class FunctionalConfigManager(
    private val context: Context,
    private val configDataStore: DataStore<Preferences> = context.functionalConfigDataStore,
) {

    // 定义key
    companion object {
        // 功能配置映射key
        val FUNCTION_CONFIG_MAPPING = stringPreferencesKey("function_config_mapping")

        // 默认映射值
        const val DEFAULT_CONFIG_ID = "default"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        internal fun migratePreferencesFromVersionZero(preferences: MutablePreferences) {
            val mapping = readSchemaZeroMapping(preferences[FUNCTION_CONFIG_MAPPING])
            writeFunctionConfigMapping(preferences, mapping)
        }

        internal fun migratePreferencesFromVersionOne(
            preferences: MutablePreferences,
            modelNamesByConfig: Map<String, String>,
        ) {
            writeFunctionConfigMapping(
                preferences,
                captureModelIds(readFunctionConfigMapping(preferences), modelNamesByConfig),
            )
        }

        private fun captureModelIds(
            mapping: Map<FunctionType, FunctionConfigMapping>,
            modelNamesByConfig: Map<String, String>,
        ): Map<FunctionType, FunctionConfigMapping> = mapping.mapValues { (functionType, binding) ->
            val modelNames = modelNamesByConfig[binding.configId]
            if (binding.modelId != null || modelNames == null) {
                binding
            } else {
                val models = getModelList(modelNames)
                val index = if (functionType == FunctionType.MEMORY_EMBEDDING) {
                    binding.modelIndex
                } else {
                    getValidModelIndex(models, binding.modelIndex)
                }
                binding.copy(modelId = models.getOrNull(index))
            }
        }

        private fun readSchemaZeroMapping(raw: String?): Map<FunctionType, FunctionConfigMapping> {
            if (raw.isNullOrBlank() || raw == "{}") {
                return defaultMapping()
            }

            val decoded =
                    try {
                        json.decodeFromString<Map<String, FunctionConfigMapping>>(raw)
                    } catch (error: SerializationException) {
                        json.decodeFromString<Map<String, String>>(raw)
                                .mapValues { (_, configId) -> FunctionConfigMapping(configId, 0) }
                    }

            return normalizeMapping(decoded)
        }

        private fun readFunctionConfigMapping(
                preferences: Preferences
        ): Map<FunctionType, FunctionConfigMapping> {
            val raw = preferences[FUNCTION_CONFIG_MAPPING]
            if (raw.isNullOrBlank() || raw == "{}") {
                return defaultMapping()
            }
            return normalizeMapping(json.decodeFromString<Map<String, FunctionConfigMapping>>(raw))
        }

        private fun writeFunctionConfigMapping(
                preferences: MutablePreferences,
                mapping: Map<FunctionType, FunctionConfigMapping>
        ) {
            val stringMapping = mapping.entries.associate { it.key.name to it.value }
            preferences[FUNCTION_CONFIG_MAPPING] = json.encodeToString(stringMapping)
        }

        private fun normalizeMapping(
                decoded: Map<String, FunctionConfigMapping>
        ): Map<FunctionType, FunctionConfigMapping> {
            val normalized = defaultMapping().toMutableMap()
            val functionTypesByName = FunctionType.values().associateBy { it.name }
            decoded.forEach { (key, value) ->
                val functionType = functionTypesByName[key] ?: return@forEach
                normalized[functionType] = value
            }
            return normalized
        }

        private fun defaultMapping(): Map<FunctionType, FunctionConfigMapping> {
            return FunctionType.values().associateWith { functionType ->
                FunctionConfigMapping(if (functionType == FunctionType.MEMORY_EMBEDDING) "" else DEFAULT_CONFIG_ID, 0)
            }
        }
    }

    // 获取完整的功能配置映射（包含modelIndex）
    val functionConfigMappingWithIndexFlow: Flow<Map<FunctionType, FunctionConfigMapping>> =
            configDataStore.data.map { preferences ->
                readFunctionConfigMapping(preferences)
            }

    // 获取功能配置映射（保持向后兼容）
    val functionConfigMappingFlow: Flow<Map<FunctionType, String>> =
            functionConfigMappingWithIndexFlow.map { mapping ->
                mapping.entries.associate { it.key to it.value.configId }
            }

    // 保存功能配置映射（保持向后兼容）
    suspend fun saveFunctionConfigMapping(mapping: Map<FunctionType, String>) {
        saveFunctionConfigMappingWithIndex(mapping.mapValues { (_, configId) -> FunctionConfigMapping(configId) })
    }

    // 保存功能配置映射（包含modelIndex）
    suspend fun saveFunctionConfigMappingWithIndex(mapping: Map<FunctionType, FunctionConfigMapping>) {
        val needsModelIds = mapping.values.any { it.modelId == null && it.configId.isNotBlank() }
        val resolved = if (needsModelIds) {
            val modelsByConfig = ModelConfigManager(context).getAllConfigSummaries().associate { it.id to it.modelName }
            captureModelIds(mapping, modelsByConfig)
        } else {
            mapping
        }
        configDataStore.edit { preferences ->
            writeFunctionConfigMapping(preferences, resolved)
        }
    }

    // 获取指定功能的配置ID
    suspend fun getConfigIdForFunction(functionType: FunctionType): String {
        val mapping = functionConfigMappingFlow.first()
        return mapping.getValue(functionType)
    }

    // 获取指定功能的完整配置（包含modelIndex）
    suspend fun getConfigMappingForFunction(functionType: FunctionType): FunctionConfigMapping {
        val mapping = functionConfigMappingWithIndexFlow.first()
        return mapping.getValue(functionType)
    }

    // 设置指定功能的配置ID
    suspend fun setConfigForFunction(functionType: FunctionType, configId: String) {
        setConfigForFunction(functionType, configId, 0)
    }

    // 设置指定功能的配置ID和模型索引
    suspend fun setConfigForFunction(functionType: FunctionType, configId: String, modelIndex: Int) {
        val modelId = if (configId.isNotBlank()) {
            ModelConfigManager(context).getModelConfig(configId)
                ?.let { config ->
                    val models = getModelList(config.modelName)
                    val index = if (functionType == FunctionType.MEMORY_EMBEDDING) modelIndex else getValidModelIndex(models, modelIndex)
                    models.getOrNull(index)
                }
        } else {
            null
        }
        setConfigForFunction(functionType, configId, modelIndex, modelId)
    }

    internal suspend fun setConfigForFunction(
        functionType: FunctionType,
        configId: String,
        modelIndex: Int,
        modelId: String?,
    ) {
        updateFunctionBinding(functionType) { current ->
            current.copy(configId = configId, modelIndex = modelIndex, modelId = modelId)
        }
    }

    suspend fun setThinkingForFunction(
            functionType: FunctionType,
            enableThinking: Boolean,
            thinkingOptionId: String
    ) {
        updateFunctionBinding(functionType) { current ->
            current.copy(enableThinking = enableThinking, thinkingOptionId = thinkingOptionId)
        }
    }

    private suspend fun updateFunctionBinding(
        functionType: FunctionType,
        transform: (FunctionConfigMapping) -> FunctionConfigMapping,
    ) {
        configDataStore.edit { preferences ->
            val mapping = readFunctionConfigMapping(preferences).toMutableMap()
            mapping[functionType] = transform(mapping.getValue(functionType))
            writeFunctionConfigMapping(preferences, mapping)
        }
    }

    // 重置指定功能的配置为默认
    suspend fun resetFunctionConfig(functionType: FunctionType) {
        setConfigForFunction(functionType, if (functionType == FunctionType.MEMORY_EMBEDDING) "" else DEFAULT_CONFIG_ID)
    }

    // 重置所有功能配置为默认
    suspend fun resetAllFunctionConfigs() {
        val defaultMapping = defaultMapping()
        saveFunctionConfigMappingWithIndex(defaultMapping)
    }
}
