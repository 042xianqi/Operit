# Responses 请求转换和 ToolPkg IPC 的 JSON 分配

第三方报告的截图记录了 512 MiB 的 Java 堆上限和 `JSONTokener` 分配失败。报告端的版本和首个应用栈帧待补充。源码中有两处可独立减少的临时分配。

- OpenAI Responses、Codex 和 DeepSeek Responses 共享 `util/json/JsonTreeCopy.kt` 的 JSON 容器复制函数。对象和数组独立分配，字符串等标量在原树和副本之间复用。缓存键仍以原消息计算，字段映射在请求副本上完成。
- ToolPkg IPC 的字符串结果只解码一次。同一个值用于检查顶层失败状态和包装成功结果。空或缺失的失败消息、非字符串返回和解析错误沿用原有处理。

## 验证

在 Linux 上独立编译实际适配器和协议源码，使用 OpenJDK 17、Kotlin 2.0.21 和 JUnit 4.13.2。仓库的 `org.json:json:20240303` 与 Android 派生 `android-json` 各通过 27 项定向测试，覆盖媒体输入、工具参数、思考项、原请求隔离，以及 IPC 的字符串、原生值、空消息和解析错误。两套库分别核对了 16 组转换输出和 14 组 IPC 结果。

本地 JVM 上使用 68,247 字节的请求和 33,818 字节的 IPC 返回样本，记录 Android 派生 JSON 实现下 64 次调用的线程累计分配。基线为 `65015314e`。

| 路径 | 基线字节 | 修改后字节 |
| --- | ---: | ---: |
| OpenAI Responses 请求转换 | 65,328,784 | 9,054,208 |
| DeepSeek Responses 请求转换 | 65,327,616 | 9,054,208 |
| ToolPkg IPC 返回包装 | 41,952,256 | 27,981,824 |

完整应用构建由 Android CI 验证。全链路堆峰值由 Android 设备另行验证，原报告的现场归因仍需应用栈帧和版本信息。

[DONE]
