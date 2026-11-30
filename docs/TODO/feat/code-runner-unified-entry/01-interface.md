# 统一入口与兼容实现

## 调用方式

统一工具是 `code_runner:run`。直接运行代码时不需要填写 action 或 config：

```json
{"lang":"python","code":"print('hello')"}
```

运行已有文件时，用 file_path 代替 code；终端语言使用 Linux 路径，sandbox 使用现有文件读取接口。两种来源不能同时提供。

```json
{"lang":"python","file_path":"/tmp/example.py","config":{"flags":["-u"],"args":["with space","","a|b"]}}
```

`{"action":"help"}` 返回支持的语言和配置；`{"action":"help","lang":"python"}` 返回指定语言说明。帮助不会启动终端、初始化依赖或执行代码。

config 可省略，仅接受以下字段：

- flags：解释器或编译器的字符串参数数组，逐项引用；省略使用原默认值，空数组明确清除默认选项
- args：传给脚本或二进制的字符串参数数组，保留空串、空格、引号、竖线和字面命令替换文本
- runtime：仅 JavaScript 支持 node 或 sandbox，默认 node；sandbox 不接受非空 flags 或 args

Python、Ruby、Node 的 flags 传给解释器；Go、Rust、C、C++ 的 flags 传给编译步骤。Rust 默认 --release，显式空 flags 为 debug；--release 和 -r 均选择 release 产物。该单文件运行器不支持 Rust 自定义 target、profile 或输出目录，此类选项在启动前拒绝。

Python 和 Node 的依赖安装继续使用独立工具 install_python_packages、install_node_packages，安装参数不变。依赖不会由 run 隐式安装。

## 执行与错误

各语言继续复用现有执行函数。终端命令经隐藏执行器进入子 Shell，使用独立临时源码和产物目录；Python 虚拟环境和 Node 工作区保持持久。包内 JavaScript 继续通过原脚本引擎执行，不切换到终端。

未知语言、action、配置字段、非字符串参数数组及错误的来源组合在执行前报错。代码、路径、flags、args 不接受 NUL。新数组配置不拆分竖线，也不作为 Shell 语句拼接执行。旧入口的字符串选项和 Python script_args 语义保持兼容。

## 兼容与提示词

旧 16 个运行名称仍留在 METADATA 和 exports 中，并继续注册。工具参数解析、运行时包可用性检查和权限设置使用完整 tools；模型激活说明、结构化包提示词和 CLI 发现目录使用 promptTools，从中排除 hidden_from_prompt 为 true 的兼容入口。隐藏不等同授权，也不把新 run 自动视为任何旧工具的授权。

宿主标记位于现有 core/tools/ToolPackage.kt，相关过滤位于现有 packTool/runtime/PackageManager.kt 和 climode/CliToolModeSupport.kt。没有新增生产 Kotlin 类。旧宿主可以读取插件并调用新入口，但会忽略隐藏标记，仍列出兼容工具；完整的描述精简需要包含本次宿主支持的应用版本。已经写入旧会话上下文的工具说明不在本次改动中重写。

源码继续位于 plugins/examples/code_runner.ts，两份发布脚本仍位于 plugins/examples/code_runner.js、app/src/main/assets/packages/code_runner.js。Node 回归扩展既有 ci/test/code_runner.test.cjs；包模型的回归放在 core/tools/packTool/runtime，权限回归扩展既有权限目录测试。

实现与回归代码已完成 [DONE]；静态检查和远端工作流启动记录单独登记，测试通过状态与安装效果待验证。