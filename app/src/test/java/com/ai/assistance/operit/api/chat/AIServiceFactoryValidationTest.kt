package com.ai.assistance.operit.api.chat

import android.content.Context
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.config.model.ApiProviderType
import com.ai.assistance.operit.data.config.model.ModelConfigData
import com.ai.assistance.operit.data.config.model.ModelOption
import com.ai.assistance.operit.data.preferences.ModelConfigManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
    fun toolPkgDirectoryLoadsModelsWithoutRequiringASelectedModel() = runBlocking {
        val requestContext = Mockito.mock(Context::class.java)
        val modelConfig = config(ApiProviderType.OTHER, "").copy(apiProviderTypeId = "test-ai-provider")
        val models = listOf(ModelOption(id = "test-model", name = "Test model"))
        val delegate = Mockito.mock(AIService::class.java)
        val service = object : AIService by delegate {
            override suspend fun getModelsList(context: Context): Result<List<ModelOption>> {
                assertSame(requestContext, context)
                return Result.success(models)
            }
        }

        val result = AIServiceFactory.listToolPkgModels(modelConfig, requestContext) { receivedConfig ->
            assertSame(modelConfig, receivedConfig)
            service
        }

        assertEquals(models, result)
        Mockito.verify(delegate).release()
    }

    private fun config(provider: ApiProviderType, model: String) = ModelConfigData(
        id = "provider-validation",
        name = "Provider validation",
        apiProviderType = provider,
        apiProviderTypeId = provider.name,
        modelName = model,
    )
}
