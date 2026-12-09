package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages

import android.content.ClipData
import com.ai.assistance.operit.ui.common.markdown.responseProcessKey
import com.ai.assistance.operit.ui.common.markdown.ResponseProcessExpansionState
import com.ai.assistance.operit.ui.theme.script.text.themeTextStroke
import com.ai.assistance.operit.ui.theme.script.themeScriptShape
import com.ai.assistance.operit.ui.theme.script.themeScriptFill
import com.ai.assistance.operit.ui.theme.script.themeScriptTextStyle
import com.ai.assistance.operit.ui.theme.script.themeScriptContentColor
import com.ai.assistance.operit.ui.theme.script.themeScriptDecoration

import com.ai.assistance.operit.ui.common.oktoast.OKToast

import androidx.compose.material.icons.filled.Translate
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline.ChatMessageSlice
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import com.ai.assistance.operit.data.preferences.DisplayPreferencesManager
import com.ai.assistance.operit.data.preferences.ToolCollapseMode
import com.ai.assistance.operit.ui.common.markdown.lazy.LocalMarkdownRenderFragment
import com.ai.assistance.operit.ui.theme.script.LocalThemeSurfaceFragments
import com.ai.assistance.operit.ui.theme.script.ThemeSurfaceFragment
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline.LocalChatMessageSlice
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline.rememberChatTimelineEntries
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline.waifuTimelineJoinsPrevious
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import com.ai.assistance.operit.ui.theme.script.ThemeScriptAlertDialog as AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text
import com.ai.assistance.operit.ui.theme.script.ThemeScriptTextButton as TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.copy.MessageCopyTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.assistance.operit.R
import com.ai.assistance.operit.core.application.OperitApplication
import com.ai.assistance.operit.core.chat.reference.AiReference
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.preferences.WaifuPreferences
import com.ai.assistance.operit.ui.features.conversation.chat.waifu.WaifuUnframedMessage
import com.ai.assistance.operit.ui.features.conversation.chat.waifu.WaifuReplyAvatarRow
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.details.MessageGenerationDetails
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.details.formatMessageCompletionTime
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.details.hasDisplayableMessageTimestamp
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.details.hasDisplayableTimingStats
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.details.hasDisplayableTokenSpeedStats
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.details.hasDisplayableTokenStats
import com.ai.assistance.operit.core.chat.protocol.MessageSectionCodec
import com.ai.assistance.operit.data.model.MessageSection
import com.ai.assistance.operit.data.model.ChatMessageDisplayMode
import com.ai.assistance.operit.data.model.ChatMessageLocatorPreview

import androidx.compose.ui.window.PopupProperties

import androidx.compose.material.icons.filled.AutoFixHigh

import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.ui.draw.alpha
import com.ai.assistance.operit.core.chat.media.MediaLinkParser
import com.ai.assistance.operit.plugins.chatmessage.ChatMessageMenuDialogRequest
import com.ai.assistance.operit.plugins.chatmessage.ChatMessageMenuItemDefinition
import com.ai.assistance.operit.plugins.chatmessage.ChatMessageMenuItemParams
import com.ai.assistance.operit.plugins.chatmessage.ChatMessageMenuItemRegistry
import com.ai.assistance.operit.ui.common.composedsl.ToolPkgComposeDslDialogHost
import com.ai.assistance.operit.ui.common.markdown.markdownToPlainTextForCopy
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.style.cursor.CursorStyleChatMessage
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.style.bubble.BubbleImageStyleConfig
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.style.bubble.BubbleStyleChatMessage
import com.ai.assistance.operit.ui.theme.LocalThemePreferenceSnapshot
import com.ai.assistance.operit.util.logging.AppLogger
import com.ai.assistance.operit.core.chat.protocol.ChatMarkupRegex
import com.ai.assistance.operit.util.markdown.LatexMathMlConverter
import com.ai.assistance.operit.ui.features.conversation.chat.foundation.list.animateScrollToEnd
import com.ai.assistance.operit.ui.features.conversation.chat.foundation.model.ChatStyle
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.details.MessageInfoDialog
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.navigation.ChatScrollNavigator
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap

/** 按已有片段分类提取正文，避免工具结果中的标签示例改变复制边界。 */
internal fun cleanMessageContentForCopy(sections: List<MessageSection>): String {
    return sections.filterIsInstance<MessageSection.Text>()
        .joinToString(separator = "") { it.content }
        // 移除正文中的附件、情绪和媒体内部标记，保留 Markdown 与字面代码示例。
        .replace(ChatMarkupRegex.emotionTag, "")
        .replace(ChatMarkupRegex.workspaceAttachmentTag, "")
        .replace(ChatMarkupRegex.attachmentTag, "")
        .replace(ChatMarkupRegex.attachmentSelfClosingTag, "")
        .let(MediaLinkParser::removeImageLinks)
        .let(MediaLinkParser::removeMediaLinks)
        .trim()
}

/** XML 源沿用原片段边界，保留工具标记并移除供应商协议元数据。 */
internal fun cleanMessageContentForXmlCopy(sections: List<MessageSection>): String {
    return MessageSectionCodec.render(
        sections.filterNot { it is MessageSection.Protocol }
    ).trim()
}

internal data class MessageCopyContent(
    val markdownSource: String,
    val xmlSource: String,
)

/** 复制与聊天展示使用相同的协议过滤，原始 sections 继续供保存和后续请求使用。 */
internal fun buildMessageCopyContent(message: ChatMessage): MessageCopyContent {
    val visibleSections = message.displaySections()
    return MessageCopyContent(
        markdownSource = cleanMessageContentForCopy(visibleSections),
        xmlSource = cleanMessageContentForXmlCopy(visibleSections),
    )
}

internal suspend fun buildSelectedMessagesPlainText(
    messages: List<ChatMessage>,
    markdownToPlainText: suspend (String) -> String,
): String {
    return messages
        .filter { message -> message.sender == "user" || message.sender == "ai" }
        .filterNot(::isHiddenUserPlaceholder)
        .mapNotNull { message ->
            markdownToPlainText(buildMessageCopyContent(message).markdownSource)
                .trim()
                .takeIf(String::isNotEmpty)
        }
        .joinToString("\n\n")
}

private fun isHiddenUserPlaceholder(message: ChatMessage): Boolean {
    return message.sender == "user" &&
        message.displayMode == ChatMessageDisplayMode.HIDDEN_PLACEHOLDER
}

