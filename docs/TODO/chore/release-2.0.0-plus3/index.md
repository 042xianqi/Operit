---
repo: https://github.com/3316891527/Operit
branch: ci/release-2.0.0-plus3
version: 2.0.0+3
versionCode: 91
---

# 2.0.0+3 发行准备

本次从已公开的 `2.0.0+2` 升级到 `2.0.0+3`，内部版本号从 90 升到 91。纳入 #311–#315，包含聊天恢复、共享编辑器、主题输入、时间预设和包创作技能修复。

沿用验收分支 `d24b97e99` 的组合和五个来源提交。验收分支的 [Debug 构建](https://github.com/3316891527/Operit/actions/runs/47171860952)与 [Android Tests](https://github.com/3316891527/Operit/actions/runs/47171860195)已通过。包创作技能的手机验证见[安装记录](../../fix/skill-install-range-download/02-verification.md)。

发行准备通过 PR 合入 `dev`，再通过同步 PR 合入 `main`。核对两个分支的文件树和来源提交后，从 `main` 派发 Build，使用 `:app:verifyCiPreviewRelease` 和 `v2.0.0+2` 增量基线。工作流负责发行签名、JVM 回归、设备测试编译及增量还原校验，并公开 APK、补丁和摘要。

用户可见说明见 [2.0.0+3 更新说明](../../../../ci/distribution/updates/releases/2.0.0+3.md)。
