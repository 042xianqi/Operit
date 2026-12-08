package com.ai.assistance.operit.ui.theme.script

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility

internal const val ComposerMenuStartScale = 0.01f

/** 按钮、面板缩放与内联可见性共用实际转场，不能按某一段动效的时长放行。 */
@Stable
internal class ComposerMenuMotion(
    val transition: Transition<Boolean>,
    private val state: MutableTransitionState<Boolean>,
    private val requested: State<() -> Boolean>,
    val buttonProgress: State<Float>,
    val panelScale: State<Float>,
) {
    val anchorInScreen = mutableStateOf(Offset.Unspecified)
    val expanded: Boolean get() = state.targetState
    val mounted: Boolean get() = expanded || state.currentState || !state.isIdle
    // 状态请求先于下一帧重组；同一帧的第二次点击也必须被拦下。
    val isSettled: Boolean get() = state.isIdle && expanded == requested.value()
    val isInteractive: Boolean get() = expanded && isSettled
}

@Composable
internal fun rememberComposerMenuMotion(
    expanded: Boolean,
    initiallyExpanded: Boolean = false,
    readRequested: () -> Boolean = { expanded },
): ComposerMenuMotion {
    val state = remember { MutableTransitionState(initiallyExpanded) }
    state.targetState = expanded
    val transition = rememberTransition(state, label = "composerMenu")
    val buttonProgress = transition.animateFloat(transitionSpec = { tween(170) }, label = "button") {
        if (it) 1f else 0f
    }
    val panelScale = transition.animateFloat(
        transitionSpec = { if (targetState) spring(dampingRatio = 0.60f, stiffness = 600f) else tween(150) },
        label = "panelScale",
    ) { if (it) 1f else ComposerMenuStartScale }
    val requested = rememberUpdatedState(readRequested)
    return remember(transition, state, buttonProgress, panelScale) {
        ComposerMenuMotion(transition, state, requested, buttonProgress, panelScale)
    }
}

/** 浮层遮罩要继续挡住底下的输入区，但过渡中的菜单项不应响应第二次触摸。 */
internal fun Modifier.composerMenuInputGate(motion: ComposerMenuMotion): Modifier =
    pointerInput(motion) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!motion.isInteractive) event.changes.forEach { it.consume() }
            }
        }
    }.onPreviewKeyEvent { !motion.isInteractive }
        .then(if (motion.isInteractive) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() })