@Composable
fun ChatArea(
    chatHistory: List<ChatMessage>,
    currentChatId: String,
    scrollState: LazyListState,
    aiReferences: List<AiReference> = emptyList(),
    isLoading: Boolean,
    enableDialogs: Boolean = true,
    userMessageColor: Color,
    aiMessageColor: Color,
    userTextColor: Color,
    aiTextColor: Color,
    systemMessageColor: Color,
    systemTextColor: Color,
    thinkingBackgroundColor: Color,
    thinkingTextColor: Color,
    hasBackgroundImage: Boolean = false,
    modifier: Modifier = Modifier,
    onSelectMessageToEdit: ((Int, ChatMessage, String) -> Unit)? = null,
    onCopyMessage: ((ChatMessage) -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null,
    onDeleteCurrentMessageVariant: ((Int) -> Unit)? = null,
    onDeleteMessagesFrom: ((Int) -> Unit)? = null,
    onRollbackToMessage: ((Int) -> Unit)? = null, // 回滚到指定消息的回调
    onRegenerateMessage: ((Int) -> Unit)? = null,
    onSwitchMessageVariant: ((Int, Int) -> Unit)? = null,
    onSpeakMessage: ((ChatMessage) -> Unit)? = null, // 添加朗读回调参数
    onAutoReadMessage: ((String) -> Unit)? = null, // 添加自动朗读回调参数
    onReplyToMessage: ((ChatMessage) -> Unit)? = null, // 添加回复回调参数
    onToggleFavoriteMessage: ((Long, Boolean) -> Unit)? = null,
    onCreateBranch: ((Long) -> Unit)? = null, // 添加创建分支回调参数
    onInsertSummary: ((ChatMessage) -> Unit)? = null, // 添加插入总结回调参数
    onTranslateMessage: ((Long, String) -> Unit)? = null,
    onMentionRoleFromAvatar: ((String) -> Unit)? = null, // 长按角色头像提及
    autoScrollToBottom: Boolean = true,
    onAutoScrollToBottomChange: ((Boolean) -> Unit)? = null,
    scrollToBottomRequests: Flow<Unit>? = null,
    hasOlderDisplayHistory: Boolean = false,
    hasNewerDisplayHistory: Boolean = false,
    isLoadingDisplayWindow: Boolean = false,
    onLoadOlderDisplayWindow: (() -> Unit)? = null,
    onLoadNewerDisplayWindow: (() -> Unit)? = null,
    onShowLatestDisplayWindow: (() -> Unit)? = null,
    loadMessageLocatorEntries: (suspend (String, String) -> List<ChatMessageLocatorPreview>)? = null,
    onRevealMessageForLocator: (suspend (Long) -> Boolean)? = null,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    userChatStyle: ChatStyle = ChatStyle.CURSOR,
    aiChatStyle: ChatStyle = ChatStyle.CURSOR,
    cursorUserBubbleLiquidGlass: Boolean = false,
    cursorUserBubbleWaterGlass: Boolean = false,
    bubbleUserBubbleLiquidGlass: Boolean = false,
    bubbleUserBubbleWaterGlass: Boolean = false,
    bubbleAiBubbleLiquidGlass: Boolean = false,
    bubbleAiBubbleWaterGlass: Boolean = false,
    isMultiSelectMode: Boolean = false, // 是否处于多选模式
    selectedMessageIndices: Set<Int> = emptySet(), // 已选中的消息索引集合
    onToggleMultiSelectMode: ((Int?) -> Unit)? = null, // 切换多选模式的回调，可传入要初始选中的消息索引
    onToggleMessageSelection: ((Int) -> Unit)? = null, // 切换消息选中状态的回调
    horizontalPadding: Dp = 16.dp, // 水平内边距，可自定义
    bubbleUserImageStyle: BubbleImageStyleConfig? = null,
    bubbleAiImageStyle: BubbleImageStyleConfig? = null,
    bubbleUserRoundedCornersEnabled: Boolean = true,
    bubbleAiRoundedCornersEnabled: Boolean = true,
    bubbleUserContentPaddingLeft: Float = 12f,
    bubbleUserContentPaddingRight: Float = 12f,
    bubbleAiContentPaddingLeft: Float = 12f,
    bubbleAiContentPaddingRight: Float = 12f,
    showChatFloatingDotsAnimation: Boolean = true,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val firstHistoryDrawModifier = remember(context) {
        val application = context.applicationContext as? OperitApplication
        if (application == null) Modifier else Modifier.drawWithContent {
            drawContent()
            if (size.width > 0f && size.height > 0f) application.onFirstChatMessageDrawn()
        }
    }
    val themeSnapshot = LocalThemePreferenceSnapshot.current
    val showMessageTokenStats = themeSnapshot.showMessageTokenStats
    val showMessageTimingStats = themeSnapshot.showMessageTimingStats
    val showMessageTokenSpeed = themeSnapshot.showMessageTokenSpeed
    val showMessageTimestamp = themeSnapshot.showMessageTimestamp
    val waifuPreferences = remember(context) { WaifuPreferences.getInstance(context) }
    val waifuEnabled by waifuPreferences.enableWaifuModeFlow.collectAsState(initial = false)
    // Waifu 与普通模式共用思考展示设置，时间线和两种消息样式保持一致。
    var pendingJumpToMessageTimestamp by remember(currentChatId) { mutableStateOf<Long?>(null) }
    val lastMessage = chatHistory.lastOrNull()
    val displayPreferences = remember(context) { DisplayPreferencesManager.getInstance(context) }
    val toolCollapseMode by displayPreferences.toolCollapseMode.collectAsState(initial = ToolCollapseMode.ALL)
    val timelineEntries = rememberChatTimelineEntries(
        messages = chatHistory,
        chatId = currentChatId,
        showThinkingProcess = themeSnapshot.showThinkingProcess,
        showStatusTags = themeSnapshot.showStatusTags,
        toolCollapseMode = toolCollapseMode,
        waifuEnabled = waifuEnabled,
    )
    val historyHeaderCount = if (hasOlderDisplayHistory) 1 else 0
    val itemMessageIndices = List(historyHeaderCount) { -1 } + timelineEntries.map { it.messageIndex }
    val lastRenderNodes = timelineEntries.lastOrNull()?.slice?.state?.renderNodes
    var hasLastAiMessageStartedStreaming by remember(lastMessage?.timestamp) {
        mutableStateOf(lastMessage?.run { sender == "ai" && content.isNotBlank() } == true)
    }

    val messagesCount = chatHistory.size
    LaunchedEffect(currentChatId, chatHistory.isEmpty()) {
        if (chatHistory.isEmpty()) {
            pendingJumpToMessageTimestamp = null
        }
    }

    val expandedResponseProcesses = ResponseProcessExpansionState.expandedIds(currentChatId)
    val lastMessageContentLength = lastMessage?.content?.length
    LaunchedEffect(
        pendingJumpToMessageTimestamp,
        chatHistory.firstOrNull()?.timestamp,
        chatHistory.lastOrNull()?.timestamp,
        timelineEntries.size,
        expandedResponseProcesses,
    ) {
        val targetTimestamp = pendingJumpToMessageTimestamp ?: return@LaunchedEffect
        val messageIndex = chatHistory.indexOfFirst { it.timestamp == targetTimestamp }
        val blockIndex = timelineEntries.indexOfFirst { it.messageIndex == messageIndex }
        if (messageIndex < 0 || blockIndex < 0) return@LaunchedEffect
        val targetMessage = chatHistory[messageIndex]
        val processId = responseProcessKey(targetMessage.timestamp, targetMessage.selectedVariantIndex)
        if (targetMessage.sender == "ai" && !ResponseProcessExpansionState.isExpanded(currentChatId, processId)) {
            ResponseProcessExpansionState.expand(currentChatId, processId)
            return@LaunchedEffect // Rebuild the lazy rows before calculating the scroll position.
        }
        val isLatest = messageIndex == chatHistory.lastIndex && !hasNewerDisplayHistory
        onAutoScrollToBottomChange?.invoke(isLatest)
        if (isLatest) {
            scrollState.animateScrollToEnd()
        } else {
            scrollState.animateScrollToItem(historyHeaderCount + blockIndex)
        }
        pendingJumpToMessageTimestamp = null
    }

    LaunchedEffect(lastMessage?.timestamp, lastMessage?.contentStream) {
        val lastAiMessageHasStaticContent =
            lastMessage?.let { it.sender == "ai" && it.content.isNotBlank() } == true
        hasLastAiMessageStartedStreaming = lastAiMessageHasStaticContent

        val shouldAwaitFirstChunk =
            lastMessage?.let {
                it.sender == "ai" && it.content.isBlank() && it.contentStream != null
            } == true
        val stream = lastMessage?.contentStream

        if (!lastAiMessageHasStaticContent && shouldAwaitFirstChunk && stream != null) {
            stream.collect { chunk ->
                if (!hasLastAiMessageStartedStreaming && chunk.isNotEmpty()) {
                    hasLastAiMessageStartedStreaming = true
                }
            }
        }
    }

    val isLatestMessageVisible = messagesCount > 0 && !hasNewerDisplayHistory
    val showLoadingIndicator =
        isLatestMessageVisible &&
            isLoading &&
            (
                lastMessage?.sender == "user" ||
                    lastMessage?.let {
                        it.sender == "ai" &&
                            it.content.isBlank() &&
                            !hasLastAiMessageStartedStreaming
                    } == true
            )
    val shouldHideLastAiMessage =
        isLatestMessageVisible &&
            showLoadingIndicator &&
            aiChatStyle == ChatStyle.BUBBLE &&
            lastMessage?.sender == "ai"
    var scrollRequest by remember(currentChatId) { mutableLongStateOf(0L) }
    LaunchedEffect(currentChatId, scrollToBottomRequests) {
        scrollToBottomRequests?.collect { scrollRequest++ }
    }
    val tailIndex = timelineEntries.size + historyHeaderCount +
        (if (hasNewerDisplayHistory) 1 else 0) + (if (showLoadingIndicator) 1 else 0)
    // 流式通知、节点更新和输入栏高度只驱动这一处自动跟随，避免动画与立即滚动争用列表。
    // 展开历史卡片不触发跳到底部；窗口正在重载或用户上翻时也不抢占位置。
    LaunchedEffect(
        currentChatId,
        autoScrollToBottom,
        scrollRequest,
        messagesCount,
        showLoadingIndicator,
        hasNewerDisplayHistory,
        isLoadingDisplayWindow,
        bottomPadding,
        lastMessageContentLength,
        lastMessage?.contentStream,
        lastRenderNodes?.size,
        lastRenderNodes?.lastOrNull()?.content?.length,
    ) {
        if (!autoScrollToBottom || isLoadingDisplayWindow) return@LaunchedEffect
        if (hasNewerDisplayHistory && onShowLatestDisplayWindow != null) {
            onShowLatestDisplayWindow.invoke()
        } else if (messagesCount > 0) {
            scrollState.scrollToItem(tailIndex)
        }
    }
    Box(
        modifier =
            modifier
                .background(Color.Transparent),
    ) {
        LazyColumn(
            state = scrollState,
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding).background(Color.Transparent),
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
        ) {
            if (hasOlderDisplayHistory) {
                item(key = "older-history") {
                    Text(
                        text = stringResource(id = R.string.load_more_history),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAutoScrollToBottomChange?.invoke(false)
                                    if (!isLoadingDisplayWindow) {
                                        onLoadOlderDisplayWindow?.invoke()
                                    }
                                }
                                .padding(vertical = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            itemsIndexed(timelineEntries, key = { _, entry -> entry.key }, contentType = { _, entry -> if (entry.slice?.split == true) "message-block" else "message" }) { timelineIndex, entry ->
                val actualIndex = entry.messageIndex
                val message = chatHistory[actualIndex]
                val showGenerationMetadata = showWaifuGenerationMetadata(chatHistory, actualIndex, waifuEnabled)
                val shouldHide = shouldHideLastAiMessage && actualIndex == messagesCount - 1 && message.sender == "ai"

                val trackFirstDraw = !shouldHide && message.contentStream == null &&
                    !isHiddenUserPlaceholder(message) && message.content.isNotBlank() &&
                    (message.sender != "ai" || entry.slice != null)

                CompositionLocalProvider(LocalThemePreferenceSnapshot provides themeSnapshot) {
                    MessageItem(
                        modifier = if (trackFirstDraw) firstHistoryDrawModifier else Modifier,
                        index = actualIndex,
                        currentChatId = currentChatId,
                        message = message,
                        waifuEnabled = waifuEnabled,
                        waifuJoinedToPrevious = waifuTimelineJoinsPrevious(
                            chatHistory, timelineEntries.getOrNull(timelineIndex - 1), entry, waifuEnabled,
                        ),
                        isWaifuProcess = entry.waifuProcess,
                        enableDialogs = enableDialogs,
                        userMessageColor = userMessageColor,
                        aiMessageColor = aiMessageColor,
                        userTextColor = userTextColor,
                        aiTextColor = aiTextColor,
                        systemMessageColor = systemMessageColor,
                        systemTextColor = systemTextColor,
                        thinkingBackgroundColor = thinkingBackgroundColor,
                        thinkingTextColor = thinkingTextColor,
                        onSelectMessageToEdit = onSelectMessageToEdit,
                        onCopyMessage = onCopyMessage,
                        onDeleteMessage = onDeleteMessage,
                        onDeleteCurrentMessageVariant = onDeleteCurrentMessageVariant,
                        onDeleteMessagesFrom = onDeleteMessagesFrom,
                        onRollbackToMessage = onRollbackToMessage,
                        onRegenerateMessage = onRegenerateMessage,
                        onSwitchMessageVariant = onSwitchMessageVariant,
                        onSpeakMessage = onSpeakMessage,
                        onReplyToMessage = onReplyToMessage,
                        onToggleFavoriteMessage = onToggleFavoriteMessage,
                        onCreateBranch = onCreateBranch,
                        onInsertSummary = onInsertSummary,
                        onTranslateMessage = onTranslateMessage,
                        onMentionRoleFromAvatar = onMentionRoleFromAvatar,
                        chatStyle = if (message.sender == "user") userChatStyle else aiChatStyle,
                        showMessageTokenStats = showMessageTokenStats && showGenerationMetadata,
                        showMessageTimingStats = showMessageTimingStats && showGenerationMetadata,
                        showMessageTokenSpeed = showMessageTokenSpeed && showGenerationMetadata,
                        showMessageTimestamp = showMessageTimestamp && showGenerationMetadata,
                        cursorUserBubbleLiquidGlass = cursorUserBubbleLiquidGlass,
                        cursorUserBubbleWaterGlass = cursorUserBubbleWaterGlass,
                        bubbleUserBubbleLiquidGlass = bubbleUserBubbleLiquidGlass,
                        bubbleUserBubbleWaterGlass = bubbleUserBubbleWaterGlass,
                        bubbleAiBubbleLiquidGlass = bubbleAiBubbleLiquidGlass,
                        bubbleAiBubbleWaterGlass = bubbleAiBubbleWaterGlass,
                        isHidden = shouldHide,
                        isMultiSelectMode = isMultiSelectMode,
                        isSelected = selectedMessageIndices.contains(actualIndex),
                        onToggleSelection = { onToggleMessageSelection?.invoke(actualIndex) },
                        onToggleMultiSelectMode = onToggleMultiSelectMode,
                        messageIndex = actualIndex,
                        messageSlice = entry.slice,
                        bubbleUserImageStyle = bubbleUserImageStyle,
                        bubbleAiImageStyle = bubbleAiImageStyle,
                        bubbleUserRoundedCornersEnabled = bubbleUserRoundedCornersEnabled,
                        bubbleAiRoundedCornersEnabled = bubbleAiRoundedCornersEnabled,
                        bubbleUserContentPaddingLeft = bubbleUserContentPaddingLeft,
                        bubbleUserContentPaddingRight = bubbleUserContentPaddingRight,
                        bubbleAiContentPaddingLeft = bubbleAiContentPaddingLeft,
                        bubbleAiContentPaddingRight = bubbleAiContentPaddingRight,
                    )
                }
                if (entry.slice?.last != false) {
                    val next = timelineEntries.getOrNull(timelineIndex + 1)
                    val connected = next != null && waifuTimelineJoinsPrevious(chatHistory, entry, next, waifuEnabled)
                    Spacer(modifier = Modifier.height(if (connected) 2.dp else 8.dp))
                }

            }

            if (hasNewerDisplayHistory) {
                item(key = "newer-history") {
                    Text(
                        text = stringResource(id = R.string.load_newer_history),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!isLoadingDisplayWindow) {
                                        onLoadNewerDisplayWindow?.invoke()
                                    }
                                }
                                .padding(vertical = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            if (showLoadingIndicator) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                    ) {
                        if (showChatFloatingDotsAnimation) {
                            LoadingDotsIndicator(aiTextColor)
                        }
                    }
                }
            }

            item(key = "tail-padding") { Spacer(modifier = Modifier.height(16.dp)) }
        }

        ChatScrollNavigator(
            chatHistory = chatHistory,
            currentChatId = currentChatId,
            scrollState = scrollState,
            itemMessageIndices = itemMessageIndices,
            autoScrollToBottom = autoScrollToBottom,
            hasNewerDisplayHistory = hasNewerDisplayHistory,
            loadLocatorEntries = loadMessageLocatorEntries,
            onRequestLatestMessages = onShowLatestDisplayWindow,
            onAutoScrollToBottomChange = onAutoScrollToBottomChange,
            onToggleFavoriteMessage = onToggleFavoriteMessage,
            onJumpToMessageTimestamp = { targetTimestamp ->
                pendingJumpToMessageTimestamp = targetTimestamp
                val targetIndex = chatHistory.indexOfFirst { it.timestamp == targetTimestamp }
                if (targetIndex >= 0) {
                    val isActualLatestMessage =
                        targetIndex == messagesCount - 1 && !hasNewerDisplayHistory
                    onAutoScrollToBottomChange?.invoke(isActualLatestMessage)
                } else if (onRevealMessageForLocator != null) {
                    onAutoScrollToBottomChange?.invoke(false)
                    coroutineScope.launch {
                        val didReveal = onRevealMessageForLocator.invoke(targetTimestamp)
                        if (
                            !didReveal &&
                            pendingJumpToMessageTimestamp == targetTimestamp &&
                            chatHistory.none { it.timestamp == targetTimestamp }
                        ) {
                            pendingJumpToMessageTimestamp = null
                        }
                    }
                } else {
                    pendingJumpToMessageTimestamp = null
                }
            },
            onJumpToMessage = { targetIndex ->
                chatHistory.getOrNull(targetIndex)?.let { targetMessage ->
                    val isActualLatestMessage =
                        targetIndex == messagesCount - 1 && !hasNewerDisplayHistory
                    onAutoScrollToBottomChange?.invoke(isActualLatestMessage)
                    pendingJumpToMessageTimestamp = targetMessage.timestamp
                }
            },
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset(y = (-56).dp)
                    .padding(end = 10.dp),
        )
    }
}

/** 单个消息项组件 将消息渲染逻辑提取到单独的组件，减少重组范围 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    modifier: Modifier,
    messageSlice: ChatMessageSlice?,
    index: Int,
    currentChatId: String,
    message: ChatMessage,
    waifuEnabled: Boolean,
    waifuJoinedToPrevious: Boolean = false,
    isWaifuProcess: Boolean = false,
    enableDialogs: Boolean,
    userMessageColor: Color,
    aiMessageColor: Color,
    userTextColor: Color,
    aiTextColor: Color,
    systemMessageColor: Color,
    systemTextColor: Color,
    thinkingBackgroundColor: Color,
    thinkingTextColor: Color,
    onSelectMessageToEdit: ((Int, ChatMessage, String) -> Unit)?,
    onCopyMessage: ((ChatMessage) -> Unit)?,
    onDeleteMessage: ((Int) -> Unit)?,
    onDeleteCurrentMessageVariant: ((Int) -> Unit)?,
    onDeleteMessagesFrom: ((Int) -> Unit)?,
    onRollbackToMessage: ((Int) -> Unit)? = null, // 回滚到指定消息的回调
    onRegenerateMessage: ((Int) -> Unit)? = null,
    onSwitchMessageVariant: ((Int, Int) -> Unit)? = null,
    onSpeakMessage: ((ChatMessage) -> Unit)? = null, // 添加朗读回调
    onReplyToMessage: ((ChatMessage) -> Unit)? = null, // 添加回复回调
    onToggleFavoriteMessage: ((Long, Boolean) -> Unit)? = null,
    onCreateBranch: ((Long) -> Unit)? = null, // 添加创建分支回调
    onInsertSummary: ((ChatMessage) -> Unit)? = null, // 添加插入总结回调
    onTranslateMessage: ((Long, String) -> Unit)? = null,
    onMentionRoleFromAvatar: ((String) -> Unit)? = null, // 长按角色头像提及
    chatStyle: ChatStyle, // 新增参数
    showMessageTokenStats: Boolean = false,
    showMessageTimingStats: Boolean = false,
    showMessageTokenSpeed: Boolean = false,
    showMessageTimestamp: Boolean = false,
    cursorUserBubbleLiquidGlass: Boolean = false,
    cursorUserBubbleWaterGlass: Boolean = false,
    bubbleUserBubbleLiquidGlass: Boolean = false,
    bubbleUserBubbleWaterGlass: Boolean = false,
    bubbleAiBubbleLiquidGlass: Boolean = false,
    bubbleAiBubbleWaterGlass: Boolean = false,
    isHidden: Boolean = false, // 新增参数控制隐藏
    isMultiSelectMode: Boolean = false, // 是否处于多选模式
    isSelected: Boolean = false, // 是否被选中
    onToggleSelection: (() -> Unit)? = null, // 切换选中状态的回调
    onToggleMultiSelectMode: ((Int?) -> Unit)? = null, // 切换多选模式的回调，可传入要初始选中的消息索引
    messageIndex: Int, // 消息索引，用于进入多选时自动选中
    bubbleUserImageStyle: BubbleImageStyleConfig? = null,
    bubbleAiImageStyle: BubbleImageStyleConfig? = null,
    bubbleUserRoundedCornersEnabled: Boolean = true,
    bubbleAiRoundedCornersEnabled: Boolean = true,
    bubbleUserContentPaddingLeft: Float = 12f,
    bubbleUserContentPaddingRight: Float = 12f,
    bubbleAiContentPaddingLeft: Float = 12f,
    bubbleAiContentPaddingRight: Float = 12f,
) {
    var showContextMenu by remember { mutableStateOf(false) }
    var showMessageInfoDialog by remember { mutableStateOf(false) }
    var showHiddenUserMessageDialog by remember { mutableStateOf(false) }
    var showDeleteMessageConfirmDialog by remember { mutableStateOf(false) }
    var copyPreviewContent by remember { mutableStateOf<MessageCopyContent?>(null) }
    var toolPkgDialogRequest by remember(currentChatId, message.timestamp) {
        mutableStateOf<ChatMessageMenuDialogRequest?>(null)
    }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val messageInteractionSource = remember { MutableInteractionSource() }

    // 只有用户和AI的消息才能被操作
    val isActionable = message.sender == "user" || message.sender == "ai"
    val isHiddenUserMessage = isHiddenUserPlaceholder(message)
    val translatableText = remember(showContextMenu, message.content) {
        // 长按后才提取现有消息片段，避免原生翻译增加首屏和滚动时的正文处理。
        if (showContextMenu) cleanMessageContentForCopy(message.displaySections()) else ""
    }
    var pluginMenuItems by remember(currentChatId, message.timestamp) {
        mutableStateOf<List<ChatMessageMenuItemDefinition>>(emptyList())
    }

    fun buildPluginMenuItemParams(): ChatMessageMenuItemParams =
        ChatMessageMenuItemParams(
            context = context,
            chatId = currentChatId,
            messageIndex = messageIndex,
            message = message
        )

    // 多选态外观，1:1 对齐 Operit2 `_SelectableMessageFrame`（ChatArea.dart:1644-1682）:
    // 120ms AnimatedContainer；选中 primary@0.08 + primary 1.5dp 边框，未选 outlineVariant@0.45 + 1dp；
    // 圆角 12；左上角 6,6 一个 18dp 的 check_circle / radio_button_unchecked。
    val selectionColor by
        animateColorAsState(
            targetValue =
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                else Color.Transparent,
            animationSpec =
                tween(durationMillis = ChatUiTokens.DurationFast, easing = ChatUiTokens.EaseOutCubic),
            label = "msg-selection-fill",
        )
    val selectionBorderColor by
        animateColorAsState(
            targetValue =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            animationSpec =
                tween(durationMillis = ChatUiTokens.DurationFast, easing = ChatUiTokens.EaseOutCubic),
            label = "msg-selection-border",
        )
    val showSelectionFrame = isMultiSelectMode || isSelected
    val frameModifier =
        if (!showSelectionFrame) {
            Modifier
        } else {
            Modifier.drawBehind {
                val stroke = if (isSelected) 1.5.dp.toPx() else 1.dp.toPx()
                drawRoundRect(
                    color = selectionColor,
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
                drawRoundRect(
                    color = selectionBorderColor,
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = stroke),
                )
                // 左上角 6,6 的 18dp 勾选标（对齐 O2 check_circle / radio_button_unchecked）：
                // 选中 = primary 实心圆 + 白色对勾；未选中 = onSurfaceVariant@0.7 描边圆环。
                val badge = 18.dp.toPx()
                val inset = 6.dp.toPx()
                val center = Offset(inset + badge / 2f, inset + badge / 2f)
                if (isSelected) {
                    drawCircle(
                        color = MaterialTheme.colorScheme.primary,
                        radius = badge / 2f,
                        center = center,
                    )
                    val tick = Path().apply {
                        moveTo(center.x - badge * 0.22f, center.y + badge * 0.02f)
                        lineTo(center.x - badge * 0.05f, center.y + badge * 0.19f)
                        lineTo(center.x + badge * 0.23f, center.y - badge * 0.17f)
                    }
                    drawPath(
                        path = tick,
                        color = Color.White,
                        style = Stroke(width = badge * 0.12f, cap = StrokeCap.Round),
                    )
                } else {
                    drawCircle(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        radius = badge / 2f - 1.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }
    Box(
        modifier = modifier
            .alpha(if (isHidden) 0f else 1f)
            .then(frameModifier)
            .combinedClickable(
                interactionSource = messageInteractionSource,
                indication = null,
                onClick = {
                    if (isMultiSelectMode && isActionable) {
                        onToggleSelection?.invoke()
                    } else if (!isMultiSelectMode && enableDialogs && isHiddenUserMessage) {
                        showHiddenUserMessageDialog = true
                    }
                },
                onLongClick = { 
                    if (!isMultiSelectMode && isActionable) {
                        pluginMenuItems =
                            if (!isHiddenUserMessage) {
                                ChatMessageMenuItemRegistry.createMenuItems(
                                    buildPluginMenuItemParams()
                                )
                            } else {
                                emptyList()
                            }
                        showContextMenu = true
                    }
                },
            ),
    ) {
        CompositionLocalProvider(
            com.ai.assistance.operit.ui.common.a2ui.LocalA2uiOwner provides
                if (message.sender == "ai" && !message.isVariantPreview && currentChatId.isNotBlank()) {
                    com.ai.assistance.operit.ui.common.a2ui.A2uiOwner(
                        currentChatId, message.timestamp, message.selectedVariantIndex, message.content,
                    )
                } else null,
            // 消息继续按原身份懒加载，主题外壳在独立卡片两侧分别闭合。
            LocalThemeSurfaceFragments provides (LocalThemeSurfaceFragments.current +
                ("assistantMessage" to ThemeSurfaceFragment(messageSlice?.shellFirst != false, messageSlice?.shellLast != false))),
            LocalChatMessageSlice provides messageSlice,
            LocalMarkdownRenderFragment provides messageSlice?.fragment,
        ) {
        WaifuReplyAvatarRow(
            enabled = waifuEnabled && message.sender == "ai",
            message = message,
            joinedToPrevious = waifuJoinedToPrevious,
            processOnly = isWaifuProcess,
            onAvatarLongPress = onMentionRoleFromAvatar,
        ) {
        Column {
            if (isWaifuProcess || (waifuEnabled && message.sender == "ai" && messageSlice?.standaloneContent == true)) {
                WaifuUnframedMessage(message = message, textColor = aiTextColor, enableDialogs = enableDialogs, processMode = isWaifuProcess)
            } else when (chatStyle) {
                ChatStyle.CURSOR -> {
                    CursorStyleChatMessage(
                        message = message,
                        userMessageColor = userMessageColor,
                        userMessageLiquidGlassEnabled = cursorUserBubbleLiquidGlass,
                        userMessageWaterGlassEnabled = cursorUserBubbleWaterGlass,
                        aiMessageColor = aiMessageColor,
                        userTextColor = userTextColor,
                        aiTextColor = aiTextColor,
                        systemMessageColor = systemMessageColor,
                        systemTextColor = systemTextColor,
                        thinkingBackgroundColor = thinkingBackgroundColor,
                        thinkingTextColor = thinkingTextColor,
                        supportToolMarkup = true,
                        initialThinkingExpanded = false,
                        onDeleteMessage = onDeleteMessage,
                        index = index,
                        enableDialogs = enableDialogs,
                        onEditSummary = { summaryMessage ->
                            onSelectMessageToEdit?.invoke(index, summaryMessage, "summary")
                        }
                    )
                }
                ChatStyle.BUBBLE -> {
                    BubbleStyleChatMessage(
                        message = message,
                        userMessageColor = userMessageColor,
                        aiMessageColor = aiMessageColor,
                        forceShowAiAvatar = waifuEnabled,
                        userTextColor = userTextColor,
                        aiTextColor = aiTextColor,
                        systemMessageColor = systemMessageColor,
                        systemTextColor = systemTextColor,
                        userMessageLiquidGlassEnabled = bubbleUserBubbleLiquidGlass,
                        userMessageWaterGlassEnabled = bubbleUserBubbleWaterGlass,
                        aiMessageLiquidGlassEnabled = bubbleAiBubbleLiquidGlass,
                        aiMessageWaterGlassEnabled = bubbleAiBubbleWaterGlass,
                        userBubbleImageStyle = bubbleUserImageStyle,
                        aiBubbleImageStyle = bubbleAiImageStyle,
                        bubbleUserRoundedCornersEnabled = bubbleUserRoundedCornersEnabled,
                        bubbleAiRoundedCornersEnabled = bubbleAiRoundedCornersEnabled,
                        bubbleUserContentPaddingLeft = bubbleUserContentPaddingLeft,
                        bubbleUserContentPaddingRight = bubbleUserContentPaddingRight,
                        bubbleAiContentPaddingLeft = bubbleAiContentPaddingLeft,
                        bubbleAiContentPaddingRight = bubbleAiContentPaddingRight,
                        isHidden = isHidden,
                        onDeleteMessage = onDeleteMessage,
                        index = index,
                        enableDialogs = enableDialogs,
                        onRoleAvatarLongPress = onMentionRoleFromAvatar,
                        onEditSummary = { summaryMessage ->
                            onSelectMessageToEdit?.invoke(index, summaryMessage, "summary")
                        }
                    )
                }
            }

            if (message.sender == "ai" && LocalChatMessageSlice.current?.last != false &&
                (
                    message.variantCount > 1 ||
                        (showMessageTokenStats && hasDisplayableTokenStats(message)) ||
                        (showMessageTimingStats && hasDisplayableTimingStats(message)) ||
                        (showMessageTokenSpeed && hasDisplayableTokenSpeedStats(message)) ||
                        (showMessageTimestamp && hasDisplayableMessageTimestamp(message))
                )
            ) {
                MessageFooterBar(
                    message = message,
                    showMessageTokenStats = showMessageTokenStats,
                    showMessageTimingStats = showMessageTimingStats,
                    showMessageTokenSpeed = showMessageTokenSpeed,
                    showMessageTimestamp = showMessageTimestamp,
                    onSelectVariant = { targetVariantIndex ->
                        onSwitchMessageVariant?.invoke(index, targetVariantIndex)
                    },
                )
            }
        }
        }
        }

        DropdownMenu(
            shape = themeScriptShape("menu", RoundedCornerShape(6.dp)),
            containerColor = Color.Transparent,
            expanded = showContextMenu,
            onDismissRequest = { showContextMenu = false },
            modifier = Modifier
                .width(180.dp)
                .background(themeScriptFill("menu", MaterialTheme.colorScheme.surface), shape = themeScriptShape("menu", RoundedCornerShape(6.dp))).themeScriptDecoration("menu", drawFill = false, originalShape = RoundedCornerShape(6.dp)),
            properties = PopupProperties(
                focusable = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = true
            )
        ) {
            if (!isHiddenUserMessage) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(id = R.string.copy_message),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        copyPreviewContent = buildMessageCopyContent(message)
                        onCopyMessage?.invoke(message)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = stringResource(id = R.string.copy_message),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )

                // 朗读消息选项
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(R.string.read_message),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        onSpeakMessage?.invoke(message)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.read_message),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )
            }

            if (isActionable && !isHiddenUserMessage && pluginMenuItems.isNotEmpty()) {
                pluginMenuItems.forEach { pluginMenuItem ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                pluginMenuItem.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.5.sp
                            )
                        },
                        onClick = {
                            val clickParams = buildPluginMenuItemParams()
                            showContextMenu = false
                            coroutineScope.launch {
                                try {
                                    val result = pluginMenuItem.onClick(clickParams)
                                    val dialogRequest = result?.dialog
                                    if (dialogRequest != null && enableDialogs) {
                                        toolPkgDialogRequest = dialogRequest
                                    }
                                } catch (error: Exception) {
                                    AppLogger.e(
                                        "ChatArea",
                                        "chat message menu item failed: ${pluginMenuItem.id}",
                                        error
                                    )
                                    OKToast.error(
                                        context,
                                        context.getString(R.string.operation_failed),
                                        OKToast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        leadingIcon = {
                            Icon(
                                imageVector =
                                    MaterialIconNameResolver.resolveOrDefault(
                                        pluginMenuItem.icon,
                                        Icons.Default.Extension
                                    ),
                                contentDescription = pluginMenuItem.title,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.height(36.dp)
                    )
                }
            }

            // 根据消息发送者显示不同的操作
            if (message.sender == "user") {
                if (!isHiddenUserMessage) {
                    // 编辑并重发选项
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(id = R.string.edit_and_resend),
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.5.sp
                            )
                        },
                        onClick = {
                            onSelectMessageToEdit?.invoke(index, message, "user")
                            showContextMenu = false
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(id = R.string.edit_and_resend),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.height(36.dp)
                    )
                }
                // 回滚到此处
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(id = R.string.rollback_to_here),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        onRollbackToMessage?.invoke(index)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = stringResource(id = R.string.rollback_to_here),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )
            } else if (message.sender == "ai") {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(id = R.string.chat_regenerate_single),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        onRegenerateMessage?.invoke(index)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(id = R.string.chat_regenerate_single),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )
                // 修改记忆选项
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(id = R.string.modify_memory),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        onSelectMessageToEdit?.invoke(index, message, "ai")
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = stringResource(id = R.string.modify_memory),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )
            }

            if (message.sender == "ai" && message.variantCount > 1) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(id = R.string.chat_delete_single_variant),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp,
                        )
                    },
                    onClick = {
                        onDeleteCurrentMessageVariant?.invoke(index)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(id = R.string.chat_delete_single_variant),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier.height(36.dp),
                )
            }

            // 删除
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(id = R.string.delete),
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.5.sp
                    )
                },
                onClick = {
                    showContextMenu = false
                    showDeleteMessageConfirmDialog = true
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(id = R.string.delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.height(36.dp)
            )

            // 回复选项
            if (message.sender == "ai") {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(R.string.reply_message),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        onReplyToMessage?.invoke(message)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Reply,
                            contentDescription = stringResource(R.string.reply_message),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )
            }

            if (onTranslateMessage != null && isActionable && !isHiddenUserMessage && translatableText.isNotBlank()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(id = R.string.translate_message),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        onTranslateMessage?.invoke(message.timestamp, translatableText)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Translate,
                            contentDescription = stringResource(id = R.string.translate_message),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )
            }

            if (message.sender == "user" || message.sender == "ai") {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(id = R.string.insert_summary),
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.5.sp
                        )
                    },
                    onClick = {
                        onInsertSummary?.invoke(message)
                        showContextMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Summarize,
                            contentDescription = stringResource(id = R.string.insert_summary),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.height(36.dp)
                )
            }

            // 创建分支
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(id = R.string.create_branch),
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.5.sp
                    )
                },
                onClick = {
                    onCreateBranch?.invoke(message.timestamp)
                    showContextMenu = false
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.AccountTree,
                        contentDescription = stringResource(id = R.string.create_branch),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.height(36.dp)
            )

            // 信息
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(id = R.string.info),
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.5.sp
                    )
                },
                onClick = {
                    showContextMenu = false
                    showMessageInfoDialog = true
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = stringResource(id = R.string.info),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.height(36.dp)
            )

            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(id = R.string.multi_select),
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.5.sp
                    )
                },
                onClick = {
                    onToggleMultiSelectMode?.invoke(messageIndex) // 传入消息索引
                    showContextMenu = false
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = stringResource(id = R.string.multi_select),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.height(36.dp)
            )
        }

        if (enableDialogs && isHiddenUserMessage && showHiddenUserMessageDialog) {
            AlertDialog(
                onDismissRequest = { showHiddenUserMessageDialog = false },
                title = { Text(text = stringResource(R.string.chat_hidden_user_message_badge)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showHiddenUserMessageDialog = false }) {
                        Text(text = stringResource(R.string.floating_close))
                    }
                },
            )
        }

        if (showMessageInfoDialog) {
            MessageInfoDialog(
                message = message,
                onDismiss = { showMessageInfoDialog = false }
            )
        }

        if (showDeleteMessageConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteMessageConfirmDialog = false },
                title = { Text(text = stringResource(R.string.confirm_delete)) },
                text = { Text(text = stringResource(R.string.chat_delete_message_confirm_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onDeleteMessage?.invoke(index)
                            showDeleteMessageConfirmDialog = false
                        }
                    ) {
                        Text(text = stringResource(R.string.confirm_delete_action))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteMessageConfirmDialog = false }) {
                        Text(text = stringResource(R.string.cancel))
                    }
                },
            )
        }

        copyPreviewContent?.let { previewContent ->
            MessageCopyPreviewBottomSheet(
                content = previewContent,
                clipboardScope = coroutineScope,
                surfaceId = if (message.sender == "user") "userMessage" else "assistantMessage",
                onDismiss = { copyPreviewContent = null }
            )
        }

        toolPkgDialogRequest?.let { dialogRequest ->
            ToolPkgComposeDslDialogHost(
                request = dialogRequest,
                onDismiss = { toolPkgDialogRequest = null }
            )
        }
    }
}

private enum class MessageCopyMode {
    PLAIN_TEXT,
    MARKDOWN_SOURCE,
    XML_SOURCE,
}

private const val COPY_PREVIEW_SHEET_HEIGHT_FRACTION = 0.7f

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MessageCopyPreviewBottomSheet(
    content: MessageCopyContent,
    clipboardScope: CoroutineScope,
    surfaceId: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val messageTextStroke = themeTextStroke(surfaceId)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val sheetMaxHeight =
        remember(screenHeightDp) {
            (screenHeightDp * COPY_PREVIEW_SHEET_HEIGHT_FRACTION).coerceIn(200.dp, 720.dp)
        }
    var copyMode by remember(content) { mutableStateOf(MessageCopyMode.PLAIN_TEXT) }
    val previewStates = rememberSaveableStateHolder()
    var plainText by remember(content.markdownSource) { mutableStateOf<String?>(null) }
    LaunchedEffect(content.markdownSource, context) {
        plainText =
            withContext(Dispatchers.Default) {
                markdownToPlainTextForCopy(content.markdownSource) { formulas ->
                    LatexMathMlConverter.convertAll(context, formulas)
                }
            }
    }
    val displayedText = when (copyMode) {
        MessageCopyMode.PLAIN_TEXT -> plainText.orEmpty()
        MessageCopyMode.MARKDOWN_SOURCE -> content.markdownSource
        MessageCopyMode.XML_SOURCE -> content.xmlSource
    }
    val copyButtonText = stringResource(R.string.copy_all)

    // 原生面板持有填色和轮廓，避免外层裁剪截断位移后的正文与操作按钮。
    ModalBottomSheet(
        shape = themeScriptShape("sheet", androidx.compose.material3.BottomSheetDefaults.ExpandedShape),
        containerColor = themeScriptFill("sheet", androidx.compose.material3.BottomSheetDefaults.ContainerColor),
        contentColor = themeScriptContentColor("sheet", MaterialTheme.colorScheme.onSurface),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sheetMaxHeight)
                // 装饰在面板内部绘制，随原生容器一起移动，不占用屏幕顶部区域。
                .themeScriptDecoration("sheet", drawFill = false, originalShape = androidx.compose.material3.BottomSheetDefaults.ExpandedShape)
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            Text(
                text = stringResource(id = R.string.copy_message),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                FilterChip(
                    selected = copyMode == MessageCopyMode.PLAIN_TEXT,
                    onClick = { copyMode = MessageCopyMode.PLAIN_TEXT },
                    label = { Text(stringResource(R.string.plain_text)) }
                )
                FilterChip(
                    selected = copyMode == MessageCopyMode.MARKDOWN_SOURCE,
                    onClick = { copyMode = MessageCopyMode.MARKDOWN_SOURCE },
                    label = { Text(stringResource(R.string.markdown_source)) }
                )
                FilterChip(
                    selected = copyMode == MessageCopyMode.XML_SOURCE,
                    onClick = { copyMode = MessageCopyMode.XML_SOURCE },
                    label = { Text(stringResource(R.string.xml_source)) }
                )
            }
            if (copyMode == MessageCopyMode.PLAIN_TEXT && plainText == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .padding(bottom = 12.dp)
                ) {
                    CircularProgressIndicator()
                }
            } else {
                // 每种文本格式保留各自的选区与位置，切换后返回不串用其他格式的状态。
                previewStates.SaveableStateProvider(copyMode.name) {
                    MessageCopyTextField(
                        text = displayedText,
                        textStroke = messageTextStroke,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    enabled = copyMode != MessageCopyMode.PLAIN_TEXT || plainText != null,
                    onClick = {
                        clipboardScope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("plain text", displayedText)))
                            OKToast.success(
                                context,
                                context.getString(R.string.message_copied_to_clipboard),
                                OKToast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(text = copyButtonText)
                }
            }
        }
    }
}

@Composable
internal fun MessageFooterBar(
    message: ChatMessage,
    showMessageTokenStats: Boolean,
    showMessageTimingStats: Boolean,
    showMessageTokenSpeed: Boolean,
    showMessageTimestamp: Boolean,
    onSelectVariant: (Int) -> Unit,
) {
    val hasPrevious = message.selectedVariantIndex > 0
    val hasNext = message.selectedVariantIndex < message.variantCount - 1
    val statsTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)

    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, end = 12.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // 时间紧接本条消息正文，明确标记生成时间，避免误读为下一条消息的信息。
        if (showMessageTimestamp && hasDisplayableMessageTimestamp(message)) {
            val completedAtText = remember(message.completedAt) {
                formatMessageCompletionTime(message.completedAt)
            }
            Text(
                text = stringResource(R.string.chat_generated_at, completedAtText),
                modifier = Modifier.align(Alignment.Start),
                style = themeScriptTextStyle("status", MaterialTheme.typography.labelSmall),
                color = statsTextColor,
             textStroke = themeTextStroke("status"))
        }

        if (message.variantCount > 1) {
            Row(modifier = Modifier.themeScriptDecoration("status"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.chat_previous_variant),
                    tint =
                        if (hasPrevious) {
                            themeScriptContentColor("status", MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            themeScriptContentColor("status", MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.35f)
                        },
                    modifier =
                        Modifier
                            .size(16.dp)
                            .clickable(enabled = hasPrevious) {
                                onSelectVariant(message.selectedVariantIndex - 1)
                            },
                )
                Text(
                    text =
                        stringResource(
                            R.string.chat_message_variant_counter,
                            message.selectedVariantIndex + 1,
                            message.variantCount,
                        ),
                    style = themeScriptTextStyle("status", MaterialTheme.typography.labelSmall),
                    color = themeScriptContentColor("status", MaterialTheme.colorScheme.onSurfaceVariant),
                 textStroke = themeTextStroke("status"))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.chat_next_variant),
                    tint =
                        if (hasNext) {
                            themeScriptContentColor("status", MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            themeScriptContentColor("status", MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.35f)
                        },
                    modifier =
                        Modifier
                            .size(16.dp)
                            .clickable(enabled = hasNext) {
                                onSelectVariant(message.selectedVariantIndex + 1)
                            },
                )
            }
        }

        MessageGenerationDetails(
            message = message,
            showMessageTokenStats = showMessageTokenStats,
            showMessageTimingStats = showMessageTimingStats,
            showMessageTokenSpeed = showMessageTokenSpeed,
        )


    }
}

@Composable
private fun LoadingDotsIndicator(textColor: Color) {
    val infiniteTransition = rememberInfiniteTransition()

    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val jumpHeight = -5f
        val animationDelay = 160

        (0..2).forEach { index ->
            val offsetY by
            infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = jumpHeight,
                animationSpec =
                infiniteRepeatable(
                    animation =
                    keyframes {
                        durationMillis = 600
                        0f at 0
                        jumpHeight * 0.4f at 100
                        jumpHeight * 0.8f at 200
                        jumpHeight at 300
                        jumpHeight * 0.8f at 400
                        jumpHeight * 0.4f at 500
                        0f at 600
                    },
                    repeatMode = RepeatMode.Restart,
                    initialStartOffset = StartOffset(index * animationDelay),
                ),
                label = "",
            )

            Box(
                modifier =
                Modifier
                    .size(6.dp)
                    .offset(y = offsetY.dp)
                    .background(
                        color = textColor.copy(alpha = 0.6f),
                        shape = CircleShape,
                    ),
            )
        }
    }
}
