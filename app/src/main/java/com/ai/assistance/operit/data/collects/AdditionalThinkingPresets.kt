package com.ai.assistance.operit.data.collects

import org.json.JSONArray
import org.json.JSONObject

internal object AdditionalThinkingPresets {
    val rules: List<JSONObject> get() = direct() + gateway() + local() + router() + code() + codex()

    private fun parseRules(source: String): List<JSONObject> {
        val array = JSONArray(source)
        return List(array.length(), array::getJSONObject)
    }

    // 直连服务的型号、协议字段及具体取值见思考配置文档。
    private fun direct(): List<JSONObject> = parseRules(
        """
        [
        {
          "id": "deepseek-reasoning-effort",
          "name": "DeepSeek V4 · Chat",
          "providers": ["DEEPSEEK"],
          "match": {"lastSegmentRegex": ["(?i)^deepseek-(?:flash|v4-pro|v4-flash|v4-flash-vision-exp)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "deepseek-responses-reasoning-effort",
          "name": "DeepSeek V4 · Responses",
          "providers": ["DEEPSEEK"],
          "match": {"lastSegmentRegex": ["(?i)^deepseek-(?:flash|v4-pro|v4-flash|v4-flash-vision-exp)$"], "endpointSuffix": ["/responses"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "disable": [
            {"path":"reasoning.effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning.effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning.effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning.effort","value":"max"}
          ]
        },
        {
          "id": "deepseek-messages-current-effort",
          "name": "DeepSeek V4 · Messages",
          "providers": ["DEEPSEEK"],
          "match": {"lastSegmentRegex": ["(?i)^deepseek-(?:flash|v4-pro|v4-flash|v4-flash-vision-exp)$"], "endpointSuffix": ["/messages"]},
          "control": "levels",
          "parameterLabel": "output_config.effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","path":"output_config.effort","value":"low"},
            {"id":"high","label":"high","path":"output_config.effort","value":"high"},
            {"id":"max","label":"max","path":"output_config.effort","value":"max"}
          ]
        },
        {
          "id": "moonshot-k3-effort",
          "name": "Kimi K3 / K3.1 Pro",
          "providers": ["MOONSHOT"],
          "match": {"lastSegmentRegex": ["(?i)^kimi-(?:k3|k3\\.1-pro(?:-highspeed)?)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "minimax-chat-required-effort",
          "name": "MiniMax M4 / M3.1 Flash · Chat",
          "providers": ["MINIMAX"],
          "match": {"lastSegmentRegex": ["(?i)^minimax-(?:m4|m3\\.1-flash)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"medium","label":"medium","path":"reasoning_effort","value":"medium"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"xhigh","label":"xhigh","path":"reasoning_effort","value":"xhigh"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "minimax-messages-required-effort",
          "name": "MiniMax M4 / M3.1 Flash · Messages",
          "providers": ["MINIMAX"],
          "match": {"lastSegmentRegex": ["(?i)^minimax-(?:m4|m3\\.1-flash)$"], "endpointSuffix": ["/messages"]},
          "control": "levels",
          "parameterLabel": "output_config.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"output_config.effort","value":"low"},
            {"id":"medium","label":"medium","path":"output_config.effort","value":"medium"},
            {"id":"high","label":"high","path":"output_config.effort","value":"high"},
            {"id":"xhigh","label":"xhigh","path":"output_config.effort","value":"xhigh"},
            {"id":"max","label":"max","path":"output_config.effort","value":"max"}
          ]
        },
        {
          "id": "minimax-m3-thinking",
          "name": "MiniMax M3 · Adaptive",
          "providers": ["MINIMAX"],
          "match": {"lastSegmentRegex": ["(?i)^minimax-m3$"], "endpointSuffix": ["/chat/completions","/messages"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"adaptive"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "moonshot-k26-toggle",
          "name": "Kimi K2.6",
          "providers": ["MOONSHOT"],
          "match": {"lastSegmentRegex": ["(?i)^(?:kimi\\-k2\\.6)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "moonshot-k27-required",
          "name": "Kimi K2.7 Code",
          "providers": ["MOONSHOT"],
          "match": {"lastSegmentRegex": ["(?i)^(?:kimi\\-k2\\.7\\-code|kimi\\-k2\\.7\\-code\\-highspeed)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "required": true,
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ]
        },
        {
          "id": "zhipu-required-current-effort",
          "name": "GLM 5.3 / 5.4",
          "providers": ["ZHIPU"],
          "match": {"lastSegmentRegex": ["(?i)^(?:glm\\-5\\.4|glm\\-5\\.3|glm\\-5\\.3\\-flash|glm\\-5\\.3\\-flashx|glm\\-5\\.3\\-flashx\\-legal)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "zhipu-52-effort",
          "name": "GLM 5.2",
          "providers": ["ZHIPU"],
          "match": {"lastSegmentRegex": ["(?i)^(?:glm\\-5\\.2)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "zhipu-documented-toggle",
          "name": "GLM 4.x / 5 / 5.1",
          "providers": ["ZHIPU"],
          "match": {"lastSegmentRegex": ["(?i)^(?:glm\\-5\\.1|glm\\-5|glm\\-5\\-turbo|glm\\-5v\\-turbo|glm\\-4\\.7|glm\\-4\\.6|glm\\-4\\.6v|glm\\-4\\.5|glm\\-4\\.5v)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "doubao-seed-chat-effort",
          "name": "豆包 Seed · Chat",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:doubao\\-seed\\-evolving|doubao\\-seed\\-2\\-1\\-pro\\-260915|doubao\\-seed\\-2\\-1\\-lite\\-260915|doubao\\-seed\\-2\\-1\\-pro\\-260628|doubao\\-seed\\-2\\-1\\-turbo\\-260628|doubao\\-seed\\-2\\-0\\-lite\\-260428|doubao\\-seed\\-2\\-0\\-mini\\-260428|doubao\\-seed\\-2\\-0\\-pro\\-260215|doubao\\-seed\\-character\\-260628)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"medium","label":"medium","path":"reasoning_effort","value":"medium"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"}
          ]
        },
        {
          "id": "doubao-seed-responses-effort",
          "name": "豆包 Seed · Responses",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:doubao\\-seed\\-evolving|doubao\\-seed\\-2\\-1\\-pro\\-260915|doubao\\-seed\\-2\\-1\\-lite\\-260915|doubao\\-seed\\-2\\-1\\-pro\\-260628|doubao\\-seed\\-2\\-1\\-turbo\\-260628|doubao\\-seed\\-2\\-0\\-lite\\-260428|doubao\\-seed\\-2\\-0\\-mini\\-260428|doubao\\-seed\\-2\\-0\\-pro\\-260215|doubao\\-seed\\-character\\-260628)$"], "endpointSuffix": ["/responses"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "disable": [
            {"path":"reasoning.effort","value":"minimal"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning.effort","value":"low"},
            {"id":"medium","label":"medium","path":"reasoning.effort","value":"medium"},
            {"id":"high","label":"high","path":"reasoning.effort","value":"high"}
          ]
        },
        {
          "id": "doubao-glm-required-chat-effort",
          "name": "GLM 5.3 Flash / 5.4 · Kimi K3.1 Pro · Chat",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:glm\\-5\\-4\\-261123|glm\\-5\\-3\\-flash\\-260828)$","(?i)^(?:kimi\\-k3\\-1\\-pro\\-261024)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "doubao-glm-required-responses-effort",
          "name": "GLM 5.3 Flash / 5.4 · Kimi K3.1 Pro · Responses",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:glm\\-5\\-4\\-261123|glm\\-5\\-3\\-flash\\-260828)$","(?i)^(?:kimi\\-k3\\-1\\-pro\\-261024)$"], "endpointSuffix": ["/responses"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning.effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning.effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning.effort","value":"max"}
          ]
        },
        {
          "id": "doubao-glm52-chat-effort",
          "name": "GLM 5.2 · Chat",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:glm\\-5\\-2\\-260617)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "doubao-glm52-responses-effort",
          "name": "GLM 5.2 · Responses",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:glm\\-5\\-2\\-260617)$"], "endpointSuffix": ["/responses"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "disable": [
            {"path":"reasoning.effort","value":"none"}
          ],
          "options": [
            {"id":"high","label":"high","path":"reasoning.effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning.effort","value":"max"}
          ]
        },
        {
          "id": "doubao-deepseek-chat-effort",
          "name": "DeepSeek V4 / V4.1 · Chat",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:deepseek\\-v4\\-1\\-flash\\-261017|deepseek\\-v4\\-1\\-flash\\-260910|deepseek\\-v4\\-1\\-flash\\-economy\\-261017|deepseek\\-v4\\-pro\\-ga\\-260813|deepseek\\-v4\\-flash\\-ga\\-260731)$"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "doubao-deepseek-responses-effort",
          "name": "DeepSeek V4 / V4.1 · Responses",
          "providers": ["DOUBAO"],
          "match": {"lastSegmentRegex": ["(?i)^(?:deepseek\\-v4\\-1\\-flash\\-261017|deepseek\\-v4\\-1\\-flash\\-260910|deepseek\\-v4\\-1\\-flash\\-economy\\-261017|deepseek\\-v4\\-pro\\-ga\\-260813|deepseek\\-v4\\-flash\\-ga\\-260731)$"], "endpointSuffix": ["/responses"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "disable": [
            {"path":"reasoning.effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning.effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning.effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning.effort","value":"max"}
          ]
        },
        {
          "id": "baidu-thinking-type",
          "name": "DeepSeek V4 / V4.1 · GLM 5–5.2",
          "providers": ["BAIDU"],
          "match": {"lastSegmentRegex": ["^(?:deepseek-v4\\.1-flash(?:-1017)?|deepseek-v4-pro-0813|glm-5(?:\\.[12])?)$"], "endpointSuffix": ["/v2/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "baidu-glm-required-thinking",
          "name": "GLM 5.3 / 5.3 Flash",
          "providers": ["BAIDU"],
          "match": {"lastSegmentRegex": ["^(?:glm-5\\.3(?:-flash)?)$"], "endpointSuffix": ["/v2/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "required": true,
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ]
        },
        {
          "id": "baidu-deepseek-v4-pro-effort",
          "name": "DeepSeek V4 Pro",
          "providers": ["BAIDU"],
          "match": {"lastSegmentRegex": ["^(?:deepseek-v4-pro)$"], "endpointSuffix": ["/v2/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"high","label":"high","value":"high","path":"reasoning_effort"},
            {"id":"max","label":"max","value":"max","path":"reasoning_effort"}
          ]
        },
        {
          "id": "baidu-ernie-light-effort",
          "name": "ERNIE Light DT 1.0",
          "providers": ["BAIDU"],
          "match": {"lastSegmentRegex": ["^(?:ernie-light-dt-1\\.0)$"], "endpointSuffix": ["/v2/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low","path":"reasoning_effort"},
            {"id":"high","label":"high","value":"high","path":"reasoning_effort"},
            {"id":"max","label":"max","value":"max","path":"reasoning_effort"}
          ]
        },
        {
          "id": "baidu-ernie-flash-effort",
          "name": "ERNIE 5.5 Flash Preview",
          "providers": ["BAIDU"],
          "match": {"lastSegmentRegex": ["^(?:ernie-5\\.5-flash-preview)$"], "endpointSuffix": ["/v2/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low","path":"reasoning_effort"},
            {"id":"medium","label":"medium","value":"medium","path":"reasoning_effort"},
            {"id":"high","label":"high","value":"high","path":"reasoning_effort"}
          ]
        },
        {
          "id": "baidu-ernie-51-thinking",
          "name": "ERNIE 5.1",
          "providers": ["BAIDU"],
          "match": {"lastSegmentRegex": ["^(?:ernie-5\\.1)$"], "endpointSuffix": ["/v2/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "enable_thinking",
          "enable": [
            {"path":"enable_thinking","value":true}
          ],
          "disable": [
            {"path":"enable_thinking","value":false}
          ]
        },
        {
          "id": "mimo-26-thinking",
          "name": "MiMo 2.6 · Chat / Messages",
          "providers": ["MIMO"],
          "match": {"modelId": ["mimo-v2.6-pro","mimo-v2.6-flash","mimo-v2.6-pro-ultraspeed"], "endpointSuffix": ["/chat/completions","/messages"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "mimo-26-responses-thinking",
          "name": "MiMo 2.6 · Responses",
          "providers": ["MIMO"],
          "match": {"modelId": ["mimo-v2.6-pro","mimo-v2.6-flash","mimo-v2.6-pro-ultraspeed"], "endpointSuffix": ["/responses"]},
          "control": "toggle_only",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.effort","value":"medium"}
          ],
          "disable": [
            {"path":"reasoning.effort","value":"none"}
          ]
        },
        {
          "id": "spark-x2-thinking",
          "name": "讯飞星火 X2 / X2 Flash",
          "providers": ["XUNFEI"],
          "match": {"modelId": ["spark-x"], "endpointSuffix": ["/x2/chat/completions","/agent/v1/chat/completions","/anthropic/agent/v1/messages"]},
          "control": "levels",
          "parameterLabel": "thinking.type",
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"enabled","label":"enabled","value":"enabled"},
            {"id":"auto","label":"auto","value":"auto"}
          ]
        },
        {
          "id": "spark-x15-always-thinking",
          "name": "讯飞星火 X1.5",
          "providers": ["XUNFEI"],
          "match": {"modelId": ["spark-x"], "endpointSuffix": ["/v2/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "required": true
        },
        {
          "id": "dashscope-qwen-budget",
          "name": "Qwen 3 / 4 · Token Budget",
          "providers": ["ALIYUN"],
          "match": {"modelId": ["qwen4-max","qwen3.8-max","qwen3.8-flash","qwen3.8-27b","qwen3.7-max","qwen3.7-max-2026-05-20","qwen3.7-max-2026-06-08","qwen3.7-plus","qwen3.7-plus-2026-05-26","qwen3.7-flash","qwen3.7-flash-2026-07-15","qwen3.6-plus","qwen3.6-plus-2026-04-02","qwen3.6-flash","qwen3.6-flash-2026-04-16","qwen3.5-plus","qwen3.5-plus-2026-02-15","qwen3.5-flash","qwen3.5-flash-2026-02-23","qwen-plus","qwen-plus-latest","qwen-flash","qwen-flash-latest","qwen-plus-2025-04-28","qwen-flash-2025-07-28"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "thinking_budget",
          "enable": [
            {"path":"enable_thinking","value":true}
          ],
          "disable": [
            {"path":"enable_thinking","value":false}
          ],
          "options": [
            {"id":"1024","label":"1024","value":1024},
            {"id":"4096","label":"4096","value":4096},
            {"id":"8192","label":"8192","value":8192}
          ]
        },
        {
          "id": "dashscope-qwen-required-budget",
          "name": "Qwen3.7 Max / 3.8 2.4T · Required Budget",
          "providers": ["ALIYUN"],
          "match": {"modelId": ["qwen3.8-2.4t-a95b","qwen3.7-max-preview","qwen3.7-max-2026-05-17"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "thinking_budget",
          "required": true,
          "options": [
            {"id":"1024","label":"1024","value":1024},
            {"id":"4096","label":"4096","value":4096},
            {"id":"8192","label":"8192","value":8192}
          ]
        },
        {
          "id": "dashscope-hosted-thinking-toggle",
          "name": "Kimi / DeepSeek / GLM · Thinking Toggle",
          "providers": ["ALIYUN"],
          "match": {"modelId": ["kimi-k3.1-pro","kimi-k3","deepseek-v4.1-flash","deepseek-v4-pro","glm-5.2","glm-5.2-fast-preview","glm-5.1","glm-5"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "enable_thinking",
          "enable": [
            {"path":"enable_thinking","value":true}
          ],
          "disable": [
            {"path":"enable_thinking","value":false}
          ]
        }
        ]
        """.trimIndent(),
    )

