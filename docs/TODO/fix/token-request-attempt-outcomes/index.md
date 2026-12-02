---
repo: https://github.com/3316891527/Operit
branch: fix/token-request-attempt-outcomes
status: implemented-validation-pending
---

# 请求逐次结果与错误明细

旧统计只保存完整调用的最终结果，内部重试失败被最终成功覆盖。改为保留每次已观察尝试的失败和最终成功，例如 HTTP 503 后重试成功应显示失败 1、成功 1，成功率 50%。客户端、传输、协议和服务端错误均保留已有分类证据。

## 作用域

- [01：逐次记录、兼容迁移与错误展示](01-attempts-and-errors.md)
- [02：首次远端单测失败与修正](02-ci-regressions.md)
- OpenAI 及兼容提供商、Claude、Gemini 的内部重试生命周期；其他提供商保留外层错误记录
- 成功用量账本和费用算法保持原有口径，不将失败诊断用量写成成功事实
- 历史未保存的尝试和错误不追溯猜测；取消与未确认完成继续排除出成功率分母

PR 目标分支：dev。代码交付与工作流创建链接记录于对应 PR；构建结果和设备验收独立确认。
