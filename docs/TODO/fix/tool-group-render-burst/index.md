---
repo: https://github.com/3316891527/Operit
branch: fix/tool-group-render-burst
---
# 减少聊天工具组批量挂载时的主线程工作

应用看门狗在 2026-12-08 23:29:54 与 23:29:56 抓到主线程分别在 Markdown `StaticLayout` 构建和工具组子项首现状态的 Compose 写入。它是应用级采样，不是 Java OOM 或系统 ANR 的证明。

- [去除工具组中不必要的首现状态更新](01-bound-tool-group-startup-work.md)
