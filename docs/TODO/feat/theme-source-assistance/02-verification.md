# 验证记录

本地仅执行静态检查，未执行 Gradle、CMake、JVM 或设备测试。

已完成的静态核对：

- `git diff --check`：通过
- `node tools/theme_authoring.mjs --check`：19 个资料文件、89 处 Markdown 链接、8 个 JSON 代码块、JS 语法、starter 对齐和 Kotlin/TypeScript 目标集合通过
- 41 个工作室相关 Kotlin 文件中的 566 处字符串引用均可在默认资源目录找到；19 个新增源码辅助字符串的中英文占位符对齐且没有同名重复
- Node V8 仅解析实际前后缀组合的 JS 包装语法，通过；没有执行模块或 `render`，不代表 QuickJS 用例通过

新增用例清单：

| 类别 | 数量 | 关注范围 | 本地执行 |
| --- | --- | --- | --- |
| JVM | 13 | UTF-16、行列、路径、严格语法、模式、渐变、补全区间、真实素材与目录 | 未执行 |
| QuickJS Android | 5 | 只编译、真实行号、模块与 render 报错、输出字段路径、编译产物释放 | 未执行 |
| Compose Android | 3 | 错误跳转与未同步稿、补全撤销重做、能力查询 | 未执行 |

远端要求：

```text
Debug 构建：assembleDebug
JVM：:quickjs:testDebugUnitTest :app:testDebugUnitTest
Android 编译：:app:compileDebugAndroidTestKotlin :app:compileDebugAndroidTestJavaWithJavac
设备测试包：:app:assembleDebug :app:assembleDebugAndroidTest
PR Candidate checks：QuickJS 模块变更触发完整 Android 构建范围
```

远端工作流在上传当前提交后发起，只确认启动，不轮询完成进度。CI 的 Android 测试步骤编译测试源码并可打包 APK，不自动运行设备用例。实际设备执行、输入法、选区和显示效果记录在[源码专项验收](../../../doc-src/feature-protocol/theme_source_acceptance.md)。