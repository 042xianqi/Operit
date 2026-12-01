# 验证记录

修改分支为 feat/code-runner-unified-entry，基线是 dev 的 40fff666a。最终改动集中在原插件、回归目录与本主题文档，宿主 Kotlin 源码和测试均与 PR 基线一致。

## 已完成静态检查

- TypeScript 5.9.3 按现有 examples tsconfig 生成两份提交用 JavaScript，生成时无语法诊断
- 示例与 Android assets 中的 code_runner.js 逐字节相同，两份 JavaScript 与回归文件均通过 node --check 语法检查
- 修改文件通过 UTF-8 严格解码与 git diff --check
- 核对 METADATA 和 exports 都只包含 run、install_node_packages、install_python_packages，插件内无旧工具名、旧参数解析或自检入口
- 核对相对 PR 基线的 Kotlin 差异为空，宿主隐藏标记及专用测试已撤回

TypeScript 生成用于更新提交用发布文件，不是完整项目编译、类型检查或测试通过证明。语法检查不执行产品逻辑。

## 回归代码

ci/test/code_runner.test.cjs 现有 31 个测试声明，相对 PR 基线的 20 个增加 11 个。全部运行用例均通过统一 run 入口，保留既有源码保真、并发文件隔离、stdin EOF、持久依赖、独立产物、写入失败、无效目录、清理失败、超时和部分输出回归。

统一入口用例覆盖三个公开导出、宿主注入字段、按语言帮助不启动终端、旧参数与错误配置在执行前拒绝、JavaScript 默认 Node 和显式 sandbox、数组参数保真、全部终端语言分派、默认 flags 与显式空数组、Rust -r 产物路径。重复的导出超时用例已合并，旧字符串 flags 与竖线参数解析的兼容断言已替换。

本地没有运行上述测试、语言示例、Gradle 编译、Debug APK 构建或仪器测试。远端构建与 Android Tests 在追加提交推送后重新发起，确认启动后停止查询进度。首版提交 02f998be0 的工作流结果不能代表本次删除版。

实现与回归迁移 [DONE]。编译和回归结果、设备效果及实际模型描述 token 数仍待对应验证，未登记为通过或实测值。

## 宿主语言字段回归

宿主执行脚本时会注入 `__operit_package_lang`。回归用例携带该字段调用 `run` 的帮助和 Python 执行，以及两个依赖安装入口。用例通过模拟终端核对命令和返回结果，并检查帮助模式的终端调用数为零。

语言元数据由顶层参数的宿主字段列表识别。无关的顶层字段与传入 `config` 的宿主语言字段由无效请求用例覆盖。
