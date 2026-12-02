---
repository: https://github.com/3316891527/Operit
branch: fix/theme-source-authoring-refresh
---

# 主题源码诊断、补全与能力查询

在 PR #304 的源码配色和制作资料更新上继续迭代。一次补齐 JSON/CommonJS 的基础制作辅助，不新增着色器或任意业务脚本接口。

## 实现范围

1. JSON 源文档索引保存字段和值的 UTF-16 区间，语法与契约错误显示文件、行列、字段路径及原因，点击定位；保留未同步文本
2. 模型描述符与共用字段规则提供字段、枚举、目标和真实素材 ID 补全，补全显式选择，不在输入法组合阶段改写内容
3. 能力面板读取运行时目标、模型字段和实际系统版本，搜索目标、范围与平台要求
4. QuickJS 增加只编译的语法入口，不执行模块或 render；正式求值的错误行号映射回原 JS，返回外观校验错误不伪造源码行
5. 更新制作手册、类型说明、示例与指定制作目录，沿用完整资料备份和原验收记录

## 验证

JVM 覆盖 JSON 位置、路径、规则、补全编辑、素材引用与能力目录。Android 用例覆盖 QuickJS 只编译、用户行号、正式求值错误和冻结/预算行为。源码编辑界面覆盖定位、补全和未同步草稿。远端 assembleDebug、Android Tests 与 PR Check 负责构建和测试；确认启动后不轮询。

## 当前状态

三项制作辅助、共用规则和 QuickJS 只编译入口已写入。实现说明见[实现记录](01-implementation.md)，验证边界见[验证记录](02-verification.md)，制作操作见[源码辅助](../../../doc-src/feature-protocol/theme_source_assistance.md)。候选继续使用 [PR #304](https://github.com/3316891527/Operit/pull/304)，未将工作流启动视为测试通过。
