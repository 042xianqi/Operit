---
fork: https://github.com/3316891527/Operit
status: reviewing
---

# 代码运行器统一入口

当前包按语言和代码、文件分别暴露 16 个运行工具，另有两个依赖安装工具。改为向模型展示一个 run 入口及原来的两个安装入口，通用参数采用 lang、code 或 file_path、config；action=help 按语言返回支持的选项。

实现和回归代码已落盘 [DONE]；[接口与兼容说明](01-interface.md)、[静态验证记录](02-verification.md) 分别记录使用方式和实际检查范围。

## 路径与职责

- 插件实现保留在 plugins/examples/code_runner.ts，JavaScript 发布文件同步到原示例与 app/src/main/assets/packages/code_runner.js
- 运行与参数回归扩展 ci/test/code_runner.test.cjs，复用已有临时目录、终端隔离和错误传播实现
- 兼容工具仍注册，提示词隐藏标记放在既有 core/tools/ToolPackage.kt；提示词投影调整既有 packTool/runtime/PackageManager.kt 和 climode/CliToolModeSupport.kt
- 包元数据回归放在 core/tools/packTool/runtime 对应的测试目录，不新增生产类

## 接口与兼容

run 接受 action（run 或 help）、lang、code、file_path、config。code 与 file_path 只能提供一个。config.flags 和 config.args 使用字符串数组；JavaScript 通过 config.runtime 选择 node 或 sandbox，默认 node。未知字段和无效配置在执行前报错。帮助查询不启动语言运行时。

旧的 16 个运行入口继续在包清单中注册并沿用原参数和授权检查，通过 hidden_from_prompt 从激活说明、结构化包提示词与 CLI 检索目录隐藏。该标记不是权限控制，不把新 run 的授权映射为任何旧名称。Python 和 Node 的依赖安装入口保持独立。

## 验证与交付

本地进行源码、UTF-8、差异与语法审查，生成需要提交的 JavaScript 发布文件，不执行本地应用构建或产品测试。推送独立分支、创建目标 dev 的 PR，发起 assembleDebug 和 Android Tests，确认启动后停止查询。编译、回归结果与设备效果分开记录。
