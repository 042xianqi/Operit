package com.ai.assistance.operit.services.core

import com.ai.assistance.operit.core.chat.tools.timing.ToolTimingState
import com.ai.assistance.operit.core.chat.voice.VoiceAnalysis
import com.ai.assistance.operit.core.chat.voice.VoiceMessageMarkup
import com.ai.assistance.operit.core.chat.voice.VoiceMessageData

import android.content.Context
import com.ai.assistance.operit.util.logging.AppLogger
import com.ai.assistance.operit.util.android.LocaleUtils
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ai.assistance.operit.R
import com.ai.assistance.operit.api.chat.EnhancedAIService
import com.ai.assistance.operit.core.chat.AIMessageManager
import com.ai.assistance.operit.core.chat.TurnInputInbox
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.ai.assistance.operit.core.chat.logMessageTiming
import com.ai.assistance.operit.core.chat.messageTimingNow
import com.ai.assistance.operit.core.tools.runtime.AIToolHandler
import com.ai.assistance.operit.core.tools.agent.PhoneAgentJobRegistry
import com.ai.assistance.operit.data.repository.ChatDraftRepository
import com.ai.assistance.operit.data.model.InputProcessingState as EnhancedInputProcessingState
import com.ai.assistance.operit.core.config.PromptFunctionType
import com.ai.assistance.operit.util.stream.SharedStream
import com.ai.assistance.operit.util.stream.TextStreamEventCarrier
import com.ai.assistance.operit.util.stream.TextStreamEventType
import com.ai.assistance.operit.util.stream.TextStreamRevisionTracker
import com.ai.assistance.operit.core.speech.text.TtsSegmenter
import com.ai.assistance.operit.ui.features.conversation.chat.waifu.WaifuMessageProcessor
import com.ai.assistance.operit.ui.features.conversation.chat.waifu.WaifuSegmentMessageStore
import com.ai.assistance.operit.util.stream.applyRevisionEvents
import com.ai.assistance.operit.data.preferences.ApiPreferences
import com.ai.assistance.operit.data.preferences.CharacterCardManager
import com.ai.assistance.operit.data.preferences.WaifuPreferences
import com.ai.assistance.operit.data.preferences.FunctionalConfigManager
import com.ai.assistance.operit.data.preferences.ModelConfigManager
import com.ai.assistance.operit.data.preferences.UserPreferencesManager
import com.ai.assistance.operit.ui.features.conversation.workspace.WorkspaceBackupManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import com.ai.assistance.operit.core.tools.runtime.ToolProgressBus
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext
import com.ai.assistance.operit.core.chat.attachment.AttachmentInfo
import com.ai.assistance.operit.core.chat.message.ChatMessageTimestampAllocator
import com.ai.assistance.operit.core.chat.runtime.ChatTurnOptions
import com.ai.assistance.operit.data.model.InputProcessingState
import com.ai.assistance.operit.data.config.model.ApiProviderType
import com.ai.assistance.operit.data.model.FunctionType
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.model.ChatMessageDisplayMode
import com.ai.assistance.operit.data.model.MessageSection

private data class StreamingMessageSnapshot(val content: String, val rawChars: Int, val revisionCount: Int)

/** 周期根快照不在构造时解析整轮，实际保存的分段仍由标准解析器生成。 */
private fun ChatMessage.withStreamingContent(content: String, frozen: Boolean = false): ChatMessage =
    copy(
        content = "",
        sections = emptyList(),
        contentStream = if (frozen) null else contentStream,
        displayMode = if (frozen) ChatMessageDisplayMode.ASSISTANT_INTERMEDIATE else displayMode,
    ).also { it.content = content }

private fun ChatMessage.waifuToolCallCount(): Int = sections.count { it is MessageSection.ToolCall }

internal fun ChatMessage.bindWaifuToolTimings(previous: ChatMessage?, turnState: ToolTimingState): ChatMessage {
    // sections 由 ChatMessage 使用标准 codec 解析；结果和代码中的工具示例不占调用位置。
    val startIndex = previous?.let { it.toolTimingStartIndex + it.waifuToolCallCount() } ?: 0
    val holder = turnState.takeIf { waifuToolCallCount() > 0 }
    return if (toolTimingState === holder && toolTimingStartIndex == startIndex) this
    else copy(toolTimingState = holder, toolTimingStartIndex = startIndex)
}

internal fun ChatMessage.freezeWaifuSegment(sourceMessage: ChatMessage): ChatMessage =
    freezeToolTimings().copy(
        inputTokens = sourceMessage.inputTokens,
        outputTokens = sourceMessage.outputTokens,
        cachedInputTokens = sourceMessage.cachedInputTokens,
        sentAt = sourceMessage.sentAt,
        outputDurationMs = sourceMessage.outputDurationMs,
        waitDurationMs = sourceMessage.waitDurationMs,
        completedAt = sourceMessage.completedAt,
    )

/** Cancellation bypasses provider EOF finalization, so close only Operit's own reasoning envelope. */
internal fun finalizeInterruptedStreamingContent(content: String): String {
    val markup = Regex(
        "```[\\s\\S]*?(?:```|$)|~~~[\\s\\S]*?(?:~~~|$)|`[^`\\n]*(?:`|$)|</?think>",
        RegexOption.IGNORE_CASE,
    )
    var open = false
    markup.findAll(content).forEach { match ->
        when (match.value.lowercase()) {
            "<think>" -> open = true
            "</think>" -> open = false
        }
    }
    return if (open) "$content</think>" else content
}