    // 网关按照各自公开文档限定完整型号标识。
    private fun gateway(): List<JSONObject> = parseRules(
        """
        [
        {
          "id": "ppinfra-glm53-required-effort",
          "name": "GLM 5.3 / 5.4",
          "providers": ["PPINFRA"],
          "match": {"modelRegex": ["(?i)^(?:zai-org/glm-5\\.3(?:-flash)?)$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "ppinfra-deepseek-v4-effort",
          "name": "DeepSeek V4 Pro / Flash",
          "providers": ["PPINFRA"],
          "match": {"modelRegex": ["(?i)^(?:deepseek/deepseek-v4-pro-0813|deepseek/deepseek-v4-flash-0731)$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "ppinfra-minimax-m3-thinking",
          "name": "MiniMax M3 · Adaptive",
          "providers": ["PPINFRA"],
          "match": {"modelRegex": ["(?i)^minimax/minimax-m3$"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"adaptive"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "infini-deepseek-effort",
          "name": "DeepSeek V4 / V4.1",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["deepseek-v4-pro","deepseek-v4.1-flash","deepseek-v4.1-flash-1017","deepseek-v4-flash-0731","deepseek-v4-pro-0813"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "infini-glm53-effort",
          "name": "GLM 5.3 / 5.3 Flash",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["glm-5.3","glm-5.3-flash"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "infini-glm52-effort",
          "name": "GLM 5.2",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["glm-5.2"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "infini-basic-thinking",
          "name": "GLM 5.1 / Kimi K2.6 / MiMo 2.6 Pro",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["glm-5.1","kimi-k2.6","mimo-v2.6-pro"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "infini-kimi-code-thinking",
          "name": "Kimi K2.7 Code",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["kimi-k2.7-code"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "required": true
        },
        {
          "id": "infini-kimi-k3-effort",
          "name": "Kimi K3",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["kimi-k3"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "infini-qwen-budget",
          "name": "Qwen · Token Budget",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["qwen3.8-max","qwen3.6-27b","qwen3.6-35b-a3b"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "thinking_budget",
          "enable": [
            {"path":"enable_thinking","value":true}
          ],
          "disable": [
            {"path":"enable_thinking","value":false}
          ],
          "options": [
            {"id":"1024","label":"1024","value":1024},
            {"id":"4096","label":"4096","value":4096},
            {"id":"8192","label":"8192","value":8192}
          ]
        },
        {
          "id": "infini-minimax-m3-thinking",
          "name": "MiniMax M3 · Adaptive",
          "providers": ["INFINIAI"],
          "match": {"modelId": ["MiniMax-M3"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "thinking.type",
          "enable": [
            {"path":"thinking.type","value":"adaptive"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ]
        },
        {
          "id": "siliconflow-deepseek-v4-effort",
          "name": "DeepSeek V4 / V4.1",
          "providers": ["SILICONFLOW"],
          "match": {"modelId": ["Pro/deepseek-ai/DeepSeek-V4","deepseek-ai/DeepSeek-V4-Flash"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "siliconflow-glm-52-effort",
          "name": "GLM 5.2",
          "providers": ["SILICONFLOW"],
          "match": {"modelId": ["Pro/zai-org/GLM-5.2"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"enable_thinking","value":true}
          ],
          "disable": [
            {"path":"enable_thinking","value":false}
          ],
          "options": [
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "novita-hybrid-thinking",
          "name": "Qwen / DeepSeek / GLM · Thinking Toggle",
          "providers": ["NOVITA"],
          "match": {"modelId": ["qwen/qwen3.8-flash"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "enable_thinking",
          "enable": [
            {"path":"enable_thinking","value":true},
            {"path":"separate_reasoning","value":true}
          ],
          "disable": [
            {"path":"enable_thinking","value":false}
          ]
        }
        ]
        """.trimIndent(),
    )

