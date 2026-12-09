package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 聊天界面的视觉 token，数值全部来自 Operit2 源码实测统计（非估算）。
 *
 * 实测依据（o2_src/apps/flutter/app/lib/ui/features/chat）：
 * - 字号：11.5×22、11×22、12×21、10×18、10.5×13、9.5×7、12.5×6、13×5、14×4
 *   → O2 大量使用 0.5 步长，Kong 原先是整数 scale，这是"精致感"差距的主要来源
 * - 间距 EdgeInsets：all(12)×17、vertical:4×15、bottom:6×11、all(24)×10、
 *   all(8)×8、horizontal:12×7、bottom:4×6、top:2×6
 * - 圆角 BorderRadius：8×27、10×26、12×23、999×22、6×16、4×16、5×10、9×7、18×7
 * - 动画：200ms×13、180×12、160×8、120×8、240×7、220×5；曲线 easeOutCubic×45（绝对主力）
 * - 颜色 colorScheme：onSurfaceVariant×179、primary×141、onSurface×74、
 *   outlineVariant×63、error×39、surfaceContainerHighest×33、surface×28
 */
internal object ChatUiTokens {

    // ---------------------------------------------------------------- 字号（0.5 步长）
    val FontMicro = 9.5.sp          // 极小辅助信息
    val FontCaption = 10.sp         // 说明文字
    val FontCaptionHalf = 10.5.sp   // 说明文字（半号）
    val FontSmall = 11.sp           // 次要正文
    val FontSmallHalf = 11.5.sp     // 次要正文（半号，O2 用得最多）
    val FontBody = 12.sp            // 正文小
    val FontBodyHalf = 12.5.sp      // 正文小（半号）
    val FontBodyLarge = 13.sp       // 正文（Kong 原主用值）
    val FontSubtitle = 14.sp        // 小标题
    val FontTitle = 16.sp           // 标题
    val FontTitleLarge = 21.sp      // 大标题
    val FontDisplay = 26.sp         // 展示级

    // ---------------------------------------------------------------- 间距（4/6/12/24 体系）
    val SpaceHair = 2.dp            // only(top:2)
    val SpaceTiny = 4.dp            // vertical:4 / bottom:4
    val SpaceXS = 6.dp              // bottom:6 / horizontal:6
    val SpaceS = 8.dp               // all(8)
    val SpaceM = 12.dp              // all(12) / horizontal:12（O2 最高频）
    val SpaceL = 16.dp
    val SpaceXL = 20.dp
    val SpaceXXL = 24.dp            // all(24)

    // ---------------------------------------------------------------- 圆角（9 档）
    val RadiusXS = 2.dp             // 光标/极小元素
    val RadiusS = 4.dp
    val RadiusSPlus = 5.dp
    val RadiusM = 6.dp
    val RadiusMPlus = 8.dp          // O2 最高频
    val RadiusMLarge = 9.dp
    val RadiusL = 10.dp
    val RadiusLPlus = 12.dp
    val RadiusXL = 18.dp
    val RadiusPill = 999.dp         // 胶囊

    // 预构造的 Shape（避免每次重组新建对象）
    val ShapeXS = RoundedCornerShape(RadiusXS)
    val ShapeS = RoundedCornerShape(RadiusS)
    val ShapeSPlus = RoundedCornerShape(RadiusSPlus)
    val ShapeM = RoundedCornerShape(RadiusM)
    val ShapeMPlus = RoundedCornerShape(RadiusMPlus)
    val ShapeMLarge = RoundedCornerShape(RadiusMLarge)
    val ShapeL = RoundedCornerShape(RadiusL)
    val ShapeLPlus = RoundedCornerShape(RadiusLPlus)
    val ShapeXL = RoundedCornerShape(RadiusXL)
    val ShapePill = RoundedCornerShape(RadiusPill)

    // ---------------------------------------------------------------- SVG
    /** O2 SvgTagRenderer: ConstrainedBox(maxHeight: 360)。 */
    val SvgMaxHeight = 360.dp

    // ---------------------------------------------------------------- 目录列表
    /** O2 DirectoryListingDisplay: ConstrainedBox(maxHeight: 240)。 */
    val DirectoryListMaxHeight = 240.dp

    // ---------------------------------------------------------------- 活动行度量
    // 来自 Operit2 ChatActivityRowStyle.dart（实测原文）
    val ActivityIconSize = 16.dp
    val ActivityIconGap = 8.dp
    val ActivityContentInset: Dp = ActivityIconSize + ActivityIconGap
    val ActivityHeaderPaddingVertical = 5.dp

    // ---------------------------------------------------------------- 动效
    /** Operit2 easeOutCubic ≈ Cubic(0.215, 0.61, 0.355, 1)。 */
    val EaseOutCubic: Easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

    const val DurationFast = 120   // O2: 120ms×8
    const val DurationBase = 160   // O2: 160ms×8
    const val DurationEmphasis = 180 // O2: 180ms×12
    const val DurationStandard = 200 // O2: 200ms×13（最高频）
    const val DurationDisclosure = 220 // O2: 220ms×5，ChatActivityDisclosure 专用
    const val DurationMedium = 240 // O2: 240ms×7
    const val DurationSlow = 300

    /** 展开/收起动画（对齐 ChatActivityDisclosure：220ms + easeOutCubic）。 */
    fun <T> disclosureSpec() = tween<T>(durationMillis = DurationDisclosure, easing = EaseOutCubic)

    /** 标准过渡。 */
    fun <T> standardSpec() = tween<T>(durationMillis = DurationStandard, easing = EaseOutCubic)

    /** 快速反馈。 */
    fun <T> fastSpec() = tween<T>(durationMillis = DurationFast, easing = EaseOutCubic)

    // ---------------------------------------------------------------- 光标
    val StreamingCursorWidth = 7.dp
    val StreamingCursorHeight = 16.dp
    val StreamingCursorRadius = 2.dp
    const val StreamingCursorAlpha = 0.85f
    const val StreamingCursorBlinkMs = 900

    // ---------------------------------------------------------------- 文字透明度层级
    /** 次要文字（O2 用 textColor.copy(alpha=0.7f) 的频率极高）。 */
    const val AlphaSecondary = 0.7f
    /** 更弱的提示文字。 */
    const val AlphaTertiary = 0.6f
    /** 分隔线。 */
    const val AlphaDivider = 0.5f
}