---
repo: https://github.com/3316891527/Operit
branch: ci/release-2.0.0-plus5
version: 2.0.0+5
versionCode: 93
---

# 2.0.0+5 发行准备

- [x] 固定 `dev` 基线及 #329–#345 的头提交，保留 #321 的分支和开放状态，核验候选不含其独有提交或等效补丁。
- [x] 在隔离工作树处理组合冲突，重点保证 QuickJS 异步分块回传、流式背压、引擎存活检查和 Unicode 诊断均保留。
- [x] 更新 Android 版本和仓内发布说明，登记本轮 17 个已合入后可清理的来源分支。
- [ ] 由组合候选的构建及 JVM 回归检查验证集成；未做的真机测试不能记为通过。
- [ ] 经 PR 合入 `dev`，再同步至 `main`。只在 `main` 派发签名发行，以上版 `v2.0.0+4` 为增量基线；发布验证成功后才允许清理来源分支。

[发布流程](../../../../ci/distribution/updates/README.md) · [用户更新说明](../../../../ci/distribution/updates/releases/2.0.0+5.md)