    // 本地模板参数沿用当前引擎的开关约定。
    private fun local(): List<JSONObject> = parseRules(
        """
        [
        {
          "id": "nvidia-gpt-oss-effort",
          "name": "GPT-OSS 20B / 120B",
          "providers": ["NVIDIA"],
          "match": {"modelRegex": ["^openai/gpt-oss-(?:20b|120b)$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"medium","label":"medium","path":"reasoning_effort","value":"medium"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"}
          ]
        },
        {
          "id": "nvidia-nemotron-3-super-effort",
          "name": "Nemotron 3 Super",
          "providers": ["NVIDIA"],
          "match": {"modelRegex": ["^nvidia/nemotron-3-super-120b-a12b$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"}
          ]
        },
        {
          "id": "nvidia-nemotron-3-ultra-effort",
          "name": "Nemotron 3 Ultra",
          "providers": ["NVIDIA"],
          "match": {"modelRegex": ["^nvidia/nemotron-3-ultra-550b-a55b$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"medium","label":"medium","path":"reasoning_effort","value":"medium"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"}
          ]
        },
        {
          "id": "mistral-small4-medium35-effort",
          "name": "Mistral Small 4 / Medium 3.5",
          "providers": ["MISTRAL"],
          "match": {"modelRegex": ["^(?:mistral-small-2603|mistral-medium-3-5)$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"}
          ]
        },
        {
          "id": "mistral-large4-effort",
          "name": "Mistral Large 4",
          "providers": ["MISTRAL"],
          "match": {"modelRegex": ["^mistral-large-4(?:-0)?$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"medium","label":"medium","path":"reasoning_effort","value":"medium"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"}
          ]
        },
        {
          "id": "mistral-glm53-effort",
          "name": "GLM 5.3 / 5.3 Flash",
          "providers": ["MISTRAL"],
          "match": {"modelRegex": ["^zai-glm-5-3(?:-flash)?$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"},
            {"id":"max","label":"max","path":"reasoning_effort","value":"max"}
          ]
        },
        {
          "id": "ollama-gpt-oss-effort",
          "name": "GPT-OSS · Ollama",
          "providers": ["OLLAMA"],
          "match": {"modelRegex": ["^(?:[^/]+/)?gpt-oss(?::[^/]+)?$"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","path":"reasoning_effort","value":"low"},
            {"id":"medium","label":"medium","path":"reasoning_effort","value":"medium"},
            {"id":"high","label":"high","path":"reasoning_effort","value":"high"}
          ]
        },
        {
          "id": "local-template-thinking",
          "name": "本地模型 · 模板思考开关",
          "providers": ["MNN","LLAMA_CPP"],
          "match": {},
          "control": "toggle_only",
          "parameterLabel": "enable_thinking",
          "enable": [
            {"path":"enable_thinking","value":true}
          ],
          "disable": [
            {"path":"enable_thinking","value":false}
          ]
        },
        {
          "id": "antigravity-gemini-3-levels",
          "name": "Gemini 3 Flash",
          "providers": ["ANTIGRAVITY"],
          "match": {"modelId": ["gemini-3.8-flash-high","gemini-3.8-flash","gemini-3.7-flash","gemini-3.6-flash","gemini-3.5-flash","gemini-3-flash"]},
          "control": "levels",
          "parameterLabel": "generationConfig.thinkingConfig.thinkingLevel",
          "required": true,
          "enable": [
            {"path":"generationConfig.thinkingConfig.includeThoughts","value":true}
          ],
          "options": [
            {"id":"MINIMAL","label":"MINIMAL","value":"MINIMAL"},
            {"id":"LOW","label":"LOW","value":"LOW"},
            {"id":"MEDIUM","label":"MEDIUM","value":"MEDIUM"},
            {"id":"HIGH","label":"HIGH","value":"HIGH"}
          ]
        },
        {
          "id": "antigravity-gemini-31-pro-levels",
          "name": "Gemini 3.1 Pro",
          "providers": ["ANTIGRAVITY"],
          "match": {"modelId": ["gemini-3.1-pro"]},
          "control": "levels",
          "parameterLabel": "generationConfig.thinkingConfig.thinkingLevel",
          "required": true,
          "enable": [
            {"path":"generationConfig.thinkingConfig.includeThoughts","value":true}
          ],
          "options": [
            {"id":"LOW","label":"LOW","value":"LOW"},
            {"id":"MEDIUM","label":"MEDIUM","value":"MEDIUM"},
            {"id":"HIGH","label":"HIGH","value":"HIGH"}
          ]
        },
        {
          "id": "antigravity-gemini-25-pro-budget",
          "name": "Gemini 2.5 Pro · Token Budget",
          "providers": ["ANTIGRAVITY"],
          "match": {"modelId": ["gemini-2.5-pro"]},
          "control": "levels",
          "parameterLabel": "generationConfig.thinkingConfig.thinkingBudget",
          "required": true,
          "enable": [
            {"path":"generationConfig.thinkingConfig.includeThoughts","value":true}
          ],
          "options": [
            {"id":"1024","label":"1024","value":1024},
            {"id":"4096","label":"4096","value":4096},
            {"id":"8192","label":"8192","value":8192},
            {"id":"16384","label":"16384","value":16384},
            {"id":"32768","label":"32768","value":32768},
            {"id":"-1","label":"-1","value":-1}
          ]
        },
        {
          "id": "antigravity-gemini-25-flash-budget",
          "name": "Gemini 2.5 Flash · Token Budget",
          "providers": ["ANTIGRAVITY"],
          "match": {"modelId": ["gemini-2.5-flash"]},
          "control": "levels",
          "parameterLabel": "generationConfig.thinkingConfig.thinkingBudget",
          "enable": [
            {"path":"generationConfig.thinkingConfig.includeThoughts","value":true}
          ],
          "disable": [
            {"path":"generationConfig.thinkingConfig.includeThoughts","value":false},
            {"path":"generationConfig.thinkingConfig.thinkingBudget","value":0}
          ],
          "options": [
            {"id":"1024","label":"1024","value":1024},
            {"id":"4096","label":"4096","value":4096},
            {"id":"8192","label":"8192","value":8192},
            {"id":"16384","label":"16384","value":16384},
            {"id":"24576","label":"24576","value":24576},
            {"id":"-1","label":"-1","value":-1}
          ]
        }
        ]
        """.trimIndent(),
    )

