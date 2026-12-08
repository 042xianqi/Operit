---
repo: https://github.com/3316891527/Operit
branch: fix/log-writer-backpressure
---

# 文件日志 OOM 与队列积压

## 现场与上游对照

Kong 反馈的 Java 堆上限为 512 MiB，GC 后剩余空间不足 1%。日志线程在 `AppLogger.writeToFileSync()` 的 `StringBuilder.toString()` 申请 136 字节时抛出 OOM。

[上游 #1457](https://github.com/AAswordman/Operit/issues/1457) 报告同一条文件日志异常外溢路径：堆已接近耗尽，`FileWriter` 创建编码缓冲区时抛出 OOM，只有 `IOException` 的捕获范围使错误到达进程异常处理器。可确认异常边界缺陷一致；这不能证明日志队列是两个现场中最初耗尽内存的对象。

[PR #1458](https://github.com/AAswordman/Operit/pull/1458) 的固定提交 `4d1649905fb353596a20a4f67105c772c02feff6` 在主日志写盘处捕获 OOM，关闭文件日志，并在插件日志入口检查该开关。其缺口是：主日志格式化仍在捕获范围外；主日志成功但插件日志写盘 OOM 时仍会外溢；旧队列未清空，排队记录仍引用完整原文和异常对象。上游说明未完成编译验证。

[PR #1511](https://github.com/AAswordman/Operit/pull/1511) 的固定提交 `cdc8fd104b015a4aaad51f16ba5568d2447d073f` 关联 [#1437](https://github.com/AAswordman/Operit/issues/1437)，处理磁盘日志文件增长。它按 8 MiB 轮转并保留两份备份，不限制内存队列，也不捕获本次 OOM。删除和重命名结果未检查，原有导出入口只读取当前文件；这些行为需要单独评估。

## 实现范围

沿用 #1458 的进程内停写思路，独立实现覆盖文本准备、任务提交、主文件和插件镜像写入的 OOM 边界。OOM 后立即清除待写队列，本进程不再接收文件日志，开关切换和跨日期不解除该状态。下一进程继续按原有当日写入策略初始化。

队列最多保留 64 条记录。入队前将标签限制为 512 字符、消息限制为 12,000 字符、异常文本限制为 24,000 字符，异步任务不持有原始 `Throwable`。以每字符两字节估计，排队文本有约 4.46 MiB 的上界，另有对象头和至多一条正在处理的记录。队列满时丢弃新记录，不阻塞业务线程或在业务线程写盘。

保留公开日志 API、文件路径、导出格式与开关语义。磁盘文件轮转不在本次范围内。本次只处理日志链路的资源边界，不宣称解决全部 Java 堆耗尽来源。

## 验证

使用受控线程和故障注入检查限长、队列饱和、格式化/线程启动/写盘 OOM、清空积压及停写后拒绝新记录。继续运行当日写入策略回归，并由 CI 编译完整 Android 应用。


本地 Ubuntu / OpenJDK 17、Kotlin 2.2.21、JUnit 4.13.2 下运行 `FileLogWriterTest`、`ThrowableTextFormatterTest`、`DailyLogWritePolicyTest`，20 项通过。用例覆盖并发格式化跨越停写时刻、入队后的异常文本快照和诊断格式化兼容。OOM 使用故障注入，未实际耗尽设备内存。

完整 Android 编译、设备文件系统写入和第三方原始场景待 CI 与真机验证。本地没有完整 Android 工具链。

[DONE]
