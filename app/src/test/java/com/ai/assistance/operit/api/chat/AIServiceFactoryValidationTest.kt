package com.ai.assistance.operit.api.chat

import android.content.Context
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.config.model.ApiProviderType
import com.ai.assistance.operit.data.config.model.ModelConfigData
import com.ai.assistance.operit.data.preferences.ModelConfigManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.Mockito

class AIServiceFactoryValidationTest {
    @Test
    fun missingModelIsRejectedBeforeInitializingAnyProvider() {
        val context = Mockito.mock(Context::class.java)
        val manager = Mockito.mock(ModelConfigManager::class.java)
        Mockito.`when`(context.getString(R.string.chat_model_configuration_missing_model)).thenReturn("missing model")

        for (provider in ApiProviderType.entries) {
            for (model in listOf("", " ", ", ,")) {
                val error = assertThrows(IllegalArgumentException::class.java) {
                    AIServiceFactory.createService(config(provider, model), manager, context)
                }
                assertEquals(provider.name, "missing model", error.message)
            }
        }
        Mockito.verifyNoInteractions(manager)
    }

    @Test
    fun toolPkgDirectoryLooksUpProviderWithoutRequiringASelectedModel() = runBlocking {
        val context = Mockito.mock(Context::class.java)
        val providerId = "test-unregistered-ai-provider"
        val modelConfig = config(ApiProviderType.OTHER, "").copy(apiProviderTypeId = providerId)
        val result = runCatching { AIServiceFactory.listToolPkgModels(modelConfig, context) }
        assertEquals("ToolPkg AI provider not found: $providerId", result.exceptionOrNull()?.message)
        Mockito.verifyNoInteractions(context)
    }

    private fun config(provider: ApiProviderType, model: String) = ModelConfigData(
        id = "provider-validation",
        name = "Provider validation",
        apiProviderType = provider,
        apiProviderTypeId = provider.name,
        modelName = model,
    )
}