    // OpenRouter 公开模型目录中的 reasoning 元数据按能力分组。
    private fun router(): List<JSONObject> = parseRules(
        """
        [
        {
          "id": "openrouter-public-1",
          "name": "OpenRouter · max · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["stealth/tinsel-alpha"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-2",
          "name": "OpenRouter · low / high / xhigh",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["qwen/qwen4-35b-a3b","qwen/qwen4-max"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-3",
          "name": "OpenRouter · low / medium / high / xhigh / max · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["anthropic/claude-fable-5","anthropic/claude-fable-5.1","anthropic/claude-fable-5.1:batch","anthropic/claude-fable-5.2","anthropic/claude-fable-5.2:batch","anthropic/claude-fable-5:batch","anthropic/claude-mythos-5","anthropic/claude-mythos-5.1","anthropic/claude-mythos-5.2","anthropic/claude-opus-5.5","anthropic/claude-opus-5.5:batch","anthropic/claude-sonnet-5.5","anthropic/claude-sonnet-5.5:batch","minimax/minimax-m3.1-flash","minimax/minimax-m4","openai/gpt-6-astra","openai/gpt-6-astra-pro","openai/gpt-6-astra-pro:batch","openai/gpt-6-astra:batch","openai/gpt-6.1-sol","openai/gpt-6.1-sol-pro","openai/gpt-6.1-sol-pro:batch","openai/gpt-6.1-sol:batch","openai/gpt-6.1-terra-pro","openai/gpt-6.1-terra-pro:batch","openai/gpt-6.2-astra","openai/gpt-6.2-astra-pro","openai/gpt-6.2-astra-pro:batch","openai/gpt-6.2-astra:batch","openai/gpt-6.2-sol","openai/gpt-6.2-sol-pro","openai/gpt-6.2-sol-pro:batch","openai/gpt-6.2-sol:batch","reflection/beam-1.0-501b-a23b","stepfun/step-5","~anthropic/claude-fable-latest","~anthropic/claude-opus-latest","~anthropic/claude-sonnet-latest","~openai/gpt-astra-latest","~openai/gpt-sol-latest"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-4",
          "name": "OpenRouter · Thinking Toggle · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["aion-labs/aion-2.0","aion-labs/aion-3.0","aion-labs/aion-3.0-mini","amazon/ergo-1.0","deepseek/deepseek-r1-0528","google/gemini-2.5-pro-preview","google/gemini-3-pro-image","google/gemini-3-pro-image-preview","liquid/lfm-2.5-24b-a2b","liquid/lfm-3-1.7b","liquid/lfm-3-1.7b:free","minimax/minimax-m2.5","minimax/minimax-m2.7","moonshotai/kimi-k2.7-code","openai/gpt-5-image","openai/gpt-oss-safeguard-20b","openai/o3","openai/o3-pro","openai/o3:batch","perplexity/sonar-deep-research","perplexity/sonar-pro-search","perplexity/sonar-reasoning-pro","recursive/flint-v1.1:free","rekaai/reka-flash-3","tngtech/deepseek-r1t2-chimera","~recursive/flint-latest:free"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "reasoning.enabled",
          "required": true
        },
        {
          "id": "openrouter-public-5",
          "name": "OpenRouter · low / high / max · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["aion-labs/aion-3.5","aion-labs/aion-3.5-mini","z-ai/glm-5.3","z-ai/glm-5.3-flash","z-ai/glm-5.3-flash:batch","z-ai/glm-5.3-flash:tee","z-ai/glm-5.3-flashx","z-ai/glm-5.3-flashx-legal","z-ai/glm-5.3-prime","z-ai/glm-5.3:batch","z-ai/glm-5.4","~z-ai/glm-flash-latest","~z-ai/glm-flash-latest:tee","~z-ai/glm-latest"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-6",
          "name": "OpenRouter · low / medium / high / xhigh · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["google/gemini-4-hydrogen","google/gemini-4-hydrogen:batch","google/gemini-4-neon","google/gemini-4-neon:batch","meta/muse-glimmer-30b","meta/muse-glimmer-30b:batch","meta/muse-spark-open","openai/gpt-5.1-codex-max","openai/gpt-5.2-codex","x-ai/grok-4.20-multi-agent","x-ai/grok-4.6","x-ai/grok-4.6:batch","x-ai/grok-4.7","x-ai/grok-4.7:batch","~google/gemini-flash-latest","~google/gemini-hydrogen-latest","~google/gemini-neon-latest","~x-ai/grok-latest"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-7",
          "name": "OpenRouter · low / medium / high · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["google/gemini-3.1-pro-preview","google/gemini-3.1-pro-preview-customtools","google/gemini-3.1-pro-preview:batch","google/gemini-3.7-flash","google/gemini-3.7-flash:batch","google/gemini-3.8-flash","google/gemini-3.8-flash:batch","google/gemini-4-argon","google/gemini-4-argon:batch","google/gemini-4-carbon","google/gemini-4-carbon:batch","openai/gpt-5.1-codex","openai/gpt-5.1-codex-mini","openai/gpt-oss-120b","openai/gpt-oss-120b:batch","openai/gpt-oss-20b","openai/gpt-oss-20b:batch","stepfun/step-3.7-flash","x-ai/grok-4.5","~google/gemini-carbon-latest","~google/gemini-pro-latest"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-8",
          "name": "OpenRouter · low / high / max",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["baidu/ernie-light-dt-1.0-intl","deepseek/deepseek-v4-flash-0731","deepseek/deepseek-v4-flash-0731:batch","deepseek/deepseek-v4-flash-vision-exp","deepseek/deepseek-v4-pro-0813","deepseek/deepseek-v4.1-flash","deepseek/deepseek-v4.1-flash-1017","deepseek/deepseek-v4.1-flash-1017:batch","deepseek/deepseek-v4.1-flash-1017:tee","deepseek/deepseek-v4.1-flash:batch","fireworks/ember-1","moonshotai/kimi-k3","moonshotai/kimi-k3.1-pro","moonshotai/kimi-k3.1-pro:batch","moonshotai/kimi-k3:batch","~deepseek/deepseek-flash-latest","~deepseek/deepseek-flash-latest:tee","~deepseek/deepseek-pro-latest","~deepseek/deepseek-v4-flash-latest","~moonshotai/kimi-latest","~moonshotai/kimi-pro-latest"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-9",
          "name": "OpenRouter · Thinking Toggle",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["amazon/nova-2-lite-v1","anthropic/claude-haiku-4.5","anthropic/claude-haiku-4.5:batch","anthropic/claude-opus-4.1","anthropic/claude-opus-4.1:batch","anthropic/claude-opus-4.5","anthropic/claude-opus-4.5:batch","anthropic/claude-sonnet-4.5","bytedance-seed/seed-2-1-turbo","cohere/command-a-plus","deepseek/deepseek-chat-v3.1","deepseek/deepseek-v3.1-terminus","deepseek/deepseek-v3.2","deepseek/deepseek-v3.2-exp","elorian/glimpse","google/gemini-2.5-flash-lite","google/gemma-4-26b-a4b-it","google/gemma-4-26b-a4b-it:free","google/gemma-4-31b-it","google/gemma-4-31b-it:free","inclusionai/ling-3.0-flash","inclusionai/ling-3.0-flash-vl","inclusionai/ling-3.1-flash","inclusionai/ling-3.2-air","inclusionai/lingsante-3.1-air-vl","kt/midm-k-3.0-pro","minimax/minimax-m3","minimax/minimax-m3:batch","moonshotai/kimi-k2.5","moonshotai/kimi-k2.6","motif-technologies/motif-3","nousresearch/hermes-4-405b","nvidia/nemotron-3-nano-30b-a3b","nvidia/nemotron-3.5-lightning","nvidia/nemotron-3.5-lightning:free","nvidia/nemotron-3.5-super-vl","nvidia/nemotron-3.5-super-vl:free","perceptron/perceptron-mk1","prism-ml/ternary-bonsai-2-9b","qwen/qwen3-14b","qwen/qwen3-30b-a3b","qwen/qwen3-32b","qwen/qwen3.5-122b-a10b","qwen/qwen3.5-27b","qwen/qwen3.5-35b-a3b","qwen/qwen3.5-397b-a17b","qwen/qwen3.5-9b","qwen/qwen3.5-flash-02-23","qwen/qwen3.5-plus-02-15","qwen/qwen3.5-plus-20260420","qwen/qwen3.6-27b","qwen/qwen3.6-35b-a3b","qwen/qwen3.6-flash","qwen/qwen3.6-plus","qwen/qwen3.7-max","qwen/qwen3.7-plus","qwen/qwen3.7-plus:batch","rekaai/reka-edge","ricursiveai/ripple-65b-preview","tencent/hy4-flash","x-ai/grok-4.20","xiaomi/mimo-v2.6-flash","xiaomi/mimo-v2.6-flash-mopd","xiaomi/mimo-v2.6-pro","xiaomi/mimo-v2.6-pro-ultraspeed","z-ai/glm-4.5","z-ai/glm-4.5-air","z-ai/glm-4.5v","z-ai/glm-4.6","z-ai/glm-4.6v","z-ai/glm-4.7","z-ai/glm-4.7-flash","z-ai/glm-5","z-ai/glm-5-turbo","z-ai/glm-5.1","z-ai/glm-5v-turbo"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "toggle_only",
          "parameterLabel": "reasoning.enabled",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ]
        },
        {
          "id": "openrouter-public-10",
          "name": "OpenRouter · minimal / low / medium / high / xhigh / max",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["particle-ai/particle-1","particle-ai/particle-1:free","upstage/solar-mini-4-5","upstage/solar-pro-4-contributor","upstage/solar-pro4"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-11",
          "name": "OpenRouter · minimal / low / medium / high / max",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["thinkingmachines/inkling","thinkingmachines/inkling-2-mini","thinkingmachines/inkling-small","thinkingmachines/inkling-small:batch"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-12",
          "name": "OpenRouter · low / medium / xhigh",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["qwen/qwen3.8-27b","qwen/qwen3.8-27b:batch","radixark/daisyrose-27b"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-13",
          "name": "OpenRouter · low / medium / high",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["baidu/ernie-5.5-flash-preview:free","openai/gpt-5.1","openai/gpt-5.1:batch","x-ai/grok-4.3","x-ai/grok-4.3:batch"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-14",
          "name": "OpenRouter · minimal / low / medium / high / max · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["thinkingmachines/inkling-2-small"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-15",
          "name": "OpenRouter · minimal / low / medium / high / xhigh / max · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["meta/muse-ember","meta/muse-spark-1.3","meta/muse-spark-1.3-contributor","meta/muse-wonder"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-16",
          "name": "OpenRouter · low / high · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["google/gemini-omni-1.1-flash","google/gemini-omni-1.2-flash"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-17",
          "name": "OpenRouter · low / high",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["ibm-granite/granite-4.2-8b","tencent/hy3","tencent/hy4","tencent/hy4-preview"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-18",
          "name": "OpenRouter · low / medium / high / xhigh / max",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["anthropic/claude-haiku-5.5","anthropic/claude-haiku-5.5:batch","anthropic/claude-opus-4.7","anthropic/claude-opus-4.7:batch","anthropic/claude-opus-4.8","anthropic/claude-opus-4.8:batch","anthropic/claude-opus-5","anthropic/claude-opus-5:batch","anthropic/claude-sonnet-5","anthropic/claude-sonnet-5:batch","openai/gpt-5.6-cyber","openai/gpt-5.6-luna","openai/gpt-5.6-luna-pro","openai/gpt-5.6-luna-pro:batch","openai/gpt-5.6-luna:batch","openai/gpt-5.6-sol","openai/gpt-5.6-sol-pro","openai/gpt-5.6-sol-pro:batch","openai/gpt-5.6-sol:batch","openai/gpt-5.6-terra","openai/gpt-5.6-terra-pro","openai/gpt-5.6-terra-pro:batch","openai/gpt-5.6-terra:batch","openai/gpt-6-luna","openai/gpt-6-luna-pro","openai/gpt-6-luna-pro:batch","openai/gpt-6-luna:batch","openai/gpt-6-sol","openai/gpt-6-sol-pro","openai/gpt-6-sol-pro:batch","openai/gpt-6-sol:batch","openai/gpt-6.1-terra","openai/gpt-6.1-terra:batch","~anthropic/claude-haiku-latest","~openai/gpt-luna-latest","~openai/gpt-terra-latest"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-19",
          "name": "OpenRouter · minimal / high",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["google/gemini-3.1-flash-image","google/gemini-3.1-flash-image-preview","google/gemini-3.1-flash-lite-image","google/gemini-nano-banana-2.1"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-20",
          "name": "OpenRouter · high",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["mistralai/mistral-large-4-0","mistralai/mistral-medium-3-5","mistralai/mistral-medium-3-5:batch","mistralai/mistral-small-2603","mistralai/mistral-small-2603:batch","sakana/sakana-namazu"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-21",
          "name": "OpenRouter · minimal / low / medium / high",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["bytedance-seed/seed-2.0-lite","bytedance-seed/seed-2.0-mini","google/gemini-3-flash-preview","google/gemini-3-flash-preview:batch","google/gemini-3.1-flash-lite","google/gemini-3.1-flash-lite-preview","google/gemini-3.1-flash-lite:batch","perceptron/perceptron-mk1.5"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-22",
          "name": "OpenRouter · minimal / low / medium / high / xhigh · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["meta/muse-spark-1.1","meta/muse-spark-1.2","meta/muse-spark-1.2-contributor","qwen/qwen3.8-max-0902","qwen/qwen3.8-max-0902:batch","qwen/qwen3.8-max-prime"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-23",
          "name": "OpenRouter · Token Budget",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free","qwen/qwen3.7-flash","qwen/qwen3.8-flash","qwen/qwen3.8-omni-flash"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"budget-1024","label":"1024","path":"reasoning.max_tokens","value":1024},
            {"id":"budget-4096","label":"4096","path":"reasoning.max_tokens","value":4096},
            {"id":"budget-8192","label":"8192","path":"reasoning.max_tokens","value":8192}
          ]
        },
        {
          "id": "openrouter-public-24",
          "name": "OpenRouter · medium / xhigh",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["prism-ml/ternary-bonsai-2-27b"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-25",
          "name": "OpenRouter · high / xhigh / max · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["sakana/fugu-max","sakana/fugu-ultra","sakana/fugu-ultra-v2"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-26",
          "name": "OpenRouter · low / medium / xhigh · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["qwen/qwen3.8-2.4t-a95b"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-27",
          "name": "OpenRouter · minimal / low / medium / high · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["google/gemini-3.5-flash","google/gemini-3.5-flash-lite","google/gemini-3.5-flash-lite:batch","google/gemini-3.5-flash:batch","google/gemini-3.6-flash","google/gemini-3.6-flash:batch","openai/gpt-5","openai/gpt-5-mini","openai/gpt-5-mini:batch","openai/gpt-5-nano","openai/gpt-5-nano:batch","openai/gpt-5:batch"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "openrouter-public-28",
          "name": "OpenRouter · high / xhigh",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["deepseek/deepseek-v4-flash","deepseek/deepseek-v4-pro","z-ai/glm-5.2"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-29",
          "name": "OpenRouter · medium / high + Budget",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["nvidia/nemotron-3-ultra-550b-a55b","nvidia/nemotron-3-ultra-550b-a55b:free"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"budget-1024","label":"1024","path":"reasoning.max_tokens","value":1024},
            {"id":"budget-4096","label":"4096","path":"reasoning.max_tokens","value":4096},
            {"id":"budget-8192","label":"8192","path":"reasoning.max_tokens","value":8192}
          ]
        },
        {
          "id": "openrouter-public-30",
          "name": "OpenRouter · low / medium / high / xhigh",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["openai/gpt-5.2","openai/gpt-5.2:batch","openai/gpt-5.3-codex","openai/gpt-5.4","openai/gpt-5.4-image-2","openai/gpt-5.4-mini","openai/gpt-5.4-mini:batch","openai/gpt-5.4-nano","openai/gpt-5.4-nano:batch","openai/gpt-5.4:batch","openai/gpt-5.5","openai/gpt-5.5:batch","~openai/gpt-mini-latest"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-31",
          "name": "OpenRouter · medium / high / xhigh · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["openai/gpt-5.2-pro","openai/gpt-5.2-pro:batch","openai/gpt-5.4-pro","openai/gpt-5.4-pro:batch","openai/gpt-5.5-pro","openai/gpt-5.5-pro:batch"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "openrouter-public-32",
          "name": "OpenRouter · low / medium + Budget",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["nvidia/nemotron-3-super-120b-a12b"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"budget-1024","label":"1024","path":"reasoning.max_tokens","value":1024},
            {"id":"budget-4096","label":"4096","path":"reasoning.max_tokens","value":4096},
            {"id":"budget-8192","label":"8192","path":"reasoning.max_tokens","value":8192}
          ]
        },
        {
          "id": "openrouter-public-33",
          "name": "OpenRouter · low / medium / high / max",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["anthropic/claude-sonnet-4.6","anthropic/claude-sonnet-4.6:batch"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "openrouter-public-34",
          "name": "OpenRouter · low / medium / high / max + Budget",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["anthropic/claude-opus-4.6","anthropic/claude-opus-4.6:batch"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "enable": [
            {"path":"reasoning.enabled","value":true}
          ],
          "disable": [
            {"path":"reasoning.enabled","value":false}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"},
            {"id":"budget-1024","label":"1024","path":"reasoning.max_tokens","value":1024},
            {"id":"budget-4096","label":"4096","path":"reasoning.max_tokens","value":4096},
            {"id":"budget-8192","label":"8192","path":"reasoning.max_tokens","value":8192}
          ]
        },
        {
          "id": "openrouter-public-35",
          "name": "OpenRouter · high · Required",
          "providers": ["OPENROUTER"],
          "match": {"modelId": ["openai/gpt-5-pro","openai/gpt-5-pro:batch"], "endpointHost": ["openrouter.ai"], "endpointSuffix": ["/chat/completions"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"high","label":"high","value":"high"}
          ]
        }
        ]
        """.trimIndent(),
    )

