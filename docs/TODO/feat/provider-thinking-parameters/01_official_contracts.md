# 官方目录与请求契约

本表记录 2026-12-05 核对的公开服务。内置规则采用完整模型标识或明确的家族匹配。账号专属模型与动态路由仍需对应服务的能力描述。

| 服务 | 请求与覆盖 | 来源 |
| --- | --- | --- |
| OpenAI | Chat 使用 `reasoning_effort`，Responses 使用 `reasoning.effort`。Responses 的 GPT-5.6 与 GPT-6 系列包含标准和 Pro 档。仅支持 Responses 的 Pro 型号使用自己的档位。 | [推理](https://developers.openai.com/api/docs/guides/reasoning) · [模型目录](https://developers.openai.com/api/docs/models/all) · [下线时间](https://developers.openai.com/api/docs/deprecations) |
| Codex | 客户端公开目录单独定义可用档位、包括适用型号的 `ultra`。请求走 Codex Responses。 | [官方模型目录](https://github.com/openai/codex/blob/main/codex-rs/models-manager/models.json) |
| Gemini | GenerateContent 使用 `generationConfig.thinkingConfig`。Gemini 4 Carbon 和 Argon 到 `HIGH`，Neon 和 Hydrogen 到 `XHIGH`。仍在提供预算的型号使用数值 `thinkingBudget` 及 `-1` 动态预算。按下线公告更新直连重定向别名。 | [思考](https://ai.google.dev/gemini-api/docs/generate-content/thinking) · [下线公告](https://ai.google.dev/gemini-api/docs/deprecations) |
| Claude | Messages 按型号区分自适应 effort、手动预算及关闭模式。手动预算要求输出上限大于思考预算。 | [Effort](https://platform.claude.com/docs/en/build-with-claude/effort) · [手动预算](https://platform.claude.com/docs/en/build-with-claude/extended-thinking) · [型号状态](https://platform.claude.com/docs/en/about-claude/model-deprecations) |
| Grok | 4.7 与 4.6 提供 `low`、`medium`、`high`、`xhigh`。4.5 提供前三档。4.3 提供 `low`、`medium` 和关闭。4.20 Multi-Agent 的 Responses 字段控制代理数量。 | [模型列表](https://docs.grok.com/developers/models) · [推理](https://docs.grok.com/developers/model-capabilities/text/reasoning) · [多代理模型](https://docs.grok.com/developers/model-capabilities/text/multi-agent) |
| DeepSeek | Chat 使用 `thinking.type` 和 `reasoning_effort`。Responses 使用 `reasoning.effort`。Messages 使用 `output_config.effort`。 | [当前模型](https://api-docs.deepseek.com/quick_start/pricing/) · [思考模式](https://api-docs.deepseek.com/guides/thinking_mode/) · [Responses](https://api-docs.deepseek.com/guides/responses_api/) · [Messages](https://api-docs.deepseek.com/guides/anthropic_api/) |
| Kimi | K3 系列常开思考，以 `reasoning_effort` 调档。仍对部分账号开放的 K2.6 和 K2.7 Code 按各自开关能力处理。 | [模型](https://platform.kimi.com/docs/models.md) · [Chat](https://platform.kimi.com/docs/api/chat.md) · [推理档位](https://platform.kimi.com/docs/guide/use-reasoning-effort.md) |
| MiniMax | M4 和 M3.1 Flash 支持五档常开思考。M3 使用自适应与关闭。 | [Chat](https://platform.minimax.io/docs/api-reference/text-openai-api.md) · [Messages](https://platform.minimax.io/docs/api-reference/text-anthropic-api.md) |
| MiMo | 2.6 系列 Chat 和 Messages 使用 `thinking.type`。Responses 使用 `reasoning.effort` 表达开关。 | [深度思考](https://mimo.mi.com/docs/en-US/quick-start/usage-guide/text-generation/deep-thinking.md) · [Responses](https://mimo.mi.com/docs/en-US/api/chat/responses-post.md) |
| 智谱 | 原生 Chat 按 GLM 5.3 和 5.4 强制思考、GLM 5.2 档位、其余已公布型号开关匹配。 | [思考模式](https://docs.bigmodel.cn/cn/guide/capabilities/thinking-mode) · [GLM 5.4](https://docs.bigmodel.cn/cn/guide/models/glm-5.4.md) |
| 阿里云百炼 | 兼容 Chat 路由使用 `enable_thinking` 和公开支持的 `thinking_budget`。托管 Kimi 等模型采用百炼公布的开关。 | [深度思考](https://www.alibabacloud.com/help/en/model-studio/deep-thinking) · [模型列表](https://help.aliyun.com/zh/model-studio/models) |
| 火山方舟 | Seed、托管 GLM、DeepSeek 和 Kimi 按各自实际的档位和模型快照。Chat 和 Responses 使用不同字段。 | [模型列表](https://ark.volcengine.com/region:cn-beijing/docs/model-list) · [深度思考](https://ark.volcengine.com/region:cn-beijing/docs/deep-thinking) |
| 百度千帆与讯飞星火 | 千帆 `/v2/chat/completions` 分别使用 `thinking.type`、`reasoning_effort` 和 ERNIE 5.1 的 `enable_thinking`。星火 `spark-x` 以端点区分 X2、X2 Flash 和 X1.5。 | [千帆模型](https://cloud.baidu.com/doc/qianfan/s/rmh4stp0j) · [千帆深度思考](https://cloud.baidu.com/doc/qianfan-docs/s/Wm95lyynv) · [星火 X2 和 X1.5](https://www.xfyun.cn/doc/spark/X1http.html) · [X2 Flash](https://www.xfyun.cn/doc/spark/X2-Flash.html) |
| OpenRouter | 公开目录 472 条记录中的 359 个 `reasoning` 条目按 `mandatory`、`supported_efforts` 和 `supports_max_tokens` 配置 Chat。 | [模型目录](https://openrouter.ai/api/v1/models) · [推理参数](https://openrouter.ai/docs/guides/best-practices/reasoning-tokens) |
| OpenCode | Console 与 Go 分别核对推荐协议、思考档位和预算。旧官方 Zen URL 仍可选取对应入口。当前使用 Chat、Responses、Messages 和 GenerateContent。 | [Console](https://opencode.ai/inference/v1/models) · [Go](https://opencode.ai/inference/go/v1/models) · [接入文档](https://opencode.ai/docs/console/harnesses/) |
| PPIO、无问芯穹、硅基流动、Novita | 只为网关文档和可用模型目录确认的 ID 应用对应规则。各服务使用实际公布的字段。 | [PPIO 思考模式](https://ppio.com/docs/model/llm-thinking-mode.md) · [无问芯穹思考参数](https://docs.infini-ai.com/_copy/gen-studio/api/text-generation/tutorial-reasoning/index.md) · [硅基流动 Chat](https://docs.siliconflow.cn/docs/api/chat-completions-post) · [Novita Chat](https://docs.novita.ai/api-reference/model-apis-llm-create-chat-completion.md) |
| NVIDIA、Mistral、Ollama | GPT-OSS、Nemotron Super、Nemotron Ultra、Mistral Small 4、Medium 3.5、Large 4、托管 GLM 等按公开型号合同适配。Ollama 兼容端点采用 GPT-OSS 的已公布档位。 | [NVIDIA NIM](https://build.nvidia.com/openai/gpt-oss-120b/modelcard) · [Mistral 思考](https://docs.mistral.ai/inference/conversations/reasoning) · [Ollama 兼容端点](https://docs.ollama.com/api/openai-compatibility) |

## 待核对的范围

- 百川和百灵的账号或业务专属接口，以及 4Router、Nous Portal 的逐模型推理请求字段，需继续核对公开发布或账号内文档。
- Antigravity 按模型变体选择 Gemini 和 Claude 的档位。各账号目录和内部网关的接受情况作为实机验收项。详见[初始化异常与订阅档位](04_runtime_and_subscriptions.md)。
- LM Studio、Ollama 的服务端能力查询读取安装环境的模型选项。MNN 和 llama.cpp 的思考开关由本地模型模板解释。任意本地安装模型的支持范围需由这些能力或模板提供。
- 网关目录快照只代表核对时返回的模型和参数。后续型号变更、网关租户差异和各厂商账户权限需要单独核对。