/** 委托类，负责处理消息处理相关功能 */
class MessageProcessingDelegate(
        private val context: Context,
        private val coroutineScope: CoroutineScope,
        private val getEnhancedAiService: () -> EnhancedAIService?,
        private val getFullChatHistory: suspend (String) -> List<ChatMessage>,
        private val getRuntimeChatHistory: suspend (String) -> List<ChatMessage>,
        private val hasUserMessage: suspend (String) -> Boolean,
        private val addMessageToChat: suspend (String, ChatMessage) -> Unit,
        private val resolveVoiceMessage: suspend (String, VoiceMessageData, VoiceAnalysis) -> List<ChatMessage>,
        private val retractStreamingMessages: suspend (String, List<Long>) -> Unit,
        private val saveCurrentChat: suspend (chatId: String?) -> Unit,
        private val showErrorMessage: (String) -> Unit,
        private val updateChatTitle: (chatId: String, title: String) -> Unit,
        private val getChatTitle: (chatId: String) -> String?,
        private val onTurnComplete:
            suspend (chatId: String?, service: EnhancedAIService, nextWindowSize: Long?, turnOptions: ChatTurnOptions) -> Unit,
        private val onTokenLimitExceeded: suspend (
            chatId: String?,
            roleCardId: String?,
            isGroupOrchestrationTurn: Boolean,
            groupParticipantNamesText: String?
        ) -> Unit,
        // 添加自动朗读相关的回调
        private val getIsAutoReadEnabled: () -> Boolean,
        private var speakMessageHandler: (String, Boolean) -> Unit
) {
    companion object {
        private const val TAG = "MessageProcessingDelegate"
        private const val STREAM_SCROLL_THROTTLE_MS = 200L
        private const val STREAM_PERSIST_INTERVAL_MS = 1000L
        private const val AUTO_READ_PREVIEW_MAX = 48

        internal fun completeInterruptedMessage(
            streamingMessage: ChatMessage,
            finalContent: String,
            snapshot: TurnCancellationSnapshot?,
            completedAt: Long,
        ): ChatMessage {
            streamingMessage.toolTimingState?.stopActive(messageTimingNow())
            val messageWithMetrics =
                snapshot?.let { stats ->
                    streamingMessage.copy(
                        inputTokens = stats.inputTokens,
                        outputTokens = stats.outputTokens,
                        cachedInputTokens = stats.cachedInputTokens,
                        sentAt = stats.sentAt.takeIf { it > 0L } ?: streamingMessage.sentAt,
                        outputDurationMs = stats.outputDurationMs,
                        waitDurationMs = stats.waitDurationMs,
                    )
                } ?: streamingMessage
            return messageWithMetrics.freezeToolTimings(finalContent).copy(
                contentStream = null,
                completedAt = completedAt,
            )
        }
    }



    private fun fallbackConversationTitle(userText: String, attachments: List<AttachmentInfo>): String {
        return attachments.firstOrNull()?.fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.new_conversation)
    }

    private fun launchConversationTitleGeneration(
        chatId: String,
        userText: String,
        attachments: List<AttachmentInfo>,
        fallbackTitle: String
    ) {
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val generatedTitle = EnhancedAIService.getChatInstance(context, chatId)
                    .generateConversationTitle(
                        userText = VoiceMessageMarkup.toModelText(userText),
                        attachmentFileNames = attachments.map { it.fileName }
                    )
                    .trim()
                if (generatedTitle.isNotBlank() && getChatTitle(chatId) == fallbackTitle) {
                    updateChatTitle(chatId, generatedTitle)
                }
            } catch (e: Exception) {
                AppLogger.e(TAG, "生成对话标题失败", e)
            }
        }
    }

    private fun speechPreview(text: String): String {
        return text.replace("\n", "\\n").take(AUTO_READ_PREVIEW_MAX)
    }

    // 角色卡管理器
    private val characterCardManager = CharacterCardManager.getInstance(context)
    
    // 模型配置管理器
    private val modelConfigManager = ModelConfigManager(context)
    
    // 功能配置管理器，用于获取正确的模型配置ID
    private val functionalConfigManager = FunctionalConfigManager(context)

    private val _userMessage = MutableStateFlow(TextFieldValue(""))
    val userMessage: StateFlow<TextFieldValue> = _userMessage.asStateFlow()
    private val chatDraftRepository = ChatDraftRepository(context)
    @Volatile
    private var activeDraftChatId: String? = null

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _activeStreamingChatIds = MutableStateFlow<Set<String>>(emptySet())
    val activeStreamingChatIds: StateFlow<Set<String>> = _activeStreamingChatIds.asStateFlow()

    private val _inputProcessingStateByChatId =
        MutableStateFlow<Map<String, EnhancedInputProcessingState>>(emptyMap())
    val inputProcessingStateByChatId: StateFlow<Map<String, EnhancedInputProcessingState>> =
        _inputProcessingStateByChatId.asStateFlow()

    private val _scrollToBottomEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val scrollToBottomEvent = _scrollToBottomEvent.asSharedFlow()

    private val _nonFatalErrorEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val nonFatalErrorEvent = _nonFatalErrorEvent.asSharedFlow()

    /**
     * Publish host-side hook notices through the same stream used by AI retry messages.
     * This keeps prompt-hook timeout feedback visible in the floating chat Toast host instead of
     * creating a second notification channel from the synchronous hook bridge.
     */
    fun reportNonFatalError(message: String) {
        if (message.isBlank()) {
            return
        }
        coroutineScope.launch {
            _nonFatalErrorEvent.emit(message)
        }
    }

    private val _turnCompleteCounterByChatId = MutableStateFlow<Map<String, Long>>(emptyMap())
    val turnCompleteCounterByChatId: StateFlow<Map<String, Long>> =
        _turnCompleteCounterByChatId.asStateFlow()
    private val _currentTurnToolInvocationCountByChatId =
        MutableStateFlow<Map<String, Int>>(emptyMap())
    val currentTurnToolInvocationCountByChatId: StateFlow<Map<String, Int>> =
        _currentTurnToolInvocationCountByChatId.asStateFlow()
    private class TurnSteeringState(val turnId: Long) {
        val inputInbox = TurnInputInbox()
        @Volatile var prepareSteeringInput: (suspend (String, List<AttachmentInfo>, ChatMessage?) -> String)? = null
        @Volatile var canSteer = false
        val transcriptMutex = Mutex()
        val steeredTranscript = SteeredTranscript()
        var persistedRawChars = 0
        var persistedRevisionCount = 0
        var streamingWritesClosed = false
    }

    private data class ActiveStreamingTurn(
        val message: ChatMessage,
        val steering: TurnSteeringState,
        val segmentedMessages: MutableList<ChatMessage>? = null,
    )

    // 当前活跃的AI响应流
    private data class ChatRuntime(
        @Volatile var steering: TurnSteeringState? = null,
        @Volatile var sendJob: Job? = null,
        @Volatile var sendPhase: String = "idle",
        var responseStream: SharedStream<String>? = null,
        // 取消收尾必须持有运行态对象；Room 不保存 contentStream，重载后无法识别当前流消息。
        var activeStreamingTurn: ActiveStreamingTurn? = null,
        var streamCollectionJob: Job? = null,
        var stateCollectionJob: Job? = null,
        var currentTurnOptions: ChatTurnOptions = ChatTurnOptions(),
        var requestSentAt: Long = 0L,
        var requestStartElapsed: Long = 0L,
        var firstResponseElapsed: Long? = null,
        val turnSequence: AtomicLong = AtomicLong(0L),
        @Volatile var activeTurnId: Long = 0L,
        val cancellationMutex: Mutex = Mutex(),
        @Volatile var cancellationInProgress: Boolean = false,
        val isLoading: MutableStateFlow<Boolean> = MutableStateFlow(false)
    )

    private val chatRuntimes = ConcurrentHashMap<String, ChatRuntime>()

    internal suspend fun liveWaifuTimingSnapshot(chatId: String): List<ChatMessage> = withContext(Dispatchers.Main) {
        // 分段只在主线程增删，跨会话加载也在这里取得一致快照，不创建新的运行态。
        chatRuntimes[chatKey(chatId)]?.activeStreamingTurn?.segmentedMessages
            ?.filter { it.toolTimingState != null }.orEmpty()
    }

    fun steeringTurnId(chatId: String): String? =
        chatRuntimes[chatId]?.steering?.takeIf { it.canSteer && it.inputInbox.isOpen() }?.inputInbox?.turnId

    suspend fun prepareSteeringInput(
        chatId: String, expectedTurnId: String, text: String, attachments: List<AttachmentInfo>,
        replyToMessage: ChatMessage? = null,
    ): String? {
        val runtime = chatRuntimes[chatId] ?: return null
        val state = runtime.steering ?: return null
        if (!state.canSteer || state.inputInbox.turnId != expectedTurnId) return null
        if (attachments.isEmpty() && replyToMessage == null) return text
        val prepared = state.prepareSteeringInput?.invoke(text, attachments, replyToMessage)
        return prepared.takeIf { runtime.steering === state && state.canSteer }
    }

    fun pendingTurnInputKind(chatId: String): TurnInputInbox.PendingInputKind? =
        chatRuntimes[chatId]?.steering?.inputInbox?.pendingInputKind()

    fun trySteerMessage(chatId: String, expectedTurnId: String, input: TurnInputInbox.Input): Boolean {
        val runtime = chatRuntimes[chatId] ?: return false
        val state = runtime.steering ?: return false
        val inbox = state.inputInbox
        return inbox.turnId == expectedTurnId && state.canSteer && runtime.activeTurnId == state.turnId && runtime.isLoading.value &&
            inbox.offer(input)
    }

    internal fun turnInputInbox(chatId: String): TurnInputInbox? =
        chatRuntimes[chatId]?.steering?.takeIf { it.canSteer }?.inputInbox

    private suspend fun persistAssistantMessage(chatId: String, message: ChatMessage, steering: TurnSteeringState) {
        steering.transcriptMutex.withLock {
            steering.steeredTranscript.project(message).forEach { addMessageToChat(chatId, it) }
        }
    }
    private val lastScrollEmitMsByChatKey = ConcurrentHashMap<String, AtomicLong>()
    private val suppressIdleCompletedStateByChatId = ConcurrentHashMap<String, Boolean>()
    private val pendingAsyncSummaryUiByChatId = ConcurrentHashMap<String, EnhancedInputProcessingState.Summarizing>()

    private fun chatKey(chatId: String?): String = chatId ?: "__DEFAULT_CHAT__"

    private fun tryEmitScrollToBottomThrottled(chatId: String?) {
        val key = chatKey(chatId)
        val now = System.currentTimeMillis()
        val last = lastScrollEmitMsByChatKey.getOrPut(key) { AtomicLong(0L) }
        val prev = last.get()
        if (now - prev >= STREAM_SCROLL_THROTTLE_MS && last.compareAndSet(prev, now)) {
            _scrollToBottomEvent.tryEmit(Unit)
        }
    }

    private fun forceEmitScrollToBottom(chatId: String?) {
        val key = chatKey(chatId)
        lastScrollEmitMsByChatKey.getOrPut(key) { AtomicLong(0L) }.set(System.currentTimeMillis())
        _scrollToBottomEvent.tryEmit(Unit)
    }

    private fun runtimeFor(chatId: String?): ChatRuntime {
        val key = chatKey(chatId)
        return chatRuntimes[key] ?: ChatRuntime().also { chatRuntimes[key] = it }
    }

    private fun updateGlobalLoadingState() {
        val anyLoading = chatRuntimes.values.any { it.isLoading.value }
        val activeChatIds = chatRuntimes
            .filter { (_, runtime) -> runtime.isLoading.value }
            .keys
            .filter { it != "__DEFAULT_CHAT__" }
            .toSet()

        _activeStreamingChatIds.value = activeChatIds
        _isLoading.value = anyLoading
    }

    private fun isTerminalInputState(state: EnhancedInputProcessingState): Boolean {
        return state is EnhancedInputProcessingState.Idle ||
            state is EnhancedInputProcessingState.Completed
    }

    private fun setChatInputProcessingState(chatId: String?, state: EnhancedInputProcessingState) {
        if (chatId != null &&
            runtimeFor(chatId).isLoading.value &&
            isTerminalInputState(state)
        ) {
            return
        }
        if (chatId != null && suppressIdleCompletedStateByChatId.containsKey(chatId)) {
            if (isTerminalInputState(state)) {
                return
            }
        }
        if (state !is EnhancedInputProcessingState.ExecutingTool &&
            state !is EnhancedInputProcessingState.Summarizing
        ) {
            ToolProgressBus.clear()
        }
        val key = chatKey(chatId)
        val map = _inputProcessingStateByChatId.value.toMutableMap()
        map[key] = state
        _inputProcessingStateByChatId.value = map
    }

    fun setSuppressIdleCompletedStateForChat(chatId: String, suppress: Boolean) {
        if (suppress) {
            suppressIdleCompletedStateByChatId[chatId] = true
        } else {
            suppressIdleCompletedStateByChatId.remove(chatId)
        }
    }

    fun setPendingAsyncSummaryUiForChat(chatId: String, pending: Boolean) {
        if (pending) {
            pendingAsyncSummaryUiByChatId[chatId] = EnhancedInputProcessingState.Summarizing(context.getString(R.string.chat_compressing_history))
        } else {
            pendingAsyncSummaryUiByChatId.remove(chatId)
        }
    }

    /** 并行总结也记录最新标签，正常回复结束后使用该进度，不恢复成固定的“总结中”。 */
    fun setSummaryProgressForChat(chatId: String, message: String) {
        val state = EnhancedInputProcessingState.Summarizing(message)
        pendingAsyncSummaryUiByChatId.computeIfPresent(chatId) { _, _ -> state }
        if (_inputProcessingStateByChatId.value[chatId] is EnhancedInputProcessingState.Summarizing) {
            setChatInputProcessingState(chatId, state)
        }
    }

    fun setInputProcessingStateForChat(chatId: String, state: EnhancedInputProcessingState) {
        setChatInputProcessingState(chatId, state)
    }

    suspend fun buildUserMessageContentForGroupOrchestration(
        messageText: String,
        attachments: List<AttachmentInfo>,
        workspacePath: String?,
        workspaceEnv: String?,
        replyToMessage: ChatMessage?,
        chatId: String? = null
    ): String = withContext(Dispatchers.IO) {
        val totalStartTime = messageTimingNow()
        val configId = functionalConfigManager.getConfigIdForFunction(FunctionType.CHAT)
        val currentModelConfig = modelConfigManager.getModelConfigFlow(configId).first()
        val enableDirectImageProcessing = currentModelConfig.enableDirectImageProcessing
        val enableDirectFileProcessing =
            currentModelConfig.apiProviderType == ApiProviderType.OPENAI_CODEX &&
                enableDirectImageProcessing
        val enableDirectAudioProcessing = currentModelConfig.enableDirectAudioProcessing
        val enableDirectVideoProcessing = currentModelConfig.enableDirectVideoProcessing

        val finalMessageContent = AIMessageManager.buildUserMessageContent(
            context = context,
            messageText = messageText,
            attachments = attachments,
            workspacePath = workspacePath,
            workspaceEnv = workspaceEnv,
            replyToMessage = replyToMessage,
            enableDirectImageProcessing = enableDirectImageProcessing,
            enableDirectFileProcessing = enableDirectFileProcessing,
            enableDirectAudioProcessing = enableDirectAudioProcessing,
            enableDirectVideoProcessing = enableDirectVideoProcessing,
            chatId = chatId,
            onHookTimeout = { pluginIdentifier ->
                reportNonFatalError(
                    context.getString(
                        R.string.toolpkg_hook_timeout_continue_sending_with_plugin,
                        pluginIdentifier
                    )
                )
            }
        )
        logMessageTiming(
            stage = "delegate.groupOrchestration.buildUserMessageContent",
            startTimeMs = totalStartTime,
            details = "attachments=${attachments.size}, configId=$configId, finalLength=${finalMessageContent.length}"
        )
        finalMessageContent
    }

    fun getResponseStream(chatId: String): SharedStream<String>? {
        return chatRuntimes[chatKey(chatId)]?.responseStream
    }

    private fun resolveFinalContent(aiMessage: ChatMessage): String {
        val sharedStream = aiMessage.contentStream as? SharedStream<String>
        val replayChunks = sharedStream?.replayCache
        if (!replayChunks.isNullOrEmpty()) {
            val events = (aiMessage.contentStream as? TextStreamEventCarrier)
                ?.eventChannel?.replayCache.orEmpty()
            return applyRevisionEvents(replayChunks.joinToString(separator = ""), events)
        }
        return aiMessage.content
    }

    private fun syncSections(aiMessage: ChatMessage, content: String) {
        aiMessage.content = content
        aiMessage.sections = aiMessage.resolvedSections(content)
    }

    private fun ChatMessage.withTurnMetrics(
        inputTokens: Long,
        outputTokens: Long,
        cachedInputTokens: Long,
        sentAt: Long,
        outputDurationMs: Long,
        waitDurationMs: Long
    ): ChatMessage {
        return copy(
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            cachedInputTokens = cachedInputTokens,
            sentAt = sentAt,
            outputDurationMs = outputDurationMs,
            waitDurationMs = waitDurationMs
        )
    }

    internal data class TurnCancellationSnapshot(
        val inputTokens: Long,
        val outputTokens: Long,
        val cachedInputTokens: Long,
        val sentAt: Long,
        val outputDurationMs: Long,
        val waitDurationMs: Long,
    )

    private suspend fun persistWaifuTerminalSegments(
        chatId: String,
        segments: MutableList<ChatMessage>,
        sourceMessage: ChatMessage,
    ) = withContext(NonCancellable + Dispatchers.Main) {
        for (index in segments.indices) {
            val frozen = segments[index].freezeWaifuSegment(sourceMessage)
            segments[index] = frozen
            addMessageToChat(chatId, frozen)
        }
    }

    private fun readCurrentTurnCancellationSnapshot(chatId: String): TurnCancellationSnapshot? {
        val service =
            EnhancedAIService.getChatInstance(context, chatId)
                ?: getEnhancedAiService()
                ?: return null
        val runtime = runtimeFor(chatId)
        return runCatching {
            val snapshot = service.captureCurrentTurnTokenSnapshot()
            val sentAt = runtime.requestSentAt
            val firstResponseElapsed = runtime.firstResponseElapsed
            val waitDurationMs =
                if (runtime.requestStartElapsed > 0L && firstResponseElapsed != null) {
                    (firstResponseElapsed - runtime.requestStartElapsed).coerceAtLeast(0L)
                } else {
                    0L
                }
            val outputDurationMs =
                if (firstResponseElapsed != null) {
                    (messageTimingNow() - firstResponseElapsed).coerceAtLeast(0L)
                } else {
                    0L
                }
            TurnCancellationSnapshot(
                inputTokens = snapshot.inputTokens,
                outputTokens = snapshot.outputTokens,
                cachedInputTokens = snapshot.cachedInputTokens,
                sentAt = sentAt,
                outputDurationMs = outputDurationMs,
                waitDurationMs = waitDurationMs,
            )
        }.onFailure {
            AppLogger.w(TAG, "读取取消请求的统计快照失败", it)
        }.getOrNull()
    }

    private suspend fun detachStreamingAiMessage(
        chatId: String,
        activeTurn: ActiveStreamingTurn,
        snapshot: TurnCancellationSnapshot? = null,
    ) {
        val steering = activeTurn.steering
        val streamingMessage = activeTurn.message
        val finalContent = finalizeInterruptedStreamingContent(resolveFinalContent(streamingMessage))
        syncSections(streamingMessage, finalContent)
        val completedAt = System.currentTimeMillis()
        val finalMessage =
            completeInterruptedMessage(
                streamingMessage = streamingMessage,
                finalContent = finalContent,
                snapshot = snapshot,
                completedAt = completedAt,
            )
        val messages = getRuntimeChatHistory(chatId)
        withContext(Dispatchers.Main) {
            snapshot?.let { stats ->
                val matchingUserMessage =
                    messages.lastOrNull { message ->
                        message.sender == "user" &&
                            message.sentAt == (stats.sentAt.takeIf { it > 0L } ?: streamingMessage.sentAt)
                    }
                if (matchingUserMessage != null) {
                    addMessageToChat(
                        chatId,
                        matchingUserMessage.withTurnMetrics(
                            inputTokens = stats.inputTokens,
                            outputTokens = stats.outputTokens,
                            cachedInputTokens = stats.cachedInputTokens,
                            sentAt = stats.sentAt.takeIf { it > 0L } ?: matchingUserMessage.sentAt,
                            outputDurationMs = stats.outputDurationMs,
                            waitDurationMs = stats.waitDurationMs,
                        ),
                    )
                }
            }
            val segmentedMessages = activeTurn.segmentedMessages
            if (segmentedMessages == null) {
                persistAssistantMessage(chatId, finalMessage, steering)
            } else {
                persistWaifuTerminalSegments(chatId, segmentedMessages, finalMessage)
            }
        }
    }

    private suspend fun cancelMessageInternal(
        chatId: String,
        keepPartialResponse: Boolean,
        expectedTurnId: Long? = null,
    ) {
        val chatRuntime = runtimeFor(chatId)
        chatRuntime.cancellationMutex.withLock {
            val turnId = expectedTurnId ?: chatRuntime.activeTurnId
            if (!chatRuntime.isLoading.value || chatRuntime.activeTurnId != turnId) {
                return@withLock
            }

            chatRuntime.cancellationInProgress = true
            val steering = chatRuntime.steering
            steering?.canSteer = false
            steering?.inputInbox?.seal()
            val currentTurnOptions = chatRuntime.currentTurnOptions
            val activeTurn = chatRuntime.activeStreamingTurn
            val cancellationSnapshot =
                if (keepPartialResponse) readCurrentTurnCancellationSnapshot(chatId) else null
            val jobsToCancel =
                linkedSetOf<Job>().apply {
                    chatRuntime.sendJob?.let { add(it) }
                    chatRuntime.stateCollectionJob?.let { add(it) }
                    chatRuntime.streamCollectionJob?.let { add(it) }
                }

            try {
                clearCurrentTurnToolInvocationCount(chatId)
                AIMessageManager.cancelOperation(chatId)
                com.ai.assistance.operit.core.agent.SubagentCoordinator.getInstance(context).stopTree(chatId)

                jobsToCancel.forEach { job -> job.cancel() }
                jobsToCancel.forEach { job -> job.join() }

                if (activeTurn != null && keepPartialResponse) {
                    detachStreamingAiMessage(
                        chatId = chatId,
                        activeTurn = activeTurn,
                        snapshot = cancellationSnapshot,
                    )
                } else if (activeTurn != null && activeTurn.segmentedMessages != null) {
                    // 破坏性操作随即执行；只固定现有分段，不创建整轮消息。
                    activeTurn.message.toolTimingState?.stopActive(messageTimingNow())
                    persistWaifuTerminalSegments(
                        chatId, activeTurn.segmentedMessages,
                        activeTurn.message.copy(completedAt = System.currentTimeMillis()),
                    )
                }

                if (currentTurnOptions.persistTurn) {
                    withContext(Dispatchers.IO) { saveCurrentChat(chatId) }
                }
            } finally {
                steering?.steeredTranscript?.release()
                chatRuntime.cancellationInProgress = false
                if (chatRuntime.activeTurnId == turnId) {
                    chatRuntime.sendJob = null
                    chatRuntime.stateCollectionJob = null
                    chatRuntime.streamCollectionJob = null
                    chatRuntime.responseStream = null
                    chatRuntime.activeStreamingTurn = null
                    chatRuntime.currentTurnOptions = ChatTurnOptions()
                    chatRuntime.requestSentAt = 0L
                    chatRuntime.requestStartElapsed = 0L
                    chatRuntime.firstResponseElapsed = null
                    chatRuntime.isLoading.value = false
                    updateGlobalLoadingState()
                    setChatInputProcessingState(chatId, EnhancedInputProcessingState.Idle)
                }
            }
        }
    }

    fun cancelMessage(chatId: String) {
        val expectedTurnId = runtimeFor(chatId).activeTurnId
        coroutineScope.launch(Dispatchers.IO) {
            cancelMessageInternal(
                chatId = chatId,
                keepPartialResponse = true,
                expectedTurnId = expectedTurnId,
            )
        }
    }

    suspend fun cancelMessageForDestructiveMutation(chatId: String) {
        cancelMessageInternal(chatId, keepPartialResponse = false)
    }

    init {
        AppLogger.d(TAG, "MessageProcessingDelegate初始化: 创建滚动事件流")
    }

    fun setActiveDraftChat(chatId: String?) {
        val previousChatId = activeDraftChatId
        if (previousChatId == chatId) {
            return
        }

        val currentValue = _userMessage.value
        if (previousChatId != null) {
            saveUserMessageDraft(previousChatId, currentValue)
        }

        activeDraftChatId = chatId
        if (chatId == null) {
            _userMessage.value = TextFieldValue("")
            return
        }

        val savedDraft = chatDraftRepository.loadDraft(chatId)
        if (savedDraft != null) {
            _userMessage.value = savedDraft
            return
        }

        if (previousChatId == null && currentValue.text.isNotEmpty()) {
            saveUserMessageDraft(chatId, currentValue)
            _userMessage.value = currentValue
            return
        }

        _userMessage.value = TextFieldValue("")
    }

    fun updateUserMessage(message: String) {
        setUserMessageDraft(TextFieldValue(message))
    }

    fun updateUserMessage(value: TextFieldValue) {
        setUserMessageDraft(value)
    }

    fun getUserMessageDraft(chatId: String?): TextFieldValue =
        if (chatId == activeDraftChatId) _userMessage.value
        else chatId?.let { chatDraftRepository.loadDraft(it) } ?: TextFieldValue("")

    private fun setUserMessageDraft(value: TextFieldValue) {
        _userMessage.value = value
        val chatId = activeDraftChatId
        if (chatId != null) {
            saveUserMessageDraft(chatId, value)
        }
    }

    private fun saveUserMessageDraft(chatId: String, value: TextFieldValue) {
        chatDraftRepository.saveDraft(chatId, value)
    }

    private fun clearUserMessageDraft(chatId: String) {
        chatDraftRepository.removeDraft(chatId)
        if (activeDraftChatId == chatId) {
            _userMessage.value = TextFieldValue("")
        }
    }

    fun scrollToBottom() {
        _scrollToBottomEvent.tryEmit(Unit)
    }

    fun getTurnCompleteCounter(chatId: String): Long {
        return _turnCompleteCounterByChatId.value[chatId] ?: 0L
    }

    /** 续聊等待实际发送任务退出，包含消息落盘和统计保存，不能用成功计数代替任务终态。 */
    internal fun currentSendJob(chatId: String): Job? = runtimeFor(chatId).sendJob

    internal fun currentSendPhase(chatId: String): String = runtimeFor(chatId).sendPhase

    private fun updateSendPhase(chatId: String, runtime: ChatRuntime, turnId: Long, phase: String) {
        if (runtime.activeTurnId != turnId) return
        runtime.sendPhase = phase
        AppLogger.d(TAG, "发送阶段: chatId=$chatId, turnId=$turnId, phase=$phase")
    }

    fun isChatLoading(chatId: String): Boolean {
        return runtimeFor(chatId).isLoading.value
    }

    fun setSpeakMessageHandler(handler: (String, Boolean) -> Unit) {
        speakMessageHandler = handler
    }

    private fun resetCurrentTurnToolInvocationCount(chatId: String) {
        val updated = _currentTurnToolInvocationCountByChatId.value.toMutableMap()
        updated[chatId] = 0
        _currentTurnToolInvocationCountByChatId.value = updated
    }

    private fun incrementCurrentTurnToolInvocationCount(chatId: String) {
        val updated = _currentTurnToolInvocationCountByChatId.value.toMutableMap()
        updated[chatId] = (updated[chatId] ?: 0) + 1
        _currentTurnToolInvocationCountByChatId.value = updated
    }

    private fun clearCurrentTurnToolInvocationCount(chatId: String) {
        val updated = _currentTurnToolInvocationCountByChatId.value.toMutableMap()
        updated.remove(chatId)
        _currentTurnToolInvocationCountByChatId.value = updated
    }

    fun sendUserMessage(
            attachments: List<AttachmentInfo> = emptyList(),
            chatId: String,
            messageTextOverride: String? = null,
            // 群组编排场景：orchestrateGroupConversation 已构建并落库过本轮用户消息，
            // 传入后直接复用该内容，不再走 buildUserMessageContent 重建，
            // 否则输入处理钩子（如额外信息注入插件）会对同一条消息执行两遍
            prebuiltMessageContent: String? = null,
            proxySenderNameOverride: String? = null,
            workspacePath: String? = null,
            workspaceEnv: String? = null,
            promptFunctionType: PromptFunctionType = PromptFunctionType.CHAT,
            roleCardId: String,
            enableThinking: Boolean = false,
            enableMemoryAutoUpdate: Boolean = true,
            maxTokens: Int,
            tokenUsageThreshold: Double,
            replyToMessage: ChatMessage? = null, // 新增回复消息参数
            sendMode: MessageSendMode = MessageSendMode.USER,
            enableSummary: Boolean = true,
            chatModelConfigIdOverride: String? = null,
            chatModelIndexOverride: Int? = null,
            memorySpaceIdOverride: String? = null,
            suppressUserMessageInHistory: Boolean = false,
            isGroupOrchestrationTurn: Boolean = false,
            groupParticipantNamesText: String? = null,
            turnOptions: ChatTurnOptions = ChatTurnOptions(),
            onUserMessagePersisted: (() -> Unit)? = null,
            chatModelIdOverride: String? = null,
    ): Job? {
        val rawMessageText = if (sendMode.isContinuation) "" else messageTextOverride ?: _userMessage.value.text
        // 群组成员回复与续写允许在没有新增用户输入时请求模型。
        if (rawMessageText.isBlank() && attachments.isEmpty() && !sendMode.isContinuation && !isGroupOrchestrationTurn) {
            AppLogger.d(
                TAG,
                "sendUserMessage ignored: empty input, chatId=$chatId, sendMode=$sendMode"
            )
            return null
        }
        val chatRuntime = runtimeFor(chatId)
        if (chatRuntime.isLoading.value) {
            AppLogger.w(
                TAG,
                "sendUserMessage忽略: chat正在处理中, chatId=$chatId, roleCardId=$roleCardId, override=${!messageTextOverride.isNullOrBlank()}, suppressUserMessageInHistory=$suppressUserMessageInHistory"
            )
            return null
        }
        val turnId = chatRuntime.turnSequence.incrementAndGet()
        chatRuntime.activeTurnId = turnId

        val originalMessageText = rawMessageText.trim()
        var messageText = originalMessageText
        
        if (messageTextOverride == null && !sendMode.isContinuation) {
            clearUserMessageDraft(chatId)
        }
        resetCurrentTurnToolInvocationCount(chatId)
        chatRuntime.responseStream = null
        chatRuntime.activeStreamingTurn = null
        chatRuntime.isLoading.value = true
        chatRuntime.currentTurnOptions = turnOptions
        val steering = TurnSteeringState(turnId)
        chatRuntime.steering = steering
        val toolBoundaryMessageReady = kotlinx.coroutines.CompletableDeferred<ChatMessage?>()
        updateGlobalLoadingState()
        setChatInputProcessingState(
            chatId,
            EnhancedInputProcessingState.Processing(
                LocaleUtils.getLocalizedContext(context).getString(R.string.message_processing)
            )
        )

        val sendJob =
            coroutineScope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                val sendOwnerJob = coroutineContext[Job]
                var reportedTurnFailure: EnhancedInputProcessingState.Error? = null
                suspend fun reportTurnFailure(message: String, cause: Exception? = null): EnhancedInputProcessingState.Error {
                    reportedTurnFailure?.let { return it }
                    return reportRequestFailure(chatId, message, cause).also { reportedTurnFailure = it }
                }
                val toolHandler = AIToolHandler.getInstance(context)
                var workspaceToolHookSession: WorkspaceBackupManager.WorkspaceToolHookSession? = null
                runChatSendLifecycle(
                    onCancelled = {
                        if (chatRuntime.activeTurnId == turnId && chatRuntime.isLoading.value) {
                            chatRuntime.isLoading.value = false
                            chatRuntime.sendJob = null
                            setChatInputProcessingState(chatId, EnhancedInputProcessingState.Idle)
                            updateGlobalLoadingState()
                        }
                    },
                    onFailure = { error ->
                        if (chatRuntime.activeTurnId == turnId && chatRuntime.isLoading.value) {
                            val finalState = reportTurnFailure(error.message.orEmpty(), error)
                            chatRuntime.isLoading.value = false
                            chatRuntime.sendJob = null
                            setChatInputProcessingState(chatId, finalState)
                            updateGlobalLoadingState()
                        }
                    },
                    onFinally = {
                        toolBoundaryMessageReady.complete(null)
                        steering.canSteer = false
                        steering.prepareSteeringInput = null
                        steering.inputInbox.close().forEach { input ->
                            if (steering.inputInbox.sealedForSummary) (input.returnedForSummary ?: input.returned)()
                            else input.returned()
                        }
                        workspaceToolHookSession?.let { session ->
                            val cleanupWorkspaceHookStartTime = messageTimingNow()
                            runCatching { toolHandler.removeToolHook(session) }
                                .onFailure { AppLogger.w(TAG, "Failed to remove workspace hook", it) }
                            runCatching { session.close() }
                                .onFailure { AppLogger.w(TAG, "Failed to close workspace hook session", it) }
                            logMessageTiming(
                                stage = "delegate.cleanupWorkspaceHook",
                                startTimeMs = cleanupWorkspaceHookStartTime,
                                details = "chatId=$chatId"
                            )
                        }

                    },
                ) {
                    val sendUserMessageStartTime = messageTimingNow()
                    val effectivePersistTurn = turnOptions.persistTurn
                    val effectiveHideUserMessage = effectivePersistTurn && turnOptions.hideUserMessage
                    // 检查这是否是聊天中的第一条用户消息（忽略AI的开场白）
                    val isFirstMessage = !hasUserMessage(chatId)
                    val titleFallback = if (effectivePersistTurn && isFirstMessage && !sendMode.isContinuation) {
                        fallbackConversationTitle(originalMessageText, attachments).also { fallbackTitle ->
                            updateChatTitle(chatId, fallbackTitle)
                        }
                    } else {
                        null
                    }

                    AppLogger.d(TAG, "开始处理用户消息：附件数量=${attachments.size}")

                    // 获取当前模型配置以检查是否启用直接图片处理
                    val configId = chatModelConfigIdOverride?.takeIf { it.isNotBlank() }
                        ?: functionalConfigManager.getConfigIdForFunction(FunctionType.CHAT)
                    val loadModelConfigStartTime = messageTimingNow()
                    val currentModelConfig = modelConfigManager.getModelConfigFlow(configId).first()
                    val enableDirectImageProcessing = currentModelConfig.enableDirectImageProcessing
                    val enableDirectFileProcessing =
                        currentModelConfig.apiProviderType == ApiProviderType.OPENAI_CODEX &&
                            enableDirectImageProcessing
                    val enableDirectAudioProcessing = currentModelConfig.enableDirectAudioProcessing
                    val enableDirectVideoProcessing = currentModelConfig.enableDirectVideoProcessing
                    AppLogger.d(TAG, "直接图片处理状态: $enableDirectImageProcessing (配置ID: $configId)")
                    logMessageTiming(
                        stage = "delegate.loadModelConfig",
                        startTimeMs = loadModelConfigStartTime,
                        details = "chatId=$chatId, configId=$configId"
                    )

                    steering.prepareSteeringInput = { text, inputAttachments, reply ->
                        AIMessageManager.buildUserMessageContent(
                            context = context, messageText = text, attachments = inputAttachments,
                            workspacePath = workspacePath, workspaceEnv = workspaceEnv,
                            replyToMessage = reply,
                            enableDirectImageProcessing = enableDirectImageProcessing,
                            enableDirectFileProcessing = enableDirectFileProcessing,
                            enableDirectAudioProcessing = enableDirectAudioProcessing,
                            enableDirectVideoProcessing = enableDirectVideoProcessing,
                            chatId = chatId, roleCardId = roleCardId,
                        )
                    }

                    // 1. 使用 AIMessageManager 构建最终消息
                    val buildUserMessageStartTime = messageTimingNow()
                    // 手动续写不能通过钩子或工作区标签合成用户输入。
                    val finalMessageContent = sendMode.buildMessageContent(prebuiltMessageContent) {
                        AIMessageManager.buildUserMessageContent(
                            context = context,
                            messageText = messageText,
                            proxySenderName = proxySenderNameOverride,
                            attachments = attachments,
                            workspacePath = workspacePath,
                            workspaceEnv = workspaceEnv,
                            replyToMessage = replyToMessage,
                            enableDirectImageProcessing = enableDirectImageProcessing,
                            enableDirectFileProcessing = enableDirectFileProcessing,
                            enableDirectAudioProcessing = enableDirectAudioProcessing,
                            enableDirectVideoProcessing = enableDirectVideoProcessing,
                            chatId = chatId,
                            roleCardId = roleCardId,
                            onHookTimeout = { pluginIdentifier ->
                                reportNonFatalError(
                                    context.getString(
                                        R.string.toolpkg_hook_timeout_continue_sending_with_plugin,
                                        pluginIdentifier
                                    )
                                )
                            }
                        )
                    }
                    logMessageTiming(
                        stage = "delegate.buildUserMessageContent",
                        startTimeMs = buildUserMessageStartTime,
                        details = "chatId=$chatId, attachments=${attachments.size}, finalLength=${finalMessageContent.length}, prebuilt=${prebuiltMessageContent != null}"
                    )

                    val shouldAddUserMessageToChat =
                        sendMode.shouldAddUserMessage(
                            persistTurn = effectivePersistTurn,
                            suppressUserMessageInHistory = suppressUserMessageInHistory,
                            isGroupOrchestrationTurn = isGroupOrchestrationTurn,
                            hasContent = originalMessageText.isNotBlank() || attachments.isNotEmpty(),
                        )
                    var userMessageAdded = false
                    var userMessage = ChatMessage(
                        sender = "user",
                        content = finalMessageContent,
                        roleName = context.getString(R.string.message_role_user), // 用户消息的角色名固定为"用户"
                        displayMode =
                            if (effectiveHideUserMessage) {
                                ChatMessageDisplayMode.HIDDEN_PLACEHOLDER
                            } else {
                                ChatMessageDisplayMode.NORMAL
                            }
                    )

                    // 在消息发送期间临时挂载 workspace hook，结束后卸载
                    if (!workspacePath.isNullOrBlank()) {
                        val attachWorkspaceHookStartTime = messageTimingNow()
                        try {
                            val session =
                                WorkspaceBackupManager.getInstance(context)
                                    .createWorkspaceToolHookSession(
                                        workspacePath = workspacePath,
                                        workspaceEnv = workspaceEnv,
                                        messageTimestamp = userMessage.timestamp,
                                        chatId = chatId
                                    )
                            workspaceToolHookSession = session
                            toolHandler.addToolHook(session)
                            AppLogger.d(
                                TAG,
                                "Workspace hook attached for timestamp=${userMessage.timestamp}, path=$workspacePath"
                            )
                            logMessageTiming(
                                stage = "delegate.attachWorkspaceHook",
                                startTimeMs = attachWorkspaceHookStartTime,
                                details = "chatId=$chatId, workspacePath=$workspacePath"
                            )
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLogger.e(TAG, "Failed to attach workspace hook", e)
                            _nonFatalErrorEvent.emit(context.getString(R.string.message_workspace_sync_failed, e.message))
                        }
                    }

                    if (shouldAddUserMessageToChat && chatId != null) {
                        // 等待消息添加到聊天历史完成，确保getChatHistory()包含新消息
                        val addUserMessageStartTime = messageTimingNow()
                        if (onUserMessagePersisted != null) {
                            // 写入消息和交接文件所有权必须一起完成，关闭面板不能删除已保存的录音。
                            withContext(NonCancellable) {
                                addMessageToChat(chatId, userMessage)
                                onUserMessagePersisted()
                            }
                        } else {
                            addMessageToChat(chatId, userMessage)
                        }
                        userMessageAdded = true
                        logMessageTiming(
                            stage = "delegate.addUserMessageToChat",
                            startTimeMs = addUserMessageStartTime,
                            details = "chatId=$chatId, contentLength=${userMessage.content.length}"
                        )
                        titleFallback?.let { fallbackTitle ->
                            launchConversationTitleGeneration(
                                chatId = chatId,
                                userText = originalMessageText,
                                attachments = attachments,
                                fallbackTitle = fallbackTitle
                            )
                        }
                    }

                    lateinit var aiMessage: ChatMessage
                    val activeChatId = chatId
                    var serviceForTurnComplete: EnhancedAIService? = null
                    var shouldNotifyTurnComplete = false
                    var shouldFinalizeInterruptedMessage = false
                    var finalInputStateAfterSend: EnhancedInputProcessingState? = null
                    var isWaifuModeEnabled = false
                    var didStreamAutoRead = false
                    val effectiveRoleCardId = roleCardId
                    val waifuEmittedMessages = mutableListOf<ChatMessage>()
                    var syncWaifuMessageMetricsHandler: (suspend (ChatMessage) -> Unit)? = null
                    var requestSentAt = 0L
                    var requestStartElapsed = 0L
                    var firstResponseElapsed: Long? = null
                    var turnInputTokens = 0L
                    var turnOutputTokens = 0L
                    var turnCachedInputTokens = 0L
                    var calculateNextWindowSize: (suspend () -> Long?)? = null
                    var sendCancelled = false
                    val interruptedSnapshot = AtomicReference<TurnCancellationSnapshot?>()
                    updateSendPhase(activeChatId, chatRuntime, turnId, "prepare_request")
                    runChatSendLifecycle(
                        onCancelled = {
                            AppLogger.d(TAG, "消息发送被取消")
                            sendCancelled = true
                            finalInputStateAfterSend = EnhancedInputProcessingState.Idle
                            shouldNotifyTurnComplete = false
                        },
                        onFailure = { error ->
                            shouldFinalizeInterruptedMessage = true
                            shouldNotifyTurnComplete = false
                            finalInputStateAfterSend = reportTurnFailure(error.message.orEmpty(), error)
                        },
                        onFinally = {
                            // 取消可能恰好发生在请求返回后，仍不能把该回合标记为正常完成。
                            if (sendOwnerJob?.isCancelled == true) {
                                sendCancelled = true
                                shouldFinalizeInterruptedMessage = false
                                finalInputStateAfterSend = EnhancedInputProcessingState.Idle
                                shouldNotifyTurnComplete = false
                            }
                            try {
                                // 在定稿前关闭活跃写入，后到的工具边界和插话不能复活流式行。
                                steering.transcriptMutex.withLock { steering.streamingWritesClosed = true }
                                if ((sendCancelled || shouldFinalizeInterruptedMessage) && chatRuntime.activeTurnId == turnId) {
                                    interruptedSnapshot.compareAndSet(null, readCurrentTurnCancellationSnapshot(chatId))
                                    serviceForTurnComplete?.cancelConversation()
                                }
                                chatRuntime.streamCollectionJob?.cancelAndJoin()
                                toolBoundaryMessageReady.complete(null)
                                steering.canSteer = false
                                steering.prepareSteeringInput = null
                                val unconsumedInputs = steering.inputInbox.close()
                                unconsumedInputs.forEach {
                                    if (steering.inputInbox.sealedForSummary) (it.returnedForSummary ?: it.returned)()
                                    else it.returned()
                                }
                                updateSendPhase(activeChatId, chatRuntime, turnId, "persist_response")
                                val finalizeMessageStartTime = messageTimingNow()
                                val activeTurn = chatRuntime.activeStreamingTurn
                                val interruptedTurn = activeTurn?.takeIf {
                                    shouldFinalizeInterruptedMessage ||
                                        (sendCancelled && !chatRuntime.cancellationInProgress)
                                }
                                val deferTurnCompleteToAsyncJob =
                                    if (interruptedTurn != null && chatId != null) {
                                        // Network errors can arrive after partial output; do not overwrite it as a completed reply.
                                        detachStreamingAiMessage(
                                            chatId = chatId,
                                            activeTurn = interruptedTurn,
                                            snapshot = interruptedSnapshot.get(),
                                        )
                                        false
                                    } else if (!sendCancelled) {
                                        finalizeMessageAndNotify(
                                            chatId = chatId,
                                            activeChatId = activeChatId,
                                            aiMessageProvider = { aiMessage },
                                            steering = steering,
                                            isWaifuModeEnabled = isWaifuModeEnabled,
                                            skipFinalAutoRead = didStreamAutoRead && !isWaifuModeEnabled,
                                            syncWaifuMessageMetrics = { sourceMessage ->
                                                syncWaifuMessageMetricsHandler?.invoke(sourceMessage)
                                            },
                                            calculateNextWindowSize = calculateNextWindowSize,
                                            turnOptions = turnOptions
                                        )
                                    } else {
                                        AppLogger.d(TAG, "取消回合不执行消息收尾: chatId=$activeChatId")
                                        false
                                    }
                                logMessageTiming(
                                    stage = "delegate.finalizeMessage",
                                    startTimeMs = finalizeMessageStartTime,
                                    details = "chatId=$activeChatId, notifyTurnComplete=$shouldNotifyTurnComplete"
                                )

                                val cleanupRuntimeStartTime = messageTimingNow()
                                cleanupRuntimeAfterSend(chatId, chatRuntime, turnId)
                                logMessageTiming(
                                    stage = "delegate.cleanupRuntime",
                                    startTimeMs = cleanupRuntimeStartTime,
                                    details = "chatId=$activeChatId"
                                )

                                if (!deferTurnCompleteToAsyncJob && chatRuntime.activeTurnId == turnId) {
                                    finalInputStateAfterSend?.let { terminalState ->
                                        setChatInputProcessingState(
                                            chatId,
                                            if (sendOwnerJob?.isCancelled == true) EnhancedInputProcessingState.Idle else terminalState,
                                        )
                                    }
                                }

                                if (shouldNotifyTurnComplete && !deferTurnCompleteToAsyncJob &&
                                    sendOwnerJob?.isActive == true && chatRuntime.activeTurnId == turnId
                                ) {
                                    val service = serviceForTurnComplete
                                    if (service != null) {
                                        updateSendPhase(activeChatId, chatRuntime, turnId, "turn_statistics")
                                        notifyTurnComplete(
                                            chatId,
                                            activeChatId,
                                            service,
                                            calculateNextWindowSize,
                                            turnOptions
                                        )
                                    }
                                }

                                logMessageTiming(
                                    stage = "delegate.sendUserMessage.total",
                                    startTimeMs = sendUserMessageStartTime,
                                    details = "chatId=$activeChatId, addedUserMessage=$userMessageAdded, enableSummary=$enableSummary, persistTurn=${turnOptions.persistTurn}"
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                finalInputStateAfterSend = reportTurnFailure(error.message.orEmpty(), error)
                                throw error
                            } finally {
                                // 终态保存失败也必须释放运行态；错误只由本轮的统一入口发布一次。
                                cleanupRuntimeAfterSend(chatId, chatRuntime, turnId)
                                if (chatRuntime.activeTurnId == turnId) {
                                    finalInputStateAfterSend?.let { setChatInputProcessingState(chatId, it) }
                                }
                                updateSendPhase(activeChatId, chatRuntime, turnId, "finished")
                                if (!chatRuntime.cancellationInProgress) steering.steeredTranscript.release()
                                if (chatRuntime.sendJob === sendOwnerJob) chatRuntime.sendJob = null
                            }
                        },
                    ) request@{
                        // if (!NetworkUtils.isNetworkAvailable(context)) {
                        //     withContext(Dispatchers.Main) { showErrorMessage("网络连接不可用") }
                        //     _isLoading.value = false
                        //     setChatInputProcessingState(activeChatId, EnhancedInputProcessingState.Idle)
                        //     return@request
                        // }

                        val acquireServiceStartTime = messageTimingNow()
                        val chatScopedService = EnhancedAIService.getChatInstance(context, activeChatId)
                        val service =
                            (chatScopedService
                                ?: getEnhancedAiService())
                                ?: run {
                                    withContext(Dispatchers.Main) { showErrorMessage(context.getString(R.string.message_ai_service_not_initialized)) }
                                    chatRuntime.isLoading.value = false
                                    updateGlobalLoadingState()
                                    setChatInputProcessingState(activeChatId, EnhancedInputProcessingState.Idle)
                                    return@request
                                }
                        logMessageTiming(
                            stage = "delegate.acquireService",
                            startTimeMs = acquireServiceStartTime,
                            details = "chatId=$activeChatId, reusedChatInstance=${chatScopedService != null}"
                        )
                        serviceForTurnComplete = service

                        // 清除上一次可能残留的 Error 状态，避免 StateFlow 重放导致新一轮发送立即再次触发弹窗
                        service.setInputProcessingState(
                            EnhancedInputProcessingState.Processing(
                                LocaleUtils.getLocalizedContext(context).getString(R.string.message_processing)
                            )
                        )

                        // 监听此 chat 对应的 EnhancedAIService 状态，映射到 per-chat state
                        chatRuntime.stateCollectionJob?.cancel()
                        chatRuntime.stateCollectionJob =
                            coroutineScope.launch {
                                service.inputProcessingState.collect { state ->
                                    setChatInputProcessingState(activeChatId, state)
                                }
                            }

                        val responseStartTime = messageTimingNow()

                        val userPreferencesManager = UserPreferencesManager.getInstance(context)

                        // 获取角色信息用于通知
                        val loadRoleInfoStartTime = messageTimingNow()
                        val (characterName, avatarUri) = try {
                            val roleCard = characterCardManager.getCharacterCardFlow(effectiveRoleCardId).first()
                            val avatar =
                                userPreferencesManager.getAiAvatarForCharacterCardFlow(roleCard.id).first()
                            Pair(roleCard.name, avatar)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLogger.e(TAG, "获取角色信息失败: ${e.message}", e)
                            Pair(null, null)
                        }
                        val currentRoleName = characterName ?: "Operit"
                        logMessageTiming(
                            stage = "delegate.loadRoleInfo",
                            startTimeMs = loadRoleInfoStartTime,
                            details = "chatId=$activeChatId, roleCardId=$effectiveRoleCardId, roleName=$currentRoleName"
                        )
                        calculateNextWindowSize = {
                            runCatching {
                                AIMessageManager.calculateStableContextWindow(
                                    enhancedAiService = service,
                                    chatId = activeChatId,
                                    messageContent = "",
                                    chatHistory = getRuntimeChatHistory(activeChatId),
                                    workspacePath = workspacePath,
                                    workspaceEnv = workspaceEnv,
                                    promptFunctionType = promptFunctionType,
                                    roleCardId = effectiveRoleCardId,
                                    currentRoleName = currentRoleName,
                                    splitHistoryByRole = true,
                                    groupOrchestrationMode = isGroupOrchestrationTurn,
                                    groupParticipantNamesText = groupParticipantNamesText,
                                    chatModelConfigIdOverride = chatModelConfigIdOverride,
                                    chatModelIndexOverride = chatModelIndexOverride,
                                    memorySpaceIdOverride = memorySpaceIdOverride,
                                    publishEstimate = false
                                )
                            }.onFailure {
                                AppLogger.w(TAG, "回合结束后重算上下文窗口失败", it)
                            }.getOrNull()
                        }

                        val loadChatHistoryStartTime = messageTimingNow()
                        val chatHistory = getRuntimeChatHistory(activeChatId)
                        logMessageTiming(
                            stage = "delegate.loadChatHistory",
                            startTimeMs = loadChatHistoryStartTime,
                            details = "chatId=$activeChatId, size=${chatHistory.size}"
                        )

                        // 关闭总结时仍保留真实 limits，避免下游插件收到 0/Infinity 这类无效 JSON 值。
                        val effectiveMaxTokens = maxTokens
                        val effectiveEnableSummary = enableSummary && effectivePersistTurn
                        val effectiveTokenUsageThreshold =
                            if (effectiveEnableSummary) tokenUsageThreshold else Double.MAX_VALUE
                        val effectiveOnTokenLimitExceeded = if (effectiveEnableSummary) {
                            suspend {
                                onTokenLimitExceeded(
                                    activeChatId,
                                    effectiveRoleCardId,
                                    isGroupOrchestrationTurn,
                                    groupParticipantNamesText
                                )
                            }
                        } else {
                            null
                        }

                        // 2. 使用 AIMessageManager 发送消息
                        // 群组编排模式下，只有当消息内容不为空时才添加 [From user] 前缀
                        val requestMessageContent =
                            if (isGroupOrchestrationTurn &&
                                finalMessageContent.trimStart().isNotEmpty() &&
                                !finalMessageContent.trimStart().startsWith("[From user]")
                            ) {
                                "[From user]\n$finalMessageContent"
                            } else {
                                finalMessageContent
                            }

                        val loadProviderModelStartTime = messageTimingNow()
                        val (provider, modelName) = try {
                            service.getDisplayProviderAndModelForFunction(
                                functionType = com.ai.assistance.operit.data.model.FunctionType.CHAT,
                                chatModelConfigIdOverride = chatModelConfigIdOverride,
                                chatModelIndexOverride = chatModelIndexOverride,
                                chatModelIdOverride = chatModelIdOverride,
                            )
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLogger.e(TAG, "获取provider和model信息失败: ${e.message}", e)
                            Pair("", "")
                        }
                        logMessageTiming(
                            stage = "delegate.loadProviderModel",
                            startTimeMs = loadProviderModelStartTime,
                            details = "chatId=$activeChatId, provider=$provider, model=$modelName"
                        )

                        val waifuPreferences = WaifuPreferences.getInstance(context)
                        isWaifuModeEnabled = waifuPreferences.enableWaifuModeFlow.first()
                        val waifuCharDelay = waifuPreferences.waifuCharDelayFlow.first()
                        val waifuRemovePunctuation =
                            if (isWaifuModeEnabled) {
                                waifuPreferences.waifuRemovePunctuationFlow.first()
                            } else {
                                false
                            }

                        requestSentAt = System.currentTimeMillis()
                        if (chatId != null) {
                            com.ai.assistance.operit.data.repository.ChatHistoryManager.getInstance(context)
                                .markChatUsed(chatId, requestSentAt)
                        }
                        requestStartElapsed = messageTimingNow()
                        chatRuntime.requestSentAt = requestSentAt
                        chatRuntime.requestStartElapsed = requestStartElapsed
                        chatRuntime.firstResponseElapsed = null
                        if (userMessageAdded && chatId != null) {
                            userMessage = userMessage.copy(sentAt = requestSentAt)
                            addMessageToChat(chatId, userMessage)
                        }

                        val toolTimingState = ToolTimingState()
                        val prepareResponseStreamStartTime = messageTimingNow()
                        val aiMessageTimestamp = ChatMessageTimestampAllocator.next()
                        val responseStream = AIMessageManager.sendMessage(
                            enhancedAiService = service,
                            chatId = activeChatId,
                            messageContent = requestMessageContent,
                            // 仅在群组编排中去掉当前用户消息，避免重复拼接。
                            // userMessageAdded 只覆盖本次发送自行落库的情况；编排路径的消息由
                            // orchestrateGroupConversation 预先落库（suppressUserMessageInHistory=true，
                            // userMessageAdded 恒为 false），此时由 prebuiltMessageContent 识别：
                            // 若不剥离历史末尾这条消息，模型会在历史和当前输入里各收到一份
                            chatHistory = if (
                                isGroupOrchestrationTurn &&
                                (userMessageAdded || prebuiltMessageContent != null) &&
                                chatHistory.isNotEmpty()
                            ) {
                                chatHistory.subList(0, chatHistory.size - 1)
                            } else {
                                chatHistory
                            },
                            workspacePath = workspacePath,
                            promptFunctionType = promptFunctionType,
                            enableThinking = enableThinking,
                            enableMemoryAutoUpdate = enableMemoryAutoUpdate,
                            maxTokens = effectiveMaxTokens,
                            tokenUsageThreshold = effectiveTokenUsageThreshold,
                            onNonFatalError = { error ->
                                keepRequestUiAlive(activeChatId, turnId, error)
                            },
                            onTokenLimitExceeded = effectiveOnTokenLimitExceeded,
                            characterName = characterName,
                            avatarUri = avatarUri,
                            roleCardId = effectiveRoleCardId,
                            currentRoleName = currentRoleName,
                            splitHistoryByRole = true,
                            groupOrchestrationMode = isGroupOrchestrationTurn,
                            groupParticipantNamesText = groupParticipantNamesText,
                            proxySenderName = proxySenderNameOverride,
                            onToolInvocation = {
                                incrementCurrentTurnToolInvocationCount(chatId)
                            },
                            onToolExecutionBoundary = boundary@ { boundarySnapshot ->
                                val snapshotMessage = toolBoundaryMessageReady.await() ?: return@boundary
                                val targetChatId = chatId ?: return@boundary
                                steering.transcriptMutex.withLock {
                                    if (steering.streamingWritesClosed) throw CancellationException("回合已结束")
                                    steering.steeredTranscript.project(
                                        snapshotMessage.withStreamingContent(boundarySnapshot.displayContent),
                                    ).forEach { addMessageToChat(targetChatId, it) }
                                    steering.persistedRawChars = boundarySnapshot.replayCharCount
                                    steering.persistedRevisionCount = boundarySnapshot.revisionEventCount
                                }
                            },
                            turnInputInbox = steering.inputInbox,
                            onTurnInput = { texts, boundary ->
                                val snapshotMessage = requireNotNull(toolBoundaryMessageReady.await())
                                steering.transcriptMutex.withLock {
                                    if (steering.streamingWritesClosed) throw CancellationException("回合已结束")
                                    steering.steeredTranscript.project(snapshotMessage.withStreamingContent(
                                        boundary.displayContent, frozen = true,
                                    )).forEach { addMessageToChat(chatId, it) }
                                    texts.forEach { input ->
                                        val inputMessage = ChatMessage(
                                            sender = if (input.agentPath?.let { it.startsWith("subagent/") || it.startsWith("agent_mail/") } == true) "agent" else "user", content = input.text,
                                            roleName = context.getString(if (input.agentPath?.let { it.startsWith("subagent/") || it.startsWith("agent_mail/") } == true) R.string.subagent_helper else R.string.message_role_user),
                                        )
                                        addMessageToChat(chatId, inputMessage)
                                        if (input.agentPath?.let { it.startsWith("subagent/") || it.startsWith("agent_mail/") } == true) {
                                            com.ai.assistance.operit.core.agent.SubagentCoordinator.getInstance(context).acknowledgeReport(requireNotNull(chatId), input)
                                        }
                                        steering.inputInbox.acknowledge(input)
                                        input.saved(inputMessage.timestamp)
                                    }
                                    val nextAssistantTimestamp = ChatMessageTimestampAllocator.next()
                                    steering.steeredTranscript.add(
                                        boundary.displayContent, nextAssistantTimestamp,
                                        snapshotMessage.timestamp,
                                        replayCharCount = boundary.replayCharCount,
                                        revisionEventCount = boundary.revisionEventCount,
                                    )
                                    steering.persistedRawChars = boundary.replayCharCount
                                    steering.persistedRevisionCount = boundary.revisionEventCount
                                    // 先发布持有直连流的空末段，首字显示不再等待周期保存。
                                    steering.steeredTranscript.project(
                                        snapshotMessage.withStreamingContent(boundary.displayContent),
                                    ).forEach { addMessageToChat(chatId, it) }
                                    nextAssistantTimestamp.toString()
                                }
                            },
                            onToolTiming = { toolTimingState.update(it) },
                            notifyReplyOverride = turnOptions.notifyReply,
                            chatModelConfigIdOverride = chatModelConfigIdOverride,
                            chatModelIndexOverride = chatModelIndexOverride,
                            chatModelIdOverride = chatModelIdOverride,
                            memorySpaceIdOverride = memorySpaceIdOverride,
                            disableWarning = turnOptions.disableWarning,
                            historyOnly = sendMode == MessageSendMode.CONTINUE,
                            onVoiceMessageResolved = { source, text ->
                                val updatedMessages = resolveVoiceMessage(activeChatId, source, text)
                                updatedMessages.firstOrNull { it.timestamp == userMessage.timestamp }?.let { userMessage = it }
                            },
                        )
                        // AIMessageManager 已返回可重放的共享流，这里直接复用，避免在 viewModelScope 上再包一层。
                        val sharedCharStream = responseStream
                        chatRuntime.responseStream = sharedCharStream
                        if (effectivePersistTurn && !isWaifuModeEnabled) {
                            steering.steeredTranscript.attachSource(sharedCharStream, coroutineScope)
                        }

                        aiMessage = ChatMessage(
                            sender = "ai",
                            contentStream = sharedCharStream,
                            timestamp = aiMessageTimestamp,
                            roleName = currentRoleName,
                            provider = provider,
                            modelName = modelName,
                            sentAt = requestSentAt,
                            toolTimingState = toolTimingState,
                        )
                        if (effectivePersistTurn && chatId != null) {
                            chatRuntime.activeStreamingTurn =
                                ActiveStreamingTurn(
                                    message = aiMessage,
                                    steering = steering,
                                    segmentedMessages =
                                        if (isWaifuModeEnabled) waifuEmittedMessages else null,
                                )
                        }
                        logMessageTiming(
                            stage = "delegate.prepareResponseStream",
                            startTimeMs = prepareResponseStreamStartTime,
                            details = "chatId=$activeChatId, requestLength=${requestMessageContent.length}, history=${chatHistory.size}"
                        )
                        AppLogger.d(
                            TAG,
                            "创建带流的AI消息, stream is null: ${aiMessage.contentStream == null}, timestamp: ${aiMessage.timestamp}"
                        )

                        steering.canSteer = effectivePersistTurn && !isWaifuModeEnabled && !isGroupOrchestrationTurn
                        toolBoundaryMessageReady.complete(aiMessage.takeIf { effectivePersistTurn && chatId != null && !isWaifuModeEnabled })
                        var lastWaifuPreviewPublishedAt = 0L
                        var isFirstWaifuAutoReadSegment = true
                        var waifuSpeechNeedsInterrupt = false
                        var lastWaifuProcessPublishedAt = 0L
                        val publishedWaifuToolPositions = mutableMapOf<Long, Pair<Int, Int>>()
                        val waifuMessageStore = WaifuSegmentMessageStore(
                            messages = waifuEmittedMessages,
                            createMessage = { segment ->
                                ChatMessage(
                                    sender = "ai",
                                    content = segment,
                                    contentStream = null,
                                    timestamp = ChatMessageTimestampAllocator.next(),
                                    roleName = currentRoleName,
                                    provider = provider,
                                    modelName = modelName,
                                    sentAt = requestSentAt,
                                )
                            },
                            reviseMessage = { message, content -> message.copy(content = content, sections = emptyList()) },
                            prepareMessage = { message, previous -> message.bindWaifuToolTimings(previous, toolTimingState) },
                            publishPreview = { message ->
                                val now = messageTimingNow()
                                if (effectivePersistTurn && chatId != null &&
                                    now - lastWaifuPreviewPublishedAt >= 100L
                                ) {
                                    addMessageToChat(chatId, message)
                                    lastWaifuPreviewPublishedAt = now
                                }
                                tryEmitScrollToBottomThrottled(chatId)
                            },
                            publishRevision = { message ->
                                val now = messageTimingNow()
                                val toolPosition = (message.toolTimingStartIndex to message.waifuToolCallCount())
                                    .takeIf { message.toolTimingState != null }
                                val structureChanged = publishedWaifuToolPositions[message.timestamp] != toolPosition
                                if (effectivePersistTurn && chatId != null &&
                                    (structureChanged || now - lastWaifuProcessPublishedAt >= 100L)
                                ) {
                                    // 工具结构变化立即展示；计时由共享状态通知，长输出仍限制写库频率。
                                    addMessageToChat(chatId, message)
                                    if (toolPosition == null) publishedWaifuToolPositions.remove(message.timestamp)
                                    else publishedWaifuToolPositions[message.timestamp] = toolPosition
                                    lastWaifuProcessPublishedAt = now
                                }
                                tryEmitScrollToBottomThrottled(chatId)
                            },
                            appendMessage = { segmentMessage, interrupt ->
                                if (effectivePersistTurn && chatId != null) {
                                    addMessageToChat(chatId, segmentMessage)
                                    if (segmentMessage.toolTimingState != null) {
                                        publishedWaifuToolPositions[segmentMessage.timestamp] =
                                            segmentMessage.toolTimingStartIndex to segmentMessage.waifuToolCallCount()
                                    }
                                }
                                if (getIsAutoReadEnabled() &&
                                    !WaifuMessageProcessor.isProcessOnlyMessage(segmentMessage.content)
                                ) {
                                    val speechContent = WaifuMessageProcessor.cleanContentForWaifu(segmentMessage.content)
                                    if (speechContent.isNotBlank()) {
                                        didStreamAutoRead = true
                                        speakMessageHandler(speechContent, interrupt || isFirstWaifuAutoReadSegment || waifuSpeechNeedsInterrupt)
                                        isFirstWaifuAutoReadSegment = false
                                        waifuSpeechNeedsInterrupt = false
                                    }
                                }
                                tryEmitScrollToBottomThrottled(chatId)
                            },
                            removeMessages = { messages ->
                                if (messages.any { !WaifuMessageProcessor.isProcessOnlyMessage(it.content) }) {
                                    waifuSpeechNeedsInterrupt = true
                                }
                                lastWaifuProcessPublishedAt = 0L
                                val removedTimestamps = messages.map { it.timestamp }
                                removedTimestamps.forEach { publishedWaifuToolPositions.remove(it) }
                                if (effectivePersistTurn && chatId != null) {
                                    retractStreamingMessages(chatId, removedTimestamps)
                                }
                            },
                        )

                        suspend fun syncWaifuMessageMetrics(sourceMessage: ChatMessage) {
                            toolTimingState.stopActive(messageTimingNow())
                            if (effectivePersistTurn && chatId != null) {
                                persistWaifuTerminalSegments(chatId, waifuEmittedMessages, sourceMessage)
                            }
                        }
                        syncWaifuMessageMetricsHandler = { sourceMessage ->
                            syncWaifuMessageMetrics(sourceMessage)
                        }

                        // 只有在非waifu模式下才添加初始的AI消息
                        if (!isWaifuModeEnabled) {
                            withContext(Dispatchers.Main) {
                                if (effectivePersistTurn && chatId != null) {
                                    persistAssistantMessage(chatId, aiMessage, steering)
                                }
                            }
                        }

                        // 启动一个独立的协程来收集流内容并持续更新数据库
                        val streamCollectionResult = CompletableDeferred<Throwable?>()
                        chatRuntime.streamCollectionJob =
                            // 收集与保存都属于本次发送，直接取消 send Job 也会停止其写入。
                            CoroutineScope(currentCoroutineContext()).launch(Dispatchers.IO) {
                                try {
                                    var hasLoggedFirstChunk = false
                                    var lastStreamingPersistAt = 0L
                                    val revisionTracker = TextStreamRevisionTracker()
                                    var revisionCount = 0
                                    var receivedChunks = 0L
                                    var receivedChars = 0
                                    var lastProgressLogAt = messageTimingNow()
                                    val revisionMutex = Mutex()
                                    val autoReadBuffer = StringBuilder()
                                    var isFirstAutoReadSegment = true
                                    val autoReadStream =
                                        // 朗读关闭时不建立全文解析订阅，避免无用的 Markdown/XML 扫描拖住回合结束。
                                        if (!isWaifuModeEnabled && getIsAutoReadEnabled()) {
                                            WaifuMessageProcessor.streamTtsText(sharedCharStream)
                                        } else {
                                            null
                                        }
                                    val revisableStream = sharedCharStream as? TextStreamEventCarrier

                                    fun flushAutoReadSegment(segment: String, interrupt: Boolean) {
                                        val trimmed = segment.trim()
                                        if (trimmed.isNotEmpty()) {
                                            didStreamAutoRead = true
                                            AppLogger.d(
                                                TAG,
                                                "autoRead[flush] interrupt=$interrupt didStreamAutoRead=$didStreamAutoRead len=${trimmed.length} preview=\"${speechPreview(trimmed)}\""
                                            )
                                            speakMessageHandler(trimmed, interrupt)
                                        } else if (segment.isNotEmpty()) {
                                            AppLogger.d(
                                                TAG,
                                                "autoRead[flush.skipBlank] rawLen=${segment.length}"
                                            )
                                        }
                                    }

                                    fun tryFlushAutoRead() {
                                        if (!getIsAutoReadEnabled()) return
                                        if (isWaifuModeEnabled) return
                                        while (true) {
                                            val bufferBefore = autoReadBuffer.length
                                            val cutIdx = TtsSegmenter.nextSegmentEnd(autoReadBuffer)
                                            if (cutIdx < 0) return

                                            val seg = autoReadBuffer.substring(0, cutIdx)
                                            autoReadBuffer.delete(0, cutIdx)
                                            AppLogger.d(
                                                TAG,
                                                "autoRead[cut] cutIdx=$cutIdx bufferBefore=$bufferBefore bufferAfter=${autoReadBuffer.length} firstSegment=$isFirstAutoReadSegment rawLen=${seg.length} preview=\"${speechPreview(seg)}\""
                                            )

                                            flushAutoReadSegment(seg, interrupt = isFirstAutoReadSegment)
                                            isFirstAutoReadSegment = false
                                        }
                                    }

                                    fun claimStreamingSnapshot(): Boolean {
                                        if (!effectivePersistTurn || isWaifuModeEnabled || chatId == null) return false
                                        val now = messageTimingNow()
                                        if (now - lastStreamingPersistAt < STREAM_PERSIST_INTERVAL_MS) {
                                            return false
                                        }
                                        lastStreamingPersistAt = now
                                        return true
                                    }

                                    suspend fun persistStreamingSnapshot(snapshot: StreamingMessageSnapshot) {
                                        val targetChatId = chatId ?: return
                                        val startedAt = messageTimingNow()
                                        steering.transcriptMutex.withLock {
                                            val lockedAt = messageTimingNow()
                                            if (steering.streamingWritesClosed) return@withLock
                                            // 工具边界或新插话可能先保存较新的版本，旧异步快照不能覆盖它。
                                            if (snapshot.rawChars < steering.persistedRawChars ||
                                                snapshot.revisionCount < steering.persistedRevisionCount
                                            ) return@withLock
                                            val projected = steering.steeredTranscript.project(
                                                aiMessage.withStreamingContent(snapshot.content),
                                            )
                                            val projectedAt = messageTimingNow()
                                            projected.forEach { addMessageToChat(targetChatId, it) }
                                            steering.persistedRawChars = snapshot.rawChars
                                            steering.persistedRevisionCount = snapshot.revisionCount
                                            AppLogger.d(TAG,
                                                "stream.snapshot chatId=$activeChatId turnId=$turnId rawChars=${snapshot.rawChars} rootChars=${snapshot.content.length} lockMs=${lockedAt - startedAt} projectMs=${projectedAt - lockedAt} persistMs=${messageTimingNow() - projectedAt}")
                                        }
                                    }

                                    val snapshotFailure = AtomicReference<Throwable?>()
                                    val collectionOwner = currentCoroutineContext().job
                                    val snapshotWriter = StreamingSnapshotWriter<StreamingMessageSnapshot>(
                                        scope = this,
                                        onFailure = { error ->
                                            // 保存自身的超时或取消是保存失败，不能误作用户取消请求。
                                            val failure = if (error is CancellationException) {
                                                IllegalStateException("流式快照保存失败", error)
                                            } else error
                                            snapshotFailure.compareAndSet(null, failure)
                                            if (chatRuntime.activeTurnId == turnId) {
                                                interruptedSnapshot.compareAndSet(null, readCurrentTurnCancellationSnapshot(activeChatId))
                                                service.cancelConversation()
                                            }
                                            collectionOwner.cancel(CancellationException("流式快照保存失败", failure))
                                        },
                                        persist = { persistStreamingSnapshot(it) },
                                    )

                                    val autoReadJob =
                                        autoReadStream?.let { stream ->
                                            launch {
                                                stream.collect { char ->
                                                    autoReadBuffer.append(char)
                                                    tryFlushAutoRead()
                                                }
                                            }
                                        }
                                    val waifuSegmentsJob =
                                        if (isWaifuModeEnabled) {
                                            launch {
                                                WaifuMessageProcessor.streamSegmentUpdatesWithTypingQueue(
                                                    sourceStream = sharedCharStream,
                                                    removePunctuation = waifuRemovePunctuation,
                                                    charDelayMs = waifuCharDelay,
                                                ).collect { update ->
                                                    withContext(Dispatchers.Main) {
                                                        waifuMessageStore.apply(update)
                                                    }
                                                }
                                            }
                                        } else {
                                            null
                                        }

                                    val revisionJob =
                                        revisableStream?.let { carrier ->
                                            launch {
                                                carrier.eventChannel.collect { event ->
                                                    when (event.eventType) {
                                                        TextStreamEventType.SAVEPOINT -> {
                                                            revisionMutex.withLock {
                                                                revisionCount++
                                                                revisionTracker.savepoint(event.id, event.contentLength)
                                                            }
                                                        }

                                                        TextStreamEventType.ROLLBACK -> {
                                                            revisionMutex.withLock {
                                                                revisionCount++
                                                                val content = revisionTracker.rollback(
                                                                    event.id, event.contentLength, event.discardedLength,
                                                                ) ?: return@withLock
                                                                val snapshot = StreamingMessageSnapshot(
                                                                    content.toString(), revisionTracker.rawContentLength, revisionCount,
                                                                )
                                                                aiMessage.content = snapshot.content
                                                                // 投递与文本及修订持同一把锁，旧版本不能晚到并覆盖新 pending。
                                                                if (claimStreamingSnapshot()) snapshotWriter.submit(snapshot)
                                                            }
                                                            if (!isWaifuModeEnabled) {
                                                                tryEmitScrollToBottomThrottled(chatId)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                    try {
                                        updateSendPhase(activeChatId, chatRuntime, turnId, "response_text")
                                        try {
                                            sharedCharStream.collect { chunk ->
                                                if (!hasLoggedFirstChunk) {
                                                    hasLoggedFirstChunk = true
                                                    if (firstResponseElapsed == null) {
                                                        firstResponseElapsed = messageTimingNow()
                                                        chatRuntime.firstResponseElapsed = firstResponseElapsed
                                                    }
                                                    logMessageTiming(
                                                        stage = "delegate.firstResponseChunk",
                                                        startTimeMs = responseStartTime,
                                                        details = "chatId=$activeChatId, firstChunkLength=${chunk.length}"
                                                    )
                                                }
                                                receivedChunks++
                                                receivedChars += chunk.length
                                                val now = messageTimingNow()
                                                if (now - lastProgressLogAt >= 5_000L) {
                                                    AppLogger.d(TAG, "stream.consume chatId=$activeChatId turnId=$turnId chunks=$receivedChunks rawChars=$receivedChars")
                                                    lastProgressLogAt = now
                                                }
                                                revisionMutex.withLock {
                                                    val liveContent = revisionTracker.append(chunk)
                                                    // 先领取保存间隔再生成全文，文本收集不等待解析或数据库。
                                                    if (claimStreamingSnapshot()) {
                                                        val snapshot = StreamingMessageSnapshot(
                                                            liveContent.toString(), revisionTracker.rawContentLength, revisionCount,
                                                        )
                                                        aiMessage.content = snapshot.content
                                                        snapshotWriter.submit(snapshot)
                                                    }
                                                }
                                                if (!isWaifuModeEnabled) {
                                                    tryEmitScrollToBottomThrottled(chatId)
                                                }
                                            }
                                        } finally {
                                            withContext(NonCancellable) {
                                                updateSendPhase(activeChatId, chatRuntime, turnId, "revision_cleanup")
                                                revisionJob?.cancelAndJoin()
                                                // 取消时先应用最终修订，再允许统计和终态保存。
                                                aiMessage.content =
                                                    revisionMutex.withLock {
                                                        revisionTracker.applyEventHistory(revisableStream?.eventChannel?.replayCache.orEmpty()).toString()
                                                    }
                                            }
                                        }

                                        AppLogger.d(TAG, "stream.collected chatId=$activeChatId turnId=$turnId chunks=$receivedChunks rawChars=$receivedChars")
                                        updateSendPhase(activeChatId, chatRuntime, turnId, "snapshot_drain")
                                        snapshotWriter.finish()
                                        snapshotFailure.get()?.let { throw it }

                                        if (autoReadJob != null) {
                                            updateSendPhase(activeChatId, chatRuntime, turnId, "speech_drain")
                                            autoReadJob.join()
                                        }
                                        if (waifuSegmentsJob != null) {
                                            updateSendPhase(activeChatId, chatRuntime, turnId, "waifu_drain")
                                            waifuSegmentsJob.join()
                                        }
                                        updateSendPhase(activeChatId, chatRuntime, turnId, "response_collected")

                                        if (getIsAutoReadEnabled() && !isWaifuModeEnabled) {
                                            val remaining = autoReadBuffer.toString()
                                            autoReadBuffer.clear()
                                            AppLogger.d(
                                                TAG,
                                                "autoRead[remaining] firstSegment=$isFirstAutoReadSegment rawLen=${remaining.length} trimmedLen=${remaining.trim().length} preview=\"${speechPreview(remaining)}\""
                                            )
                                            flushAutoReadSegment(remaining, interrupt = isFirstAutoReadSegment)
                                        }
                                    } catch (error: Throwable) {
                                        throw snapshotFailure.get() ?: error
                                    } finally {
                                        withContext(NonCancellable) { snapshotWriter.cancelAndJoin() }
                                    }
                                } catch (t: Throwable) {
                                    if (!streamCollectionResult.isCompleted) {
                                        streamCollectionResult.complete(t)
                                    }
                                    // 普通失败由主请求统一收尾，独立收集协程不再重复抛出。
                                    if (t is kotlinx.coroutines.CancellationException || t !is Exception) throw t
                                } finally {
                                    if (!streamCollectionResult.isCompleted) {
                                        streamCollectionResult.complete(null)
                                    }
                                }
                            }

                        val streamCollectionError = streamCollectionResult.await()
                        val terminalFailure = streamCollectionError ?: sharedCharStream.completionCause
                        if (terminalFailure != null) {
                            if (terminalFailure is kotlinx.coroutines.CancellationException || terminalFailure !is Exception) {
                                throw terminalFailure
                            }
                            // 共享流已完成异常传递；普通请求错误直接进入终态，不在大型发送协程中再次抛出。
                            shouldFinalizeInterruptedMessage = true
                            shouldNotifyTurnComplete = false
                            finalInputStateAfterSend = reportTurnFailure(terminalFailure.message.orEmpty(), terminalFailure)
                            return@request
                        }
                        // 直接检查服务终态，避免状态监听尚未调度时把失败标成完成。
                        val requestError = service.inputProcessingState.value as? EnhancedInputProcessingState.Error
                        if (requestError != null) {
                            shouldFinalizeInterruptedMessage = true
                            shouldNotifyTurnComplete = false
                            finalInputStateAfterSend = reportTurnFailure(requestError.message)
                            return@request
                        }
                        logMessageTiming(
                            stage = "delegate.sharedStreamComplete",
                            startTimeMs = responseStartTime,
                            details = "chatId=$activeChatId"
                        )

                        runCatching {
                            turnInputTokens = service.getCurrentInputTokenCount()
                            turnOutputTokens = service.getCurrentOutputTokenCount()
                            turnCachedInputTokens = service.getCurrentCachedInputTokenCount()
                        }.onFailure {
                            AppLogger.w(TAG, "读取本轮 token 统计失败", it)
                        }

                        val waitDurationMs =
                            if (requestStartElapsed > 0L && firstResponseElapsed != null) {
                                (firstResponseElapsed!! - requestStartElapsed).coerceAtLeast(0L)
                            } else {
                                0L
                            }
                        val outputDurationMs =
                            if (firstResponseElapsed != null) {
                                (messageTimingNow() - firstResponseElapsed!!).coerceAtLeast(0L)
                            } else {
                                0L
                            }

                        if (requestSentAt > 0L) {
                            if (userMessageAdded && chatId != null) {
                                userMessage =
                                    userMessage.withTurnMetrics(
                                        inputTokens = turnInputTokens,
                                        outputTokens = turnOutputTokens,
                                        cachedInputTokens = turnCachedInputTokens,
                                        sentAt = requestSentAt,
                                        outputDurationMs = outputDurationMs,
                                        waitDurationMs = waitDurationMs
                                    )
                                addMessageToChat(chatId, userMessage)
                            }

                            aiMessage =
                                aiMessage.withTurnMetrics(
                                    inputTokens = turnInputTokens,
                                    outputTokens = turnOutputTokens,
                                    cachedInputTokens = turnCachedInputTokens,
                                    sentAt = requestSentAt,
                                    outputDurationMs = outputDurationMs,
                                    waitDurationMs = waitDurationMs
                                )
                        }
                        aiMessage = aiMessage.copy(completedAt = System.currentTimeMillis())

                        shouldNotifyTurnComplete = true
                        finalInputStateAfterSend = EnhancedInputProcessingState.Completed

                        val summaryState = pendingAsyncSummaryUiByChatId[chatId]
                        if (summaryState != null) {
                            setSuppressIdleCompletedStateForChat(chatId, true)
                            finalInputStateAfterSend = summaryState
                        }

                        logMessageTiming(
                            stage = "delegate.responseProcessingComplete",
                            startTimeMs = responseStartTime,
                            details = "chatId=$activeChatId, waifu=$isWaifuModeEnabled, autoRead=$didStreamAutoRead"
                        )
                    }
                }
            }
        chatRuntime.sendJob = sendJob
        sendJob.invokeOnCompletion { failure ->
            if (failure != null) {
                toolBoundaryMessageReady.complete(null)
                steering.canSteer = false
                steering.prepareSteeringInput = null
                steering.inputInbox.close().forEach { it.returned() }
                cleanupRuntimeAfterSend(chatId, chatRuntime, turnId)
                if (chatRuntime.activeTurnId == turnId && chatRuntime.sendJob === sendJob) {
                    chatRuntime.sendJob = null
                    if (failure is CancellationException && !chatRuntime.cancellationInProgress) {
                        setChatInputProcessingState(chatId, EnhancedInputProcessingState.Idle)
                    }
                    steering.steeredTranscript.release()
                }
            }
        }
        sendJob.start()
        return sendJob
    }

    suspend fun regenerateAiMessageVariant(
        chatId: String,
        targetMessageTimestamp: Long,
        requestMessageContent: String,
        requestHistory: List<ChatMessage>,
        workspacePath: String?,
        promptFunctionType: PromptFunctionType,
        roleCardId: String,
        currentRoleName: String,
        enableThinking: Boolean,
        enableMemoryAutoUpdate: Boolean,
        maxTokens: Int,
        tokenUsageThreshold: Double,
        chatModelConfigIdOverride: String?,
        chatModelIndexOverride: Int?,
        memorySpaceIdOverride: String?,
        groupOrchestrationMode: Boolean,
        groupParticipantNamesText: String?,
        onVariantPreviewStarted: suspend (ChatMessage) -> Unit,
        onVariantReady: suspend (ChatMessage) -> Unit,
        chatModelIdOverride: String? = null,
    ) {
        val chatRuntime = runtimeFor(chatId)
        if (chatRuntime.isLoading.value) {
            throw IllegalStateException(context.getString(R.string.chat_regenerate_busy))
        }
        val turnId = chatRuntime.turnSequence.incrementAndGet()
        chatRuntime.activeTurnId = turnId

        val currentJob = coroutineContext[Job] ?: throw IllegalStateException("Missing coroutine job")
        var serviceForTerminalCleanup: EnhancedAIService? = null
        var shouldResetInputStateToIdle = false
        chatRuntime.sendJob = currentJob
        resetCurrentTurnToolInvocationCount(chatId)
        chatRuntime.isLoading.value = true
        updateGlobalLoadingState()
        setChatInputProcessingState(
            chatId,
            EnhancedInputProcessingState.Processing(
                LocaleUtils.getLocalizedContext(context).getString(R.string.message_processing)
            ),
        )
        var terminalState: EnhancedInputProcessingState? = null
        var exceptionToPropagate: Exception? = null

        try {
            val service =
                EnhancedAIService.getChatInstance(context, chatId)
                    ?: getEnhancedAiService()
                    ?: throw IllegalStateException(context.getString(R.string.message_ai_service_not_initialized))
            serviceForTerminalCleanup = service
            service.setInputProcessingState(
                EnhancedInputProcessingState.Processing(context.getString(R.string.message_processing))
            )

            chatRuntime.stateCollectionJob?.cancel()
            chatRuntime.stateCollectionJob =
                coroutineScope.launch {
                    service.inputProcessingState.collect { state ->
                        setChatInputProcessingState(chatId, state)
                    }
                }

            val (provider, modelName) =
                service.getDisplayProviderAndModelForFunction(
                    functionType = FunctionType.CHAT,
                    chatModelConfigIdOverride = chatModelConfigIdOverride,
                    chatModelIndexOverride = chatModelIndexOverride,
                    chatModelIdOverride = chatModelIdOverride,
                )

            var firstResponseElapsed: Long? = null
            val requestSentAt = System.currentTimeMillis()
            com.ai.assistance.operit.data.repository.ChatHistoryManager.getInstance(context)
                .markChatUsed(chatId, requestSentAt)
            val requestStartElapsed = messageTimingNow()
            val effectiveRequestMessageContent =
                if (groupOrchestrationMode &&
                    requestMessageContent.trimStart().isNotEmpty() &&
                    !requestMessageContent.trimStart().startsWith("[From user]")
                ) {
                    "[From user]\n$requestMessageContent"
                } else {
                    requestMessageContent
                }

            val toolTimingState = ToolTimingState()
            val responseStream =
                AIMessageManager.sendMessage(
                    enhancedAiService = service,
                    chatId = chatId,
                    messageContent = effectiveRequestMessageContent,
                    chatHistory = requestHistory,
                    workspacePath = workspacePath,
                    promptFunctionType = promptFunctionType,
                    enableThinking = enableThinking,
                    enableMemoryAutoUpdate = enableMemoryAutoUpdate,
                    maxTokens = maxTokens,
                    tokenUsageThreshold = tokenUsageThreshold,
                    onNonFatalError = { error -> keepRequestUiAlive(chatId, turnId, error) },
                    characterName = currentRoleName,
                    roleCardId = roleCardId,
                    currentRoleName = currentRoleName,
                    splitHistoryByRole = true,
                    groupOrchestrationMode = groupOrchestrationMode,
                    groupParticipantNamesText = groupParticipantNamesText,
                    onToolInvocation = { incrementCurrentTurnToolInvocationCount(chatId) },
                    onToolTiming = { toolTimingState.update(it) },
                    chatModelConfigIdOverride = chatModelConfigIdOverride,
                    chatModelIndexOverride = chatModelIndexOverride,
                    chatModelIdOverride = chatModelIdOverride,
                    memorySpaceIdOverride = memorySpaceIdOverride,
                    onVoiceMessageResolved = { source, text ->
                        resolveVoiceMessage(chatId, source, text)
                        Unit
                    },
                )

            val sharedResponseStream = responseStream
            chatRuntime.responseStream = sharedResponseStream

            val aiMessage =
                ChatMessage(
                    sender = "ai",
                    contentStream = sharedResponseStream,
                    timestamp = targetMessageTimestamp,
                    toolTimingState = toolTimingState,
                    roleName = currentRoleName,
                    provider = provider,
                    modelName = modelName,
                    sentAt = requestSentAt,
                )
            onVariantPreviewStarted(aiMessage)

            coroutineScope {
                val revisableStream = sharedResponseStream as? TextStreamEventCarrier
                val revisionTracker = TextStreamRevisionTracker()
                val revisionMutex = Mutex()

                val revisionJob =
                    revisableStream?.let { carrier ->
                        launch {
                            carrier.eventChannel.collect { event ->
                                when (event.eventType) {
                                    TextStreamEventType.SAVEPOINT -> {
                                        revisionMutex.withLock {
                                            revisionTracker.savepoint(event.id, event.contentLength)
                                        }
                                    }

                                    TextStreamEventType.ROLLBACK -> {
                                        val snapshot =
                                            revisionMutex.withLock {
                                                revisionTracker.rollback(event.id, event.contentLength, event.discardedLength)?.toString()
                                            } ?: return@collect
                                        aiMessage.content = snapshot
                                    }
                                }
                            }
                        }
                    }

                sharedResponseStream.collect { chunk ->
                    if (firstResponseElapsed == null) {
                        firstResponseElapsed = messageTimingNow()
                    }
                    revisionMutex.withLock {
                        revisionTracker.append(chunk)
                    }
                }

                revisionJob?.cancelAndJoin()
                aiMessage.content =
                    revisionMutex.withLock {
                        revisionTracker.applyEventHistory(revisableStream?.eventChannel?.replayCache.orEmpty()).toString()
                    }
            }

            sharedResponseStream.completionCause?.let { throw it }
            val requestError = service.inputProcessingState.value as? EnhancedInputProcessingState.Error
            if (requestError != null) throw java.io.IOException(requestError.message)
            val finalContent = resolveFinalContent(aiMessage)
            var turnInputTokens = 0L
            var turnOutputTokens = 0L
            var turnCachedInputTokens = 0L
            runCatching {
                turnInputTokens = service.getCurrentInputTokenCount()
                turnOutputTokens = service.getCurrentOutputTokenCount()
                turnCachedInputTokens = service.getCurrentCachedInputTokenCount()
            }.onFailure {
                AppLogger.w(TAG, "读取重新生成 token 统计失败", it)
            }

            val waitDurationMs =
                if (firstResponseElapsed != null) {
                    (firstResponseElapsed!! - requestStartElapsed).coerceAtLeast(0L)
                } else {
                    0L
                }
            val outputDurationMs =
                if (firstResponseElapsed != null) {
                    (messageTimingNow() - firstResponseElapsed!!).coerceAtLeast(0L)
                } else {
                    0L
                }

            val completedAt = System.currentTimeMillis()
            onVariantReady(
                aiMessage.withTurnMetrics(
                    inputTokens = turnInputTokens,
                    outputTokens = turnOutputTokens,
                    cachedInputTokens = turnCachedInputTokens,
                    sentAt = requestSentAt,
                    outputDurationMs = outputDurationMs,
                    waitDurationMs = waitDurationMs,
                ).freezeToolTimings(finalContent).copy(
                    contentStream = null,
                    completedAt = completedAt,
                )
            )
            terminalState = EnhancedInputProcessingState.Completed
            shouldResetInputStateToIdle = true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                terminalState = EnhancedInputProcessingState.Idle
            } else {
                AppLogger.e(TAG, "单条重新生成失败", e)
                terminalState = EnhancedInputProcessingState.Error(
                    context.getString(R.string.chat_regenerate_single_failed, e.message ?: ""),
                )
                shouldResetInputStateToIdle = false
                setChatInputProcessingState(chatId, requireNotNull(terminalState))
            }
            exceptionToPropagate = e
        } finally {
            if (chatRuntime.activeTurnId == turnId) {
                clearCurrentTurnToolInvocationCount(chatId)
                if (chatRuntime.sendJob === currentJob) {
                    chatRuntime.sendJob = null
                }
                chatRuntime.stateCollectionJob?.cancel()
                chatRuntime.stateCollectionJob = null
                chatRuntime.responseStream = null
                chatRuntime.activeStreamingTurn = null
                if (!chatRuntime.cancellationInProgress) {
                    chatRuntime.isLoading.value = false
                    updateGlobalLoadingState()
                }
                terminalState?.let { state ->
                    setChatInputProcessingState(chatId, state)
                }
                if (shouldResetInputStateToIdle) {
                    serviceForTerminalCleanup?.setInputProcessingState(EnhancedInputProcessingState.Idle)
                    setChatInputProcessingState(chatId, EnhancedInputProcessingState.Idle)
                }
            }
        }
        exceptionToPropagate?.let { throw it }
    }

    private suspend fun notifyTurnComplete(
        chatId: String?,
        activeChatId: String?,
        service: EnhancedAIService,
        calculateNextWindowSize: (suspend () -> Long?)? = null,
        turnOptions: ChatTurnOptions = ChatTurnOptions()
    ) {
        if (!chatId.isNullOrBlank()) {
            val updated = _turnCompleteCounterByChatId.value.toMutableMap()
            updated[chatId] = (updated[chatId] ?: 0L) + 1L
            _turnCompleteCounterByChatId.value = updated
        }
        val nextWindowSize = calculateNextWindowSize?.invoke()
        AppLogger.d(
            TAG,
            "回合完成: chatId=$activeChatId, nextWindow=$nextWindowSize, service=${service.javaClass.simpleName}"
        )
        onTurnComplete(activeChatId, service, nextWindowSize, turnOptions)
    }

    private suspend fun finalizeMessageAndNotify(
        chatId: String?,
        activeChatId: String?,
        aiMessageProvider: () -> ChatMessage,
        steering: TurnSteeringState,
        isWaifuModeEnabled: Boolean,
        skipFinalAutoRead: Boolean,
        syncWaifuMessageMetrics: suspend (ChatMessage) -> Unit,
        calculateNextWindowSize: (suspend () -> Long?)? = null,
        turnOptions: ChatTurnOptions = ChatTurnOptions()
    ): Boolean {
        try {
            val aiMessage = aiMessageProvider()
            // 优先使用共享流的全量重放缓存重建最终文本，避免完成信号早于收集协程处理尾部字符时丢字。
            val finalContent = resolveFinalContent(aiMessage)
            syncSections(aiMessage, finalContent)
            val completedAt = System.currentTimeMillis()

            withContext(Dispatchers.IO) {
                if (isWaifuModeEnabled) {
                    syncWaifuMessageMetrics(aiMessage.copy(completedAt = completedAt))
                    forceEmitScrollToBottom(chatId)
                } else {
                    // 普通模式，直接清理流
                    val finalMessage =
                        aiMessage.freezeToolTimings(finalContent).copy(
                            contentStream = null,
                            completedAt = completedAt,
                        )
                    withContext(Dispatchers.Main) {
                        if (turnOptions.persistTurn && chatId != null) {
                            persistAssistantMessage(chatId, finalMessage, steering)
                        }
                        AppLogger.d(
                            TAG,
                            "autoRead[final] enabled=${getIsAutoReadEnabled()} skipFinalAutoRead=$skipFinalAutoRead len=${finalContent.length} preview=\"${speechPreview(finalContent)}\""
                        )
                        // 如果启用了自动朗读，则朗读完整消息
                        if (getIsAutoReadEnabled() && !skipFinalAutoRead) {
                            speakMessageHandler(finalContent, true)
                        }
                        forceEmitScrollToBottom(chatId)
                    }
                }
            }
        } catch (e: UninitializedPropertyAccessException) {
            AppLogger.d(TAG, "AI消息未初始化，跳过流清理步骤")
        } catch (e: kotlinx.coroutines.CancellationException) {
            AppLogger.d(TAG, "消息收尾阶段被取消，跳过waifu收尾处理")
            throw e
        } catch (e: Exception) {
            AppLogger.e(TAG, "消息定稿保存失败", e)
            throw e
        }
        return false
    }

    private suspend fun reportRequestFailure(
        chatId: String,
        message: String,
        cause: Exception? = null,
    ): EnhancedInputProcessingState.Error {
        if (cause == null) AppLogger.e(TAG, "发送消息时出错: $message")
        else AppLogger.e(TAG, "发送消息时出错", cause)
        val error = context.getString(R.string.message_send_failed, message)
        val state = EnhancedInputProcessingState.Error(error)
        setChatInputProcessingState(chatId, state)
        // 请求失败与 HTTP 重试共用上方提示通道，不再触发需要确认的模态对话框。
        // 每个请求边界只发布一次；流收尾继续保存部分输出并解除加载状态。
        _nonFatalErrorEvent.emit(error)
        return state
    }
    private suspend fun keepRequestUiAlive(chatId: String?, turnId: Long, error: String) {
        val runtime = runtimeFor(chatId)
        if (runtime.activeTurnId != turnId ||
            runtime.cancellationInProgress ||
            runtime.sendJob?.isActive != true
        ) {
            return
        }
        if (!runtime.isLoading.value) {
            runtime.isLoading.value = true
            updateGlobalLoadingState()
        }

        setChatInputProcessingState(
            chatId,
            EnhancedInputProcessingState.Connecting(
                context.getString(R.string.enhanced_retrying_request)
            )
        )
        if (error.isNotBlank()) {
            _nonFatalErrorEvent.emit(error)
        }
    }

    private fun cleanupRuntimeAfterSend(
        chatId: String,
        chatRuntime: ChatRuntime,
        turnId: Long,
    ) {
        if (chatRuntime.activeTurnId != turnId) return
        chatRuntime.streamCollectionJob = null
        chatRuntime.stateCollectionJob?.cancel()
        chatRuntime.stateCollectionJob = null
        chatRuntime.responseStream = null
        chatRuntime.activeStreamingTurn = null
        chatRuntime.currentTurnOptions = ChatTurnOptions()
        chatRuntime.requestSentAt = 0L
        chatRuntime.requestStartElapsed = 0L
        chatRuntime.firstResponseElapsed = null

        if (!chatRuntime.cancellationInProgress) {
            chatRuntime.isLoading.value = false
            updateGlobalLoadingState()
        }
        clearCurrentTurnToolInvocationCount(chatId)
    }

    /**
     * 刷新聚合后的加载状态。
     * 仅重新计算全局/按会话的加载派生值，不会直接改写具体 chat 的 isLoading。
     */
    fun refreshGlobalLoadingState() {
        updateGlobalLoadingState()
    }
}