    // OpenCode Console 与 Go 目录各自定义档位和请求协议。
    private fun code(): List<JSONObject> = parseRules(
        """
        [
        {
          "id": "opencode-console-1",
          "name": "DeepSeek V4.1 Flash · Chat Toggle",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["deepseek-v4.1-flash","opencode/deepseek-v4.1-flash","deepseek-v4.1-flash-free","opencode/deepseek-v4.1-flash-free"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-2",
          "name": "Claude Fable / Mythos / Opus 5.5",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["claude-fable-5","opencode/claude-fable-5","claude-fable-5-1","opencode/claude-fable-5-1","claude-fable-5-2","opencode/claude-fable-5-2","claude-opus-5-5","opencode/claude-opus-5-5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "output_config.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"medium","label":"medium","value":"medium","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"high","label":"high","value":"high","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"xhigh","label":"xhigh","value":"xhigh","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"max","label":"max","value":"max","actions":[{"path":"thinking.type","value":"adaptive"}]}
          ]
        },
        {
          "id": "opencode-console-3",
          "name": "Claude Haiku 4.5 · Token Budget",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["claude-haiku-4-5","opencode/claude-haiku-4-5","claude-sonnet-4-5","opencode/claude-sonnet-4-5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "thinking.budget_tokens",
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"1024","label":"1024","value":1024,"actions":[{"path":"thinking.type","value":"enabled"}]},
            {"id":"4096","label":"4096","value":4096,"actions":[{"path":"thinking.type","value":"enabled"}]},
            {"id":"8192","label":"8192","value":8192,"actions":[{"path":"thinking.type","value":"enabled"}]}
          ]
        },
        {
          "id": "opencode-console-4",
          "name": "Claude 4.7–5.5 · Optional Thinking",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["claude-haiku-5-5","opencode/claude-haiku-5-5","claude-opus-4-7","opencode/claude-opus-4-7","claude-opus-4-8","opencode/claude-opus-4-8","claude-opus-5","opencode/claude-opus-5","claude-sonnet-5","opencode/claude-sonnet-5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["claude-haiku-5-5","opencode-go/claude-haiku-5-5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "output_config.effort",
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"medium","label":"medium","value":"medium","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"high","label":"high","value":"high","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"xhigh","label":"xhigh","value":"xhigh","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"max","label":"max","value":"max","actions":[{"path":"thinking.type","value":"adaptive"}]}
          ]
        },
        {
          "id": "opencode-console-5",
          "name": "Claude Opus 4.5 · Budget / Effort",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["claude-opus-4-5","opencode/claude-opus-4-5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "thinking.budget_tokens",
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"1024","label":"1024","value":1024,"actions":[{"path":"thinking.type","value":"enabled"}]},
            {"id":"4096","label":"4096","value":4096,"actions":[{"path":"thinking.type","value":"enabled"}]},
            {"id":"8192","label":"8192","value":8192,"actions":[{"path":"thinking.type","value":"enabled"}]},
            {"id":"effort-low","label":"Effort · low","value":1024,"actions":[{"path":"thinking.type","value":"enabled"},{"path":"output_config.effort","value":"low"}]},
            {"id":"effort-medium","label":"Effort · medium","value":1024,"actions":[{"path":"thinking.type","value":"enabled"},{"path":"output_config.effort","value":"medium"}]},
            {"id":"effort-high","label":"Effort · high","value":1024,"actions":[{"path":"thinking.type","value":"enabled"},{"path":"output_config.effort","value":"high"}]}
          ]
        },
        {
          "id": "opencode-console-6",
          "name": "Claude Opus / Sonnet 4.6 · Budget / Effort",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["claude-opus-4-6","opencode/claude-opus-4-6","claude-sonnet-4-6","opencode/claude-sonnet-4-6"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "output_config.effort",
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"medium","label":"medium","value":"medium","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"high","label":"high","value":"high","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"max","label":"max","value":"max","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"budget-1024","label":"1024","actions":[{"path":"thinking.type","value":"enabled"},{"path":"thinking.budget_tokens","value":1024}]},
            {"id":"budget-4096","label":"4096","actions":[{"path":"thinking.type","value":"enabled"},{"path":"thinking.budget_tokens","value":4096}]},
            {"id":"budget-8192","label":"8192","actions":[{"path":"thinking.type","value":"enabled"},{"path":"thinking.budget_tokens","value":8192}]}
          ]
        },
        {
          "id": "opencode-console-7",
          "name": "Claude Sonnet 5.5 · Between Tools",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["claude-sonnet-5-5","opencode/claude-sonnet-5-5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "output_config.effort",
          "disable": [
            {"path":"thinking.type","value":"between_tools"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"medium","label":"medium","value":"medium","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"high","label":"high","value":"high","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"xhigh","label":"xhigh","value":"xhigh","actions":[{"path":"thinking.type","value":"adaptive"}]},
            {"id":"max","label":"max","value":"max","actions":[{"path":"thinking.type","value":"adaptive"}]}
          ]
        },
        {
          "id": "opencode-console-8",
          "name": "DeepSeek V4 Pro · Chat Toggle",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["deepseek-v4-pro","opencode/deepseek-v4-pro"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "enable": [
            {"path":"thinking.type","value":"enabled"}
          ],
          "disable": [
            {"path":"thinking.type","value":"disabled"}
          ],
          "options": [
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-9",
          "name": "Gemini 3.5 Flash / Lite · MINIMAL–HIGH",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gemini-3.5-flash","opencode/gemini-3.5-flash","gemini-3.5-flash-lite","opencode/gemini-3.5-flash-lite","gemini-3.6-flash","opencode/gemini-3.6-flash"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "thinkingConfig.thinkingLevel",
          "required": true,
          "enable": [
            {"path":"thinkingConfig.includeThoughts","value":true}
          ],
          "options": [
            {"id":"MINIMAL","label":"MINIMAL","value":"MINIMAL"},
            {"id":"LOW","label":"LOW","value":"LOW"},
            {"id":"MEDIUM","label":"MEDIUM","value":"MEDIUM"},
            {"id":"HIGH","label":"HIGH","value":"HIGH"}
          ]
        },
        {
          "id": "opencode-console-10",
          "name": "Gemini 3.x / 4 · LOW / MEDIUM / HIGH",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gemini-3.7-flash","opencode/gemini-3.7-flash","gemini-3.8-flash","opencode/gemini-3.8-flash","gemini-4-argon","opencode/gemini-4-argon","gemini-4-carbon","opencode/gemini-4-carbon"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["gemini-4-argon","opencode-go/gemini-4-argon"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "thinkingConfig.thinkingLevel",
          "required": true,
          "enable": [
            {"path":"thinkingConfig.includeThoughts","value":true}
          ],
          "options": [
            {"id":"LOW","label":"LOW","value":"LOW"},
            {"id":"MEDIUM","label":"MEDIUM","value":"MEDIUM"},
            {"id":"HIGH","label":"HIGH","value":"HIGH"}
          ]
        },
        {
          "id": "opencode-console-11",
          "name": "GLM / Kimi / DeepSeek · low / high / max",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["glm-5.3","opencode/glm-5.3","glm-5.3-flash","opencode/glm-5.3-flash","kimi-k3.1-pro","opencode/kimi-k3.1-pro"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["deepseek-v4.1-flash","opencode-go/deepseek-v4.1-flash","glm-5.3","opencode-go/glm-5.3","glm-5.3-flash","opencode-go/glm-5.3-flash","glm-5.4","opencode-go/glm-5.4","kimi-k3.1-pro","opencode-go/kimi-k3.1-pro"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-12",
          "name": "GPT-5 / nano · minimal–high",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-5","opencode/gpt-5","gpt-5-nano","opencode/gpt-5-nano"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "opencode-console-13",
          "name": "GPT-5 / 5.1 Codex · Grok 4.5",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-5-codex","opencode/gpt-5-codex","gpt-5.1-codex","opencode/gpt-5.1-codex","gpt-5.1-codex-mini","opencode/gpt-5.1-codex-mini","grok-4.5","opencode/grok-4.5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "opencode-console-14",
          "name": "GPT-5.1 · Optional Thinking",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-5.1","opencode/gpt-5.1"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "disable": [
            {"path":"reasoning.effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "opencode-console-15",
          "name": "GPT Codex / Grok 4.7 · low–xhigh",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-5.1-codex-max","opencode/gpt-5.1-codex-max","gpt-5.2-codex","opencode/gpt-5.2-codex","gpt-5.3-codex-spark","opencode/gpt-5.3-codex-spark","grok-4.6","opencode/grok-4.6","grok-4.7","opencode/grok-4.7"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["grok-4.7","opencode-go/grok-4.7"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "opencode-console-16",
          "name": "GPT-5.2 / 5.4 / 5.5 · Optional Thinking",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-5.2","opencode/gpt-5.2","gpt-5.3-codex","opencode/gpt-5.3-codex","gpt-5.4","opencode/gpt-5.4","gpt-5.4-mini","opencode/gpt-5.4-mini","gpt-5.4-nano","opencode/gpt-5.4-nano","gpt-5.5","opencode/gpt-5.5"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "disable": [
            {"path":"reasoning.effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "opencode-console-17",
          "name": "GPT-5.4 / 5.5 Pro · medium–xhigh",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-5.4-pro","opencode/gpt-5.4-pro","gpt-5.5-pro","opencode/gpt-5.5-pro"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "opencode-console-18",
          "name": "GPT-5.6 / GPT-6 · Optional Thinking",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-5.6-luna","opencode/gpt-5.6-luna","gpt-5.6-sol","opencode/gpt-5.6-sol","gpt-5.6-terra","opencode/gpt-5.6-terra","gpt-6-luna","opencode/gpt-6-luna","gpt-6-sol","opencode/gpt-6-sol"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["gpt-5.6-luna","opencode-go/gpt-5.6-luna","gpt-6-luna","opencode-go/gpt-6-luna"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "disable": [
            {"path":"reasoning.effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-19",
          "name": "GPT-6 Astra / Sol · Required Thinking",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gpt-6-astra","opencode/gpt-6-astra","gpt-6.1-sol","opencode/gpt-6.1-sol","gpt-6.2-astra","opencode/gpt-6.2-astra","gpt-6.2-sol","opencode/gpt-6.2-sol"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-20",
          "name": "Grok Build 0.1",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["grok-build-0.1","opencode/grok-build-0.1"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "toggle_only",
          "parameterLabel": "reasoning.effort",
          "required": true
        },
        {
          "id": "opencode-console-21",
          "name": "Kimi K3 · Console",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["kimi-k3","opencode/kimi-k3"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-22",
          "name": "Muse Spark · minimal–xhigh",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["muse-spark-1.2","opencode/muse-spark-1.2","muse-spark-1.3","opencode/muse-spark-1.3"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["muse-spark-1.2-contributor","opencode-go/muse-spark-1.2-contributor","muse-spark-1.3-contributor","opencode-go/muse-spark-1.3-contributor"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "opencode-console-23",
          "name": "Muse Ember · minimal–max",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["muse-ember-1.0","opencode/muse-ember-1.0","muse-wonder-1.0","opencode/muse-wonder-1.0"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-24",
          "name": "HY4 / Mistral · high",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["hy4-flash-free","opencode/hy4-flash-free","mistral-large-4","opencode/mistral-large-4"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["hy4","opencode-go/hy4","hy4-flash","opencode-go/hy4-flash","hy4-preview","opencode-go/hy4-preview"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "opencode-console-25",
          "name": "Qwen3.8 Max · Console",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["qwen3.8-max","opencode/qwen3.8-max"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "opencode-console-26",
          "name": "Flint / Beam / MiniMax · low–max",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["flint-40b-free","opencode/flint-40b-free"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "alternativeMatches": [
            {"modelId": ["beam-contributor","opencode-go/beam-contributor","minimax-m3.1-flash","opencode-go/minimax-m3.1-flash","minimax-m4","opencode-go/minimax-m4"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]}
          ],
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-27",
          "name": "Nemotron 3.5 Super VL",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["nemotron-3.5-super-vl-free","opencode/nemotron-3.5-super-vl-free"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        },
        {
          "id": "opencode-console-28",
          "name": "Gemini 4 Neon / Hydrogen",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["gemini-4-hydrogen","opencode/gemini-4-hydrogen","gemini-4-neon","opencode/gemini-4-neon"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "thinkingConfig.thinkingLevel",
          "required": true,
          "enable": [
            {"path":"thinkingConfig.includeThoughts","value":true}
          ],
          "options": [
            {"id":"LOW","label":"LOW","value":"LOW"},
            {"id":"MEDIUM","label":"MEDIUM","value":"MEDIUM"},
            {"id":"HIGH","label":"HIGH","value":"HIGH"},
            {"id":"XHIGH","label":"XHIGH","value":"XHIGH"}
          ]
        },
        {
          "id": "opencode-console-29",
          "name": "Seaglass Alpha",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["seaglass-alpha-free","opencode/seaglass-alpha-free"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"minimal","label":"minimal","value":"minimal"},
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-30",
          "name": "SubQ Savant 1.4",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["subq-savant-1.4-free","opencode/subq-savant-1.4-free"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-console-31",
          "name": "Tinsel Alpha",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["tinsel-alpha-free","opencode/tinsel-alpha-free"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen","/zen/v1","/inference","/inference/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "options": [
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-go-2",
          "name": "DeepSeek V4 Pro · Go",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["deepseek-v4-pro","opencode-go/deepseek-v4-pro"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"high","label":"high","value":"high"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "opencode-go-7",
          "name": "HY3 · Go",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["hy3","opencode-go/hy3"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "disable": [
            {"path":"reasoning_effort","value":"none"}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"high","label":"high","value":"high"}
          ]
        },
        {
          "id": "opencode-go-9",
          "name": "Kimi K3 · Go",
          "providers": ["OPENCODE"],
          "match": {"modelId": ["kimi-k3","opencode-go/kimi-k3"], "endpointHost": ["opencode.ai"], "endpointSuffix": ["/zen/go","/zen/go/v1","/inference/go","/inference/go/v1"]},
          "control": "levels",
          "parameterLabel": "reasoning_effort",
          "required": true,
          "options": [
            {"id":"max","label":"max","value":"max"}
          ]
        }
        ]
        """.trimIndent(),
    )

