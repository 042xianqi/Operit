package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.interactions

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Collections

/**
 * 消息按下保护，对齐 Operit2 `MessagePressShield`
 * （`ui/common/interactions/MessagePressShield.dart`）。
 *
 * 解决什么问题（O2 源码语义）：
 * 长消息内部有可点击元素（链接、图片、SVG、代码块）时，
 * 用户想滚动却容易误触发点击。做法是：**指针按下时先"屏蔽"，滚动判定后撤销屏蔽**，
 * 这样滚动不被点击吃掉，点击也不会被滚动吞掉。
 *
 * O2 原实现用 `Set<int> _shieldedPointers` + InheritedWidget。
 * Compose 里用稳定的可变集合 + CompositionLocal 提供，语义等价。
 */
class MessagePressShieldController {
    private val shieldedPointers: MutableSet<Int> =
        Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())

    fun shieldPointer(pointerId: Int) {
        shieldedPointers.add(pointerId)
    }

    fun unshieldPointer(pointerId: Int) {
        shieldedPointers.remove(pointerId)
    }

    fun isPointerShielded(pointerId: Int): Boolean = shieldedPointers.contains(pointerId)

    fun clear() = shieldedPointers.clear()
}

val LocalMessagePressShield = staticCompositionLocalOf<MessagePressShieldController?> { null }

/**
 * 嵌套滚动链，对齐 Operit2 `ChainedScrollController`
 * （`ui/common/interactions/ChainedScrollController.dart`）。
 *
 * 问题：消息里嵌了横向滚动（代码块、表格）时，手指在横滑区域上下滑动，
 * 外层 LazyColumn 不动，手感很差。
 * 做法：内层滚动到边缘后，把剩余的滚动量交给外层。
 */
object ChainedScroll {
    /**
     * 内层是否已经消费掉本次滚动。
     *
     * @param inner 内层可滚动状态
     * @param delta 滚动增量（正数表示向下/向右）
     * @return true 表示内层已消费，外层不应再处理
     */
    fun innerConsumes(inner: ScrollableState?, delta: Float): Boolean {
        if (inner == null) return false
        if (delta > 0f) {
            // 向下/右滚动：内层还能继续滚就让它吃
            return inner.canScrollForward
        }
        if (delta < 0f) {
            return inner.canScrollBackward
        }
        return false
    }
}

/**
 * 抽屉手势排除区域，对齐 Operit2 `DrawerGestureExclusion`
 * （`ui/common/interactions/DrawerGestureExclusion.dart`）。
 *
 * 问题：消息区左右滑动时容易误触发侧滑抽屉。
 * 做法：在消息区声明"不要在这里起抽屉手势"。
 */
object DrawerGestureExclusion {
    /** 消息内容区需要排除抽屉手势的最小宽度占比（O2 在内容区整段排除）。 */
    const val EXCLUDE_CONTENT_EDGE_DP = 24f
}