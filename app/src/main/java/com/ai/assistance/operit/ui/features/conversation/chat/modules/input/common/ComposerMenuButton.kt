package com.ai.assistance.operit.ui.features.conversation.chat.modules.input.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ai.assistance.operit.R
import com.ai.assistance.operit.ui.theme.script.ThemeScriptActionButton
import com.ai.assistance.operit.ui.theme.script.ThemeScriptIcon

internal enum class ComposerMenu { Attachment, Settings }

@Composable
internal fun ComposerMenuButton(
    menu: ComposerMenu,
    expanded: Boolean,
    anchorInScreen: MutableState<Offset>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    classic: Boolean = false,
) {
    val attachment = menu == ComposerMenu.Attachment
    val actionId = if (attachment) "composer.attachment" else "composer.settings"
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = 170),
        label = "composerMenuButton",
    )
    val closedColor = if (classic) colors.surfaceVariant else Color.Transparent
    val openColor = if (classic) lerp(closedColor, colors.primary, 0.18f) else colors.primary.copy(alpha = 0.14f)
    val outline = if (progress > 0f) {
        BorderStroke(
            1.dp,
            Brush.linearGradient(
                colors = listOf(
                    colors.primary.copy(alpha = 0.64f * progress),
                    colors.primary.copy(alpha = 0.25f * progress),
                ),
            ),
        )
    } else {
        null
    }
    val description = when {
        expanded -> R.string.close
        attachment -> R.string.add_attachment
        else -> R.string.settings_options
    }
    val iconSize = when {
        classic -> 18.dp
        attachment -> 24.dp
        else -> 20.dp
    }

    // 外层间距留在按钮之外，让动画锚点落在实际按钮中心。
    Box(modifier) {
        ThemeScriptActionButton(
            actionId = actionId,
            modifier = Modifier
                .size(if (attachment) 36.dp else 34.dp)
                .onGloballyPositioned { coordinates ->
                    anchorInScreen.value = coordinates.localToScreen(
                        Offset(coordinates.size.width / 2f, coordinates.size.height / 2f),
                    )
                }
                .semantics { selected = expanded },
            onClick = {
                if (!expanded) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            },
            selected = expanded,
            color = lerp(closedColor, openColor, progress),
            border = outline,
        ) {
            ThemeScriptIcon(
                id = actionId,
                imageVector = if (attachment) Icons.Default.Add else Icons.Outlined.Tune,
                contentDescription = stringResource(description),
                tint = lerp(colors.onSurfaceVariant, colors.primary, progress),
                modifier = Modifier.size(iconSize).then(
                    if (attachment) Modifier.graphicsLayer { rotationZ = 45f * progress } else Modifier,
                ),
            )
        }
    }
}
