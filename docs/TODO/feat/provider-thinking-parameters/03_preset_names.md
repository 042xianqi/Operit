# 预设名称与合并

设置页的列表、命中提示与预设选择使用可编辑的 `name` 字段。OpenCode Console 和 Go 上行为一致的型号可匹配同一条规则。`match` 和 `alternativeMatches` 中的每组条件分别保存模型 ID、域名和端点后缀。

| 提供商配置 | 整理前 | 整理后 |
| --- | ---: | ---: |
| OpenCode | 42 | 34 |
| 火山方舟 | 10 | 8 |
| OpenAI 兼容 Chat | 9 | 8 |
| OpenAI Responses | 10 | 9 |
| OpenAI 兼容 Responses | 15 | 13 |
| xAI | 8 | 7 |
| OpenRouter | 35 | 35 |

合并比较请求路径、档位 ID 和取值顺序、思考必选状态、启停动作及档位附加动作。旧的模型与端点搭配分别核对，包含 OpenCode 的 Console、Go、Zen 别名和自定义域名。OpenRouter 的 35 组分别对应不同的档位、预算或开关组合。

从第 6 版升级到第 7 版时，通过内置模板指纹识别可以更新的规则列表。已安装第 7 版预览包的环境可以用新建配置检查整理后的预设。[配置升级与验收](02_verification.md)
