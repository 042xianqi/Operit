package com.ai.assistance.operit.ui.theme.script

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.*
import androidx.compose.ui.UiComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.ai.assistance.operit.data.theme.script.ThemeScriptSurface
import com.ai.assistance.operit.data.theme.script.forState
import java.util.Locale

/** 一个部件只生成一组原生动画值，正文、容器、边框与装饰共用同一份结果。 */
internal val LocalThemeAnimatedSurfaces = compositionLocalOf<Map<String, ThemeScriptSurface>> { emptyMap() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@UiComposable
internal fun ThemeSurfaceVisualScope(id: String, content: @Composable @UiComposable () -> Unit) {
    val inherited = LocalThemeAnimatedSurfaces.current
    val base = if (id in inherited) null else baseThemeSurface(id)
    // 声明变化只重置动画，不重建内容；原生编辑器必须保留焦点、输入连接和选区。
    val resolved = if (base == null) null else key(base) {
        val state = LocalThemeSurfaceStates.current[id] ?: "default"
        animatedThemeSurface(id, base, state)
    }
    val ripple = base?.ripple
    val configuration = if (ripple == null) LocalRippleConfiguration.current else remember(ripple) {
        if (ripple.enabled) RippleConfiguration(color = ripple.color?.let(::themeColor) ?: Color.Unspecified) else null
    }
    CompositionLocalProvider(
        LocalThemeAnimatedSurfaces provides (if (resolved == null) inherited else inherited + (id to resolved)),
        LocalRippleConfiguration provides configuration,
        content = content,
    )
}

@Composable
private fun animatedThemeSurface(id: String, base: ThemeScriptSurface, state: String): ThemeScriptSurface {
    val duration = base.transition?.durationMillis ?: return base.forState(state)
    val transition = updateTransition(state, label = "theme.$id")
    val opacity by transition.animateFloat(transitionSpec = { tween(duration) }, label = "opacity") { base.forState(it).opacity }
    val width by transition.animateFloat(transitionSpec = { tween(duration) }, label = "strokeWidth") { base.forState(it).strokeWidth }
    val fill = transition.surfaceColor(base.fillColor, duration, "fillColor") { base.forState(it).fillColor }
    val content = transition.surfaceColor(base.contentColor, duration, "contentColor") { base.forState(it).contentColor }
    val stroke = transition.surfaceColor(base.strokeColor, duration, "strokeColor") { base.forState(it).strokeColor }
    return base.forState(state).copy(opacity = opacity, strokeWidth = width, fillColor = fill, contentColor = content, strokeColor = stroke)
}

/** 只有明确声明的颜色参与插值；继承的原生颜色和渐变不被虚构为某个起始色。 */
@Composable
private fun Transition<String>.surfaceColor(base: String?, duration: Int, label: String, value: (String) -> String?): String? {
    if (base == null) return value(targetState)
    val color by animateColor(transitionSpec = { tween(duration) }, label = label) { state -> themeColor(requireNotNull(value(state))) }
    return String.format(Locale.ROOT, "#%08X", color.toArgb())
}
