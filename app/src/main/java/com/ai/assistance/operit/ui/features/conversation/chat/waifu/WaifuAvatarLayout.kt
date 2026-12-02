package com.ai.assistance.operit.ui.features.conversation.chat.waifu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.constrainHeight

/** 有头像的回复为头像完整占位；过程与无头像续行只使用正文高度。 */
@Composable
internal fun WaifuAvatarLayout(
    avatarSize: Dp,
    showAvatar: Boolean,
    avatar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(avatarSize + 8.dp))
                Box(Modifier.weight(1f)) { content() }
            }
            if (showAvatar) Box { avatar() }
        },
    ) { measurables, constraints ->
        val body = measurables.first().measure(constraints.copy(minHeight = 0))
        val avatar = measurables.getOrNull(1)?.measure(Constraints.fixed(avatarSize.roundToPx(), avatarSize.roundToPx()))
        val avatarTop = 2.dp.roundToPx()
        // 小表情可能只有几像素高，列表必须计入头像底边，避免下一条消息覆盖头像。
        val occupiedHeight = maxOf(body.height, avatar?.let { avatarTop + it.height } ?: 0)
        layout(body.width, constraints.constrainHeight(occupiedHeight)) {
            body.placeRelative(0, 0)
            avatar?.placeRelative(0, avatarTop)
        }
    }
}