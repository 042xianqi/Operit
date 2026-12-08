---
repo: https://github.com/3316891527/Operit
branch: fix/chat-history-write-memory
---

# 长工具回复写入聊天历史的堆分配

一份崩溃报告在 512 MiB Java 堆接近上限时记录了约 9 MiB 的分配失败。调用栈经过 `ChatHistoryManager.updateMessage`、`MessageEntity.fromChatMessage` 和工具结果的 JSON 字符转义，故障发生在长回复定稿写入历史时。

## 改动

- 更新普通消息时只取主键、顺序和旧片段为空的状态。更新候选回答时按会话、消息时间和候选序号取主键。
- 片段快照逐段与正文比对。多片段 JSON 分别编码后按实际长度拼接，读回正文也按片段长度拼接。
- 完整工具结果的原始标签已保存相同正文时，数据库只保留其中一份文本。读取时按原始标签的索引范围恢复片段正文。旧数组和旧版封装沿用同一解码入口，CSV 与 Parcel 使用通用编码入口。

## 验证

- Linux OpenJDK 17 和 Kotlin 2.2.21 定向运行 `MessageSectionStorageTest`、`ToolResultMarkupTest`、`ToolTimingPersistenceTest`、`ChatHistoryCsvTest` 与 `MemoryMessageProjectionTest`，共 40 项。SQLite 3.45.1 运行源代码中的两条更新投影查询，共 10 个用例。
- 两组合成消息各包含 70 个约 64,000 字符的工具结果，分别采用含转义的 ASCII 文本和含 emoji 的中文文本。以 `43e97e844` 为基线，从定稿快照到生成数据库实体的单次 JVM 线程分配分别由约 258 MiB 降至 85 MiB、由约 237 MiB 降至 86 MiB。普通消息及候选读回后正文一致，搜索文本的摘要一致。
- 同一组回放将 JVM 堆限制为 192 MiB 时，基线在候选的 JSON 字符数组扩容处耗尽堆，修复版完成普通消息及候选的读写回放。
- `ChatHistoryWriteRoomTest` 在 Android Room 中经由 `ChatHistoryManager.updateMessage` 重复覆盖长旧记录和已选候选，检查行标识、顺序、候选选中状态和逐字读回。完整 Android 构建、Room 编译及设备回归待执行。

- [不扩容地写入数据库片段数组](02-encode-section-array-without-growing-buffer.md)
