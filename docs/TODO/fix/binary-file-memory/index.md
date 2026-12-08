---
repo: https://github.com/3316891527/Operit
branch: fix/binary-file-memory
---

# 降低二进制文件读取的峰值堆占用

在 512 MiB Java 堆接近上限时，约 1.30 MiB 文件触发了 `read_file_binary` 中的 Base64 数组分配失败。工作区多个调用方还把内联结果解码回字节数组，增加了读写同一文件的堆占用。

1. 为 Android、SAF、本地 Linux 和 SSH 后端提供可关闭的文件流。公开 `readBinary()` 保持现有字段和编码格式，按文件大小及剩余堆空间返回超限错误。
2. 预览、分享、Web 文件响应、变更记录及备份使用文件流。备份保留基于 SHA-256 的对象路径、内容和清单格式。
3. 覆盖超限、长度未知、取消、流关闭及备份兼容性的回归，并记录构建与设备验证状态。

## 验证记录

- Kotlin 2.2.21 与 OpenJDK 17，`BinaryFileIoTest` 在 `-Xmx24m` 下通过 7 项。覆盖超限、长度变化、取消、固定缓冲复制与 Base64 格式。
- 本地 Linux 2 项与 JSch 0.1.55 回环 SFTP 3 项通过。覆盖字节读写、路径校验和失败后释放通道。
- 复用实际备份和 Web 源码的 5 项宿主测试通过。备份覆盖旧平铺对象、目标缺失、SHA-256 校验和暂存清理。Web 通过回环 HTTP 测试定长和分块响应、关闭响应体、Eruda 注入及 HTML 超限。宿主夹具使用文件系统适配器和 JVM socket。
- 完整 Android 构建、JVM 套件和设备测试 APK 由 GitHub Actions 构建。实际设备上的 Android 路径、SAF 与工作区回归待使用构建产物验证。本地 Ubuntu 缺少完整 Android SDK。

## 交付

- 终端流式接口由 `modules/terminal` 固定至 `3313f47c0cd338396428bf5f8dab1ea509b8d8c8`，该提交已从公开远端按 SHA 浅拉取验证。[终端 PR #5](https://github.com/3316891527/OperitTerminalCore/pull/5)
- 应用分支 `fix/binary-file-memory` 的 PR 目标为 `dev`，通过 `assembleDebug` 和 Android Tests 验证。[应用 PR](https://github.com/3316891527/Operit/pulls?q=is%3Apr+head%3Afix%2Fbinary-file-memory)
