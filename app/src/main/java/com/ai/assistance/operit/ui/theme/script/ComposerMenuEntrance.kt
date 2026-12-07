package com.ai.assistance.operit.ui.theme.script

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen

private const val ComposerMenuStartScale = 0.01f

/** 面板按原尺寸布局，缩放层以宿主按钮为原点。 */
@Composable
internal fun ComposerMenuEntrance(
    anchorInScreen: State<Offset>,
    expanded: Boolean = true,
    content: @Composable () -> Unit,
) {
    val panelInScreen = remember { mutableStateOf(Offset.Unspecified) }
    val scale = remember { Animatable(ComposerMenuStartScale) }
    LaunchedEffect(expanded) {
        if (expanded) {
            scale.animateTo(1f, spring(dampingRatio = 0.60f, stiffness = 600f))
        } else {
            scale.animateTo(ComposerMenuStartScale, tween(durationMillis = 150))
        }
    }
    Layout(
        modifier = Modifier.onGloballyPositioned { panelInScreen.value = it.positionOnScreen() },
        content = content,
    ) { measurables, constraints ->
        val panel = measurables.single().measure(constraints)
        layout(panel.width, panel.height) {
            // 读取未缩放的外层坐标，动画中的面板位置不会反向改变原点。
            panel.placeWithLayer(0, 0) {
                val zoom = scale.value
                scaleX = zoom
                scaleY = zoom
                alpha = ((zoom - ComposerMenuStartScale) / 0.56f).coerceIn(0f, 1f)
                transformOrigin = composerMenuTransformOrigin(anchorInScreen.value, panelInScreen.value, size.width, size.height)
            }
        }
    }
}

internal fun composerMenuTransformOrigin(
    anchorInScreen: Offset,
    panelInScreen: Offset,
    panelWidth: Float,
    panelHeight: Float,
): TransformOrigin {
    if (!anchorInScreen.isSpecified || !panelInScreen.isSpecified || panelWidth <= 0f || panelHeight <= 0f) {
        return TransformOrigin(0.5f, 1f)
    }
    val anchorInPanel = anchorInScreen - panelInScreen
    // 主题偏移可把按钮留在面板外，保留范围外的原点也能从真实按钮处开始。
    return TransformOrigin(anchorInPanel.x / panelWidth, anchorInPanel.y / panelHeight)
}
