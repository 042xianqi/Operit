---
repo: https://github.com/3316891527/Operit
branch: fix/quickjs-jni-unicode
---

# QuickJS 诊断跨 JNI 的 Unicode 处理

主题工作室停笔后会编译 JavaScript 草稿。编辑中的块注释未闭合时，QuickJS 会返回语法错误。诊断的源码预览按字节截断，截到多字节字符中间时会生成不完整的字符串。Android Debug 版的 JNI 检查会在接收该字符串时终止进程。

- 按完整字符边界截断有字节预算的预览，保留诊断中的源码及行号
- 在 QuickJS 与 JNI 之间按长度转换 UTF-8 和 Java UTF-16，覆盖源码、诊断和宿主调用的字符串
- 覆盖注释编辑、中文与表情预览、求值和宿主调用的文字传递

OpenJDK 17 和 Android 16 ARM64 的独立 ART 进程均开启 `-Xcheck:jni`，各通过 8 项主题诊断回归。主题工作室的界面验收待包含修复的 Debug APK。

[DONE]
