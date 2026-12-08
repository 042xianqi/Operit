---
repo: https://github.com/3316891527/Operit
branch: fix/plugin-activity-write-batching
---

# 合并插件使用记录的偏好写入

ToolPkg 执行入口会记录父插件的最近使用时间。每次调用都提交 `plugin_activity` 偏好更新时，Android 在已有写入未完成的情况下可能为下一次提交复制整个偏好表。装有大量插件的环境在密集调用期间会产生额外分配。

- 首条使用事件开启 2 秒提交窗口。同一插件只保留窗口内的最新时间，窗口到期在后台用一次 `SharedPreferences.Editor.apply()` 提交。
- 最近使用排序读取实时内存快照。安装和卸载即时提交原有偏好键，卸载同时移除待提交的使用记录。
- 进程在批次提交前突然终止时，当前批次中尚未提交的使用时间可能丢失。

原始反馈在 `SharedPreferencesImpl.writeToFile` 中分配 32 字节失败。堆栈定位到系统偏好写盘，进程堆占用来源仍待确认。插件使用记录在多个 ToolPkg 执行入口更新，安装 200 多个插件且频繁使用时值得减少提交次数。[Android 偏好写入实现](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-15.0.0_r1/core/java/android/app/SharedPreferencesImpl.java#L529)

## 验证

- JDK 17、Kotlin 2.2.21、协程 1.10.2 与 96 MiB JVM 堆，`PluginActivityStoreTest` 的 5 项测试通过。
- 模拟 220 个已安装插件，其中 55 个插件共记录 5,500 次使用。10 秒虚拟时间内提交 5 批，每批包含 55 个最新时间。测试同时覆盖批次到期前读取、重建存储、过期时间戳、卸载、重装和更新安装时间。
- 模拟结果统计 `apply()` 调用次数。真实 Android 磁盘写入次数和反馈设备的堆占用待在设备上测量。
