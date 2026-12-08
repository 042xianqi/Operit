package com.ai.assistance.operit.services.floating

import android.view.WindowManager

// 只处理移动和尺寸调整；焦点、输入法及窗口模式仍按原路径提交。
internal inline fun WindowManager.LayoutParams.updateFloatingWindowGeometry(
    configure: (WindowManager.LayoutParams) -> Unit,
    submit: () -> Unit,
) {
    val previousX = x
    val previousY = y
    val previousWidth = width
    val previousHeight = height

    // 先完成限位、像素换算和状态同步，再判断最终值是否需要提交。
    configure(this)
    if (x != previousX || y != previousY || width != previousWidth || height != previousHeight) {
        submit()
    }
}
