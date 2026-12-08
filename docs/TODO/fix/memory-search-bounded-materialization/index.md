---
repo: https://github.com/3316891527/Operit
branch: fix/memory-search-bounded-materialization
---
# 降低本地记忆搜索的实体加载峰值

自动保存记忆生成分析时，会先搜索已有记忆。无目录的搜索进入 `MemoryRepository.runSearchMemoriesWithDebug`，在任何筛选和评分之前调用 ObjectBox `Box.getAll()`，将全文记录一次性加载进 Java 堆。已有崩溃栈指向此处。失败的 4,112 字节不是整次扫描的成本，也无法据此确定原有堆占用来源。

本次只降低记忆搜索内部的实体读取峰值。不限制现有搜索条数，不改变记忆数据的公开接口、索引迁移、自动保存触发策略或搜索评分标准。

- [限制搜索阶段的实体驻留](01-bound-search-entity-reads.md)
- [核对召回、顺序和验证边界](02-verify-search-semantics.md)
