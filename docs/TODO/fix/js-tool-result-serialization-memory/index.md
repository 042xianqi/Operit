---
repo: https://github.com/3316891527/Operit
branch: fix/js-tool-result-serialization-memory
---
# 降低异步 JavaScript 工具结果的回传峰值

工具已执行完成后，`JsonToStringWriter` 的字符数组扩容仍可能把进程推过 Java 堆上限。已报告的 7,250,448 字节是一次缓冲分配请求，不等于结果大小，也不能定位此前占用堆的对象。

普通和流式异步工具调用按现有 JSON 结构交付结果，但不再在 Java 堆构造完整结果字符串和完整参数字符串。同步调用仍返回同样的 JSON 文本，ToolPkg 字符串回调和图片回调协议不改。

- [分块编码并传入 QuickJS](01-stream-async-tool-results.md)
- [核对协议和内存边界](02-verify-result-compatibility.md)
