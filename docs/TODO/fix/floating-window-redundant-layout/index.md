---
repo: https://github.com/3316891527/Operit
branch: fix/floating-window-redundant-layout
---

# 悬浮聊天窗口的几何更新去重

悬浮聊天的移动和缩放会更新窗口参数。拖动贴边后继续向外，或缩放后像素宽高与原值一致，仍会向 WindowManager 提交相同的参数。

本次只减少相同几何值的提交，保留窗口状态同步和真实变化的即时提交。不调整系统布局、语言配置、输入法焦点或窗口模式切换。崩溃堆栈未标识窗口，此项不作为 Java 堆耗尽的根因修复。

- [按最终像素几何判定是否提交](01-skip-unchanged-geometry.md)
