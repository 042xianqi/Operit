# 统一入口实现

## 调用方式

统一运行工具是 `code_runner:run`。直接运行代码时不需要填写 action 或 config：

```json
{"lang":"python","code":"print('hello')"}
```

运行已有文件时，用 file_path 代替 code；终端语言使用 Linux 路径，sandbox 使用现有文件读取接口。两种来源不能同时提供。

```json
{"lang":"python","file_path":"/tmp/example.py","config":{"flags":["-u"],"args":["with space","","a|b"]}}
```

`{"action":"help"}` 返回支持的语言和配置；`{"action":"help","lang":"python"}` 返回指定语言说明。帮助不会启动终端、初始化依赖或执行代码。

详情页会提交所有输入框。四个文本字段的空字符串等同省略，空配置经宿主转换为 `null` 后也等同省略。非空文本按原文处理，`config.args` 和 `config.flags` 内的空字符串仍是一个参数。

config 可省略，仅接受以下字段：

- flags：解释器或编译器的字符串参数数组，逐项引用；省略使用原默认值，空数组明确清除默认选项
- args：传给脚本或二进制的字符串参数数组，保留空串、空格、引号、竖线和字面命令替换文本
- runtime：仅 JavaScript 支持 node 或 sandbox，默认 node；sandbox 不接受非空 flags 或 args

Python、Ruby、Node 的 flags 传给解释器；Go、Rust、C、C++ 的 flags 传给编译步骤。Rust 默认 --release，显式空 flags 为 debug；--release 和 -r 均选择 release 产物。该单文件运行器不支持 Rust 自定义 target、profile 或输出目录，此类选项在启动前拒绝。

Python 和 Node 的依赖安装继续使用独立工具 install_python_packages、install_node_packages，安装参数不变。依赖不会由 run 隐式安装。

## 执行与错误

各语言的执行函数作为插件私有实现保留。终端命令经隐藏执行器进入子 Shell，使用独立临时源码和产物目录；Python 虚拟环境和 Node 工作区保持持久。包内 JavaScript 继续通过原脚本引擎执行。

未知语言、action、配置字段、非字符串参数数组及错误的来源组合在执行前报错。代码、路径、flags、args 不接受 NUL。数组配置不拆分竖线，也不作为 Shell 语句拼接执行。宿主注入的界面语言及其他六个包运行字段仍允许传入，未知的 __operit_ 字段继续报错。

## 旧接口迁移

METADATA 和 exports 仅保留 run、install_node_packages、install_python_packages。旧的 16 个运行工具以及 main 自检入口已移除。工作流需要把逐语言调用改为 run，并通过 lang 指定语言、code 或 file_path 指定来源；不提供旧名适配。

旧 script 改为 code；node_flags、python_flags、ruby_flags、build_flags、cargo_flags、compile_flags 改为 config.flags 数组；Python script_args 改为 config.args 数组。数组的每一项是一个完整参数，空字符串与竖线本身不会再被丢弃或拆分。

本次描述精简直接由插件工具清单实现。首版 PR 引入的 hidden_from_prompt、promptTools、宿主目录过滤与专用 Kotlin 回归已撤回，最终 PR 不修改宿主 Kotlin 源码或测试。

源码继续位于 plugins/examples/code_runner.ts，两份发布脚本仍位于 plugins/examples/code_runner.js、app/src/main/assets/packages/code_runner.js。Node 回归维护既有 ci/test/code_runner.test.cjs。

实现、接口清理与回归迁移已完成 [DONE]；静态检查、测试运行结果和设备安装效果分别记录。