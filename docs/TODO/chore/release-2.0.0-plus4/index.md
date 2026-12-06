---
repo: https://github.com/3316891527/Operit
branch: ci/release-2.0.0-plus4
version: 2.0.0+4
versionCode: 92
---

# 2.0.0+4 发行准备

本次从已公开的 `2.0.0+3` 升级至 `2.0.0+4`，内部版本号从 91 升至 92。候选提交 `ed06631fa` 集成 #318–#320 和 #322–#326，包含原生语法高亮、自动记忆、插件悬浮窗、模型设置和内存优化。

组合候选的 Debug 构建和 Android Tests 均已通过。独立 `1.1.0` 悬浮窗自测包已收到手机端可用反馈。宿主脚本重放时，向现有窗口传入 `revision=1` 后渲染状态仍为 `revision=0`，作为状态更新的定向复验点。[Debug 构建](https://github.com/3316891527/Operit/actions/runs/47645037707) · [Android Tests](https://github.com/3316891527/Operit/actions/runs/47645037494)

发行准备先通过 PR 合入 `dev`，再同步至 `main`。发行工作流读取 `main` 上的版本配置和发布说明，使用 `:app:verifyCiPreviewRelease` 构建，并以 `v2.0.0+3` 为增量基线。通过签名检查、回归、仪器测试编译和补丁还原校验后，在发行仓库公开 APK、补丁和摘要。[发布流程](../../../../ci/distribution/updates/README.md) · [用户更新说明](../../../../ci/distribution/updates/releases/2.0.0+4.md)
