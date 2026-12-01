---
fork: https://github.com/3316891527/Operit
branch: fix/character-card-numeric-preferences
status: reviewing
---

# 角色卡模型索引偏好类型修复

## 问题与证据

运行报告显示 CharacterCardManager.getCharacterCardFromPreferences 在读取 chatModelIndex 时抛出 Long cannot be cast to Integer。该字段使用 intPreferencesKey，当前创建、更新与导入角色卡均写入 Int；截图说明存储中存在同名 Long 值，但尚不能据此确定最初由哪次操作写入。原始快照的资源路径重写会保留数值类型，没有发现它将 Int 改成 Long。

## 已实现 [DONE]

- 在现有 CharacterCardManager.kt 中将 character_cards 偏好版本从 1 升至 2，接入版本 1 到 2 的迁移
- 通过 asMap 检查原始存储值，仅转换 character_card_ 开头、_chat_model_index 结尾的 Long 字段
- 在 Int 范围内无损转换，不重置角色卡、绑定或时间戳；保留读取时对负数索引的既有处理
- 超出 Int 范围时明确拒绝迁移，先完成全部范围检查再写入，避免溢出截断或部分改写
- 回归放在现有 data/preferences 测试目录，6 个用例覆盖截图中的类型异常、混合卡片、边界、幂等和无关字段保留

## 验证与交付

首版 `36c8648fa` 的 CI 在 `:app:compileDebugKotlin` 报错。DataStore 偏好键的 `to` 会构造 `Preferences.Pair`。迁移收集阶段改为显式构造 `kotlin.Pair`，供写回阶段解构。

4 个修改文件通过 UTF-8 严格解码、git diff --check 与本地文档链接检查，两个 Kotlin 文件通过 PSI 语法解析。本地没有运行 Kotlin 类型检查、6 个回归用例或应用构建；语法检查不能证明编译或测试通过。

改动提交独立分支和目标 dev 的 PR，交付时发起 assembleDebug 与 Android Tests，确认启动后停止查询。远端编译、回归结果与新版本真机效果仍待验证。手机上的实际配置和应用安装未修改。
