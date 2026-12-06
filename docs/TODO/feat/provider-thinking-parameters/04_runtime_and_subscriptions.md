# 初始化异常与订阅档位

## 服务初始化

后台自动记忆轮询在检查候选前初始化模型服务。记忆功能配置中的模型 ID 为空，OpenCode 路由在初始化时抛出异常。共用推理工厂现在在创建提供商或 HTTP 客户端前检查模型列表，并返回现有的缺少模型提示。ToolPkg 目录由单独的列表入口加载，允许先取目录再选模型。

自动记忆在候选消息和可写入内容齐备后初始化服务。创建失败进入候选批次的错误记录，供后续调度重试。取消时恢复候选的待处理状态，扫描结束时释放运行标记。

## OpenAI、xAI 和 Codex

OpenAI Chat Completions 使用 `reasoning_effort`，Responses 使用 `reasoning.effort`。`none` 通过关闭思考写入可用型号的请求。原版 GPT-5 可用 `minimal`。GPT-5.1 到 `high`，GPT-5.2、5.4、5.4 Mini、5.4 Nano 和 5.5 等型号到 `xhigh`。GPT-6.1 Sol、6.2 Astra 和 6.2 Sol 的规则要求思考，GPT-6.1 Terra 可关闭。Responses 的 Pro 以 `reasoning.mode` 表示。

Grok 规则之前按兼容协议进入 OpenAI 通用模板，Grok 4.5 还和 o3 共用了一条规则。内置 Grok Chat 与 Responses 规则已归入 xAI 模板，OpenAI 兼容 Chat 保留 o3 规则。网关和聚合服务继续使用各自目录发布的规则。

Codex 与 OpenAI Responses 共用规则生成代码。GPT-5.6 Luna 和 GPT-6 Luna 到 `max`，其余已核对的在役 GPT-5.6、GPT-6、6.1 和 6.2 型号到 `ultra`。Codex 使用标准模式和带推理的订阅档位，Fast 变体使用相同档位。ChatGPT 登录订阅目录纳入 GPT-6 Astra、Sol、Luna，并过滤已退役的 GPT-5.4、5.4 Mini、5.5 和 GPT-5.3-Codex-Spark。

[OpenAI 推理指南](https://developers.openai.com/api/docs/guides/reasoning) · [Codex 模型与退役说明](https://learn.chatgpt.com/docs/models) · [Codex 客户端档位目录](https://github.com/openai/codex/blob/main/codex-rs/models-manager/models.json)

## Antigravity

Gemini 4 Carbon、Argon、Gemini 3.6–3.8 Flash 和 Gemini 3.1 Pro 使用 `low`、`medium`、`high`。Gemini 4 Neon、Hydrogen 加上 `xhigh`，Claude Sonnet 与 Opus 5.5 加上 `max`。Claude 4.6 的旧路由使用固定 Thinking 型号，Orchestrator 由服务组合模型和档位。

Antigravity 的模型变体在请求外层 `model` 中选择。基础型号的默认档位是 `medium`，带档位后缀的型号沿用该后缀作为默认档位。保存的有效选择优先。旧 Gemini 的预算规则仍按内部 Gemini 请求字段处理。目录随账号与订阅方案变化，静态预设按公开文档生成。订阅账号的实际目录和内部请求接受情况作为实机验收项。

[模型目录](https://antigravity.google/docs/models) · [档位命令](https://antigravity.google/docs/cli/commands/effort) · [企业模型与变体](https://antigravity.google/docs/enterprise)

## 验证

- 共有工厂覆盖空模型、空白和逗号分隔空值，插件目录单独覆盖尚未选择模型的入口。
- 请求回归覆盖 OpenAI 与 xAI 规则隔离、GPT 的开关与请求字段、Codex 的目录和 `ultra`、Antigravity 的模型变体及连接探测。
- 正式配置版本为 `7`。v6 未修改模板随迁移更新。已保存规则的 v7 预览配置可新建配置查看当前内置模板。

[DONE]
