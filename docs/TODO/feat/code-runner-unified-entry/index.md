---
fork: https://github.com/3316891527/Operit
status: reviewing
---

# 代码运行器统一入口

原包按语言和代码、文件分别暴露 16 个运行工具，另有两个依赖安装工具。运行统一为 run，通用参数采用 lang、code 或 file_path、config；action=help 按语言返回支持的选项。

实现、旧接口清理及回归迁移已完成 [DONE]；[接口说明](01-interface.md)、[静态验证记录](02-verification.md) 分别记录使用方式和实际检查范围。[PR #293](https://github.com/3316891527/Operit/pull/293) 目标为 dev。

## 路径与职责

- 插件实现保留在 plugins/examples/code_runner.ts，两份 JavaScript 发布文件仍位于原示例目录与 app/src/main/assets/packages/
- 运行与参数回归维护 ci/test/code_runner.test.cjs，原有隔离、清理和错误传播用例均改为通过 run 调用
- 包清单和导出仅包含 run、install_node_packages、install_python_packages
- 最终改动集中在插件、回归和本主题文档，宿主 Kotlin 文件恢复到本 PR 基线，隐藏标记及其专用测试已删除

## 接口调整

run 接受 action（run 或 help）、lang、code、file_path、config。code 与 file_path 只能提供一个。config.flags 和 config.args 使用字符串数组；JavaScript 通过 config.runtime 选择 node 或 sandbox，默认 node。未知字段和无效配置在执行前报错。帮助查询不启动语言运行时。

旧运行工具名、字符串 flags、Python 竖线分隔 script_args 和旧 main 自检入口已删除。保存的工作流需要直接更新为新接口。Python 和 Node 的依赖安装入口保持独立；实际语言执行继续使用既有 hiddenExec 或包内 JavaScript 引擎。

## 验证与交付

已生成提交用 JavaScript，并进行源码、UTF-8、差异与语法审查。本地没有运行回归或应用构建。改动追加到原 PR，交付时发起 assembleDebug 和 Android Tests；编译、回归结果及设备效果在验证记录中分别说明。
