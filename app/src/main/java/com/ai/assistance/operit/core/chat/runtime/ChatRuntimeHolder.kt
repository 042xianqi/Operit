package com.ai.assistance.operit.core.chat.runtime

import android.content.Context
import com.ai.assistance.operit.core.chat.hooks.ChatRuntimeHookContext
import com.ai.assistance.operit.core.chat.hooks.ChatRuntimeHookEvent
import com.ai.assistance.operit.core.chat.hooks.ChatRuntimeHookRegistry
import com.ai.assistance.operit.data.model.InputProcessingState
import com.ai.assistance.operit.services.ChatServiceCore
import com.ai.assistance.operit.services.core.ChatSelectionMode
import com.ai.assistance.operit.util.logging.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class ChatRuntimeHolder private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _activeConversationCount = MutableStateFlow(0)
    val activeConversationCount: StateFlow<Int> = _activeConversationCount.asStateFlow()
    private val _currentSessionToolCount = MutableStateFlow(0)
    val currentSessionToolCount: StateFlow<Int> = _currentSessionToolCount.asStateFlow()

    private val mainCore = createCore(ChatSelectionMode.FOLLOW_GLOBAL)
    private val attachedFloatingCore = MutableStateFlow<ChatServiceCore?>(null)
    // 只有悬浮窗或显式使用悬浮运行时的任务才创建实例并恢复历史。
    private val floatingCore by lazy {
        createCore(ChatSelectionMode.LOCAL_ONLY).also { core ->
            registerCore(ChatRuntimeSlot.FLOATING, core)
            attachedFloatingCore.value = core
        }
    }

    init {
        registerCore(ChatRuntimeSlot.MAIN, mainCore)
        observeStats()
        runtimeScope.launch {
            mainCore.currentChatId.collect { chatId ->
                if (chatId != null) syncMainChatSelectionToFloating(chatId)
            }
        }
    }

    fun getCore(slot: ChatRuntimeSlot): ChatServiceCore = when (slot) {
        ChatRuntimeSlot.MAIN -> mainCore
        ChatRuntimeSlot.FLOATING -> floatingCore
    }

    private fun createCore(selectionMode: ChatSelectionMode): ChatServiceCore =
        ChatServiceCore(
            context = appContext,
            coroutineScope = runtimeScope,
            selectionMode = selectionMode,
        )

    private data class RuntimeActivity(
        val activeChatIds: Set<String>,
        val toolCountsByChatId: Map<String, Int>,
    )

    private fun observeActivity(core: ChatServiceCore) = combine(
        core.activeStreamingChatIds,
        core.currentTurnToolInvocationCountByChatId,
    ) { activeChatIds, toolCounts -> RuntimeActivity(activeChatIds, toolCounts) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeStats() {
        val floatingActivity = attachedFloatingCore.flatMapLatest { core ->
            if (core == null) flowOf(RuntimeActivity(emptySet(), emptyMap())) else observeActivity(core)
        }
        runtimeScope.launch {
            combine(observeActivity(mainCore), floatingActivity) { main, floating ->
                main to floating
            }.collect { (main, floating) ->
                _activeConversationCount.value = (main.activeChatIds + floating.activeChatIds).size
                _currentSessionToolCount.value =
                    countCurrentTurnToolsForActiveChats(main.activeChatIds, main.toolCountsByChatId) +
                        countCurrentTurnToolsForActiveChats(floating.activeChatIds, floating.toolCountsByChatId)
            }
        }
    }

    private data class RuntimeHookObservation(
        val stateByChatId: Map<String, InputProcessingState>,
        val activeChatIds: Set<String>,
        val toolInvocationCountByChatId: Map<String, Int>
    )

    private fun observeRuntimeHooks(slot: ChatRuntimeSlot, core: ChatServiceCore) {
        val previousStates = mutableMapOf<String, InputProcessingState>()
        runtimeScope.launch {
            combine(
                core.inputProcessingStateByChatId,
                core.activeStreamingChatIds,
                core.currentTurnToolInvocationCountByChatId
            ) { stateByChatId, activeChatIds, toolInvocationCountByChatId ->
                RuntimeHookObservation(
                    stateByChatId = stateByChatId,
                    activeChatIds = activeChatIds,
                    toolInvocationCountByChatId = toolInvocationCountByChatId
                )
            }.collect { observation ->
                observation.stateByChatId.forEach { (chatId, state) ->
                    if (chatId == DEFAULT_CHAT_KEY) {
                        return@forEach
                    }
                    if (previousStates[chatId] == state) {
                        return@forEach
                    }
                    previousStates[chatId] = state
                    ChatRuntimeHookRegistry.dispatchAsync(
                        event = ChatRuntimeHookEvent.STATE_CHANGED,
                        context =
                            ChatRuntimeHookContext(
                                context = appContext,
                                chatId = chatId,
                                slot = slot,
                                state = state,
                                activeChatIds = observation.activeChatIds,
                                currentTurnToolInvocationCount =
                                    observation.toolInvocationCountByChatId[chatId] ?: 0,
                                activeConversationCount = activeConversationCount.value,
                                currentSessionToolCount = currentSessionToolCount.value
                            )
                    )
                }

                val activeStateChatIds = observation.stateByChatId.keys.toSet()
                val iterator = previousStates.keys.iterator()
                while (iterator.hasNext()) {
                    val chatId = iterator.next()
                    if (chatId !in activeStateChatIds) {
                        iterator.remove()
                    }
                }
            }
        }
    }

    private fun countCurrentTurnToolsForActiveChats(
        activeChatIds: Set<String>,
        countMap: Map<String, Int>
    ): Int {
        return activeChatIds.sumOf { chatId -> countMap[chatId] ?: 0 }
    }

    private fun registerCore(slot: ChatRuntimeSlot, core: ChatServiceCore) {
        val targetSlot = when (slot) {
            ChatRuntimeSlot.MAIN -> ChatRuntimeSlot.FLOATING
            ChatRuntimeSlot.FLOATING -> ChatRuntimeSlot.MAIN
        }
        // 只需清空已创建的另一个运行时，首次打开悬浮窗时会读取数据库。
        core.setAdditionalOnTokenStatisticsCleared { chatId ->
            findAttachedCore(targetSlot)?.getTokenStatisticsDelegate()?.clearChatTokenStatistics(chatId)
        }
        registerTurnSync(core, slot, targetSlot)
        observeRuntimeHooks(slot, core)
    }

    private fun findAttachedCore(slot: ChatRuntimeSlot): ChatServiceCore? = when (slot) {
        ChatRuntimeSlot.MAIN -> mainCore
        ChatRuntimeSlot.FLOATING -> attachedFloatingCore.value
    }

    private fun registerTurnSync(
        sourceCore: ChatServiceCore,
        sourceSlot: ChatRuntimeSlot,
        targetSlot: ChatRuntimeSlot,
    ) {
        sourceCore.setAdditionalOnTurnComplete { chatId, statistics ->
            if (chatId.isNullOrBlank()) {
                return@setAdditionalOnTurnComplete
            }
            val targetCore = findAttachedCore(targetSlot) ?: return@setAdditionalOnTurnComplete
            if (targetCore.currentChatId.value != chatId) {
                return@setAdditionalOnTurnComplete
            }

            runtimeScope.launch {
                try {
                    targetCore.reloadChatMessagesSmart(chatId)
                    statistics?.let { (inputTokens, outputTokens, windowSize) ->
                        targetCore.getTokenStatisticsDelegate()
                            .setTokenCounts(chatId, inputTokens, outputTokens, windowSize)
                    }
                    AppLogger.d(
                        TAG,
                        "跨 Session smart 同步完成: $sourceSlot -> $targetSlot, chatId=$chatId, statistics=$statistics"
                    )
                } catch (e: Exception) {
                    AppLogger.e(
                        TAG,
                        "跨 Session smart 同步失败: $sourceSlot -> $targetSlot, chatId=$chatId",
                        e
                    )
                }
            }
        }
    }

    fun syncMainChatSelectionToFloating(chatId: String) {
        if (chatId.isBlank()) return
        val targetCore = attachedFloatingCore.value ?: return
        if (targetCore.currentChatId.value == chatId) {
            return
        }

        try {
            targetCore.switchChatLocal(chatId)
            AppLogger.d(
                TAG,
                "跨 Session 当前聊天同步: MAIN -> FLOATING, chatId=$chatId"
            )
        } catch (e: Exception) {
            AppLogger.e(
                TAG,
                "跨 Session 当前聊天同步失败: MAIN -> FLOATING, chatId=$chatId",
                e
            )
        }
    }

    companion object {
        private const val TAG = "ChatRuntimeHolder"
        private const val DEFAULT_CHAT_KEY = "__DEFAULT_CHAT__"

        @Volatile
        private var instance: ChatRuntimeHolder? = null

        fun getInstance(context: Context): ChatRuntimeHolder {
            return instance ?: synchronized(this) {
                instance ?: ChatRuntimeHolder(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
