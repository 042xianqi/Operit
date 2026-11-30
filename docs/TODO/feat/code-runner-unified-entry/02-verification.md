# 验证记录

修改分支为 feat/code-runner-unified-entry，基线是 dev 的 40fff666a。所有改动都在原插件、包模型、提示词生成、回归目录与本主题文档中；没有新增生产 Kotlin 类，没有修改当前安装应用或已有聊天。

## 已完成静态检查

- TypeScript 5.9.3 按现有 examples tsconfig 生成两份提交用 JavaScript，生成时无语法诊断
- 示例与 Android assets 中的 code_runner.js 逐字节相同，JavaScript 源码及回归文件通过 node --check
- 5 个 Kotlin 文件通过现有 PSI 语法解析，未运行 Kotlin 类型检查或 Android 编译
- 修改文件通过 UTF-8 严格解码与 git diff --check
- 16 个旧运行入口都标记为 hidden_from_prompt，保持完整包清单与原 exports；模型目录展示 run、install_node_packages、install_python_packages

TypeScript 生成只用于更新提交用发布文件，不是完整项目编译或测试通过证明；PSI 和 node --check 也不执行产品逻辑。

## 回归代码

ci/test/code_runner.test.cjs 从 20 个测试声明扩展为 32 个，新增 12 个。新用例覆盖宿主注入字段、按语言帮助不启动终端、错误字段与来源组合在执行前拒绝、JavaScript 默认 Node 和显式 sandbox、代码及文件的参数保真、Shell 特殊字符不被当作语句、全部终端语言分派、空数组清除默认 flags、旧字符串选项兼容、Rust -r 产物路径及超时部分输出。

新增 PackageToolPromptVisibilityTest 的 3 个方法，覆盖旧元数据默认可见、隐藏标记序列化保真、状态选择后提示词与完整执行列表分离。在既有 ToolPermissionCatalogTest 追加 1 个方法，验证隐藏兼容入口仍可单独设置权限。

本地没有运行上述测试、语言示例、Gradle 编译、Debug APK 构建或仪器测试。按已有协作流程创建 PR 后发起 assembleDebug 与 Android Tests，确认它们针对新提交启动后停止查询；远端测试结果与设备安装效果仍待验证。

实现和静态审查 [DONE]。回归通过状态、编译结果和实际模型描述 token 数没有在此登记为通过或实测值。