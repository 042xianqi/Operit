package com.ai.assistance.operit.ui.common.displays

import android.view.Choreographer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.ai.assistance.operit.ui.theme.script.text.ThemeText as Text

/**
 * FPS计数器组件，用于测量和显示当前应用的帧率
 */
@Composable
fun FpsCounter(
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (!enabled) return

    val publishedFps = remember { mutableIntStateOf(0) }
    LifecycleStartEffect(Unit) {
        val choreographer = Choreographer.getInstance()
        val sampler = FpsFrameSampler()
        var active = true
        val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                // 停止时可能已有回调进入当前帧的队列，阻止它重新注册。
                if (!active) return
                sampler.recordFrame(frameTimeNanos)?.let { publishedFps.intValue = it }
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(frameCallback)
        onStopOrDispose {
            active = false
            choreographer.removeFrameCallback(frameCallback)
        }
    }

    val fps = publishedFps.intValue
    val fpsColor = when {
        fps >= 55 -> Color(0xFF4CAF50)
        fps >= 30 -> Color(0xFFFF9800)
        else -> Color(0xFFE53935)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x88000000))
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .alpha(0.8f)
    ) {
        Text(
            text = "$fps FPS",
            color = fpsColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
} 