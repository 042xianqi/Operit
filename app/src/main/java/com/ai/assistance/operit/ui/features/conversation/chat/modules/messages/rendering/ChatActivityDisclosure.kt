package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 思考/工具区的展开收起动效，1:1 对齐 Operit2 `ChatActivityDisclosure`
 * （`ChatActivityDisclosure.dart`，32 行）：
 *
 * ```dart
 * static const duration = Duration(milliseconds: 220);
 * static const curve = Curves.easeOutCubic;
 * // SizeTransition(sizeFactor: animation, axisAlignment: -1) + FadeTransition
 * ```
 *
 * 要点：**进场和退场用同一套 220ms / easeOutCubic，且尺寸与透明度同步动画**，
 * 不是直接显示/隐藏，所以展开收起不会"啪"地跳变。
 */
@Composable
internal fun ChatActivityDisclosure(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            expandVertically(
                animationSpec = tween(ChatUiTokens.DurationDisclosure, easing = ChatUiTokens.EaseOutCubic),
                // axisAlignment = -1 对应 O2 的锚定头部边缘
                expandFrom = androidx.compose.ui.Alignment.Top,
            ) +
                fadeIn(
                    animationSpec = tween(ChatUiTokens.DurationDisclosure, easing = ChatUiTokens.EaseOutCubic)
                ),
        exit =
            shrinkVertically(
                animationSpec = tween(ChatUiTokens.DurationDisclosure, easing = ChatUiTokens.EaseOutCubic),
                shrinkTowards = androidx.compose.ui.Alignment.Top,
            ) +
                fadeOut(
                    animationSpec = tween(ChatUiTokens.DurationDisclosure, easing = ChatUiTokens.EaseOutCubic)
                ),
    ) {
        content()
    }
}

/**
 * 思考/工具活动行的统一度量，对齐 Operit2 `ChatActivityRowStyle`
 * （`ChatActivityRowStyle.dart`，16 行原文）：
 *
 * ```dart
 * static const double iconSize = 16;
 * static const double iconGap = 8;
 * static const double contentInset = iconSize + iconGap;   // = 24
 * static const EdgeInsets headerPadding = EdgeInsets.symmetric(vertical: 5);
 * static TextStyle textStyle(context) =>
 *     Theme.of(context).textTheme.bodySmall!.copyWith(fontWeight: FontWeight.w400);
 * ```
 */
internal object ChatActivityRowStyle {
    val iconSize = ChatUiTokens.ActivityIconSize        // 16dp
    val iconGap = ChatUiTokens.ActivityIconGap          // 8dp
    val contentInset = ChatUiTokens.ActivityContentInset // 24dp
    val headerPaddingVertical = ChatUiTokens.ActivityHeaderPaddingVertical // 5dp
}

/** 用统一度量包裹活动行内容（左缩进 = iconSize + iconGap）。 */
@Composable
internal fun ActivityRowContent(
    modifier: Modifier = Modifier,
    showInset: Boolean = true,
    content: @Composable () -> Unit,
) {
    val startInset = if (showInset) ChatActivityRowStyle.contentInset else 0.dp
    Column(
        modifier =
            modifier.padding(
                start = startInset,
                top = ChatActivityRowStyle.headerPaddingVertical,
                bottom = ChatActivityRowStyle.headerPaddingVertical,
            )
    ) {
        content()
    }
}