    // Codex 官方客户端公开目录中的 reasoning 档位。
    private fun codex(): List<JSONObject> = parseRules(
        """
        [
        {
          "id": "codex-public-1",
          "name": "GPT-5.6 / GPT-6 · ultra",
          "providers": ["OPENAI_CODEX"],
          "match": {"modelId": ["gpt-5.6-sol","gpt-5.6-sol-fast","gpt-5.6-terra","gpt-5.6-terra-fast","gpt-6-astra","gpt-6-astra-fast","gpt-6-sol","gpt-6-sol-fast","gpt-6.1-sol","gpt-6.1-sol-fast","gpt-6.1-terra","gpt-6.1-terra-fast","gpt-6.2-astra","gpt-6.2-astra-fast","gpt-6.2-sol","gpt-6.2-sol-fast"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "enable": [
            {"path":"reasoning.summary","value":"auto"},
            {"path":"include","value":["reasoning.encrypted_content"]}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"},
            {"id":"ultra","label":"ultra","value":"ultra"}
          ]
        },
        {
          "id": "codex-public-2",
          "name": "GPT-5.6 Luna / GPT-6 Luna · max",
          "providers": ["OPENAI_CODEX"],
          "match": {"modelId": ["gpt-5.6-luna","gpt-5.6-luna-fast","gpt-6-luna","gpt-6-luna-fast"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "enable": [
            {"path":"reasoning.summary","value":"auto"},
            {"path":"include","value":["reasoning.encrypted_content"]}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"},
            {"id":"max","label":"max","value":"max"}
          ]
        },
        {
          "id": "codex-public-3",
          "name": "GPT-5.5 · xhigh",
          "providers": ["OPENAI_CODEX"],
          "match": {"modelId": ["gpt-5.5","gpt-5.5-fast"]},
          "control": "levels",
          "parameterLabel": "reasoning.effort",
          "required": true,
          "enable": [
            {"path":"reasoning.summary","value":"auto"},
            {"path":"include","value":["reasoning.encrypted_content"]}
          ],
          "options": [
            {"id":"low","label":"low","value":"low"},
            {"id":"medium","label":"medium","value":"medium"},
            {"id":"high","label":"high","value":"high"},
            {"id":"xhigh","label":"xhigh","value":"xhigh"}
          ]
        }
        ]
        """.trimIndent(),
    )
}
