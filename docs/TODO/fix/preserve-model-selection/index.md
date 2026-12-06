---
repo: https://github.com/3316891527/Operit
branch: fix/preserve-model-selection
---

# 刷新模型列表后保留所选模型

聊天入口和角色卡固定绑定此前保存了模型在供应商配置里的索引。重新拉取列表后取消部分模型或调整顺序，同一索引可能指向另一款模型。Codex 普通版和 Fast 变体具有不同的完整模型 ID，使用 Fast 变体发送请求时会写入 `service_tier=priority`。

功能绑定和角色卡现在保存供应商配置 ID 与完整模型 ID。模型仍在列表中时，选择器用模型 ID 算出新的高亮位置，聊天服务用创建实例时读取的配置解析该 ID。重新生成与角色卡绑定的自动续写也保留模型 ID。

功能绑定偏好从版本 1 迁移到 2，角色卡偏好从版本 2 迁移到 3。保存或导入模型列表前先完成旧绑定的迁移，用写入前的列表解析索引。模型确实缺失时沿用现有索引规则，并保留已保存的模型 ID 供下次匹配。旧配置及角色卡备份可以继续按索引读取，导出的角色卡索引对应当前列表顺序。

## 验证

本地使用 Ubuntu / OpenJDK 17、Kotlin 2.2.21、DataStore 1.0.0、JUnit 4.13.2，运行 `FunctionModelSelectionTest`、`CharacterCardPreferenceMigrationTest` 、`ModelConfigSummariesFlowTest` 和 `MultiServiceManagerConfigRefreshTest`，30 项通过。检查索引迁移、更新列表前的迁移顺序、角色卡绑定和普通版、Fast 请求参数，测试使用替身隔离 Android 环境与外部服务。

两条服务回归检查全局和固定绑定实际传给服务工厂的模型。Debug 构建和 Android Tests 用于验证完整集成。设备上升级旧版本并刷新模型列表的验收仍待执行。

[DONE]
