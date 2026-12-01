---
fork: https://github.com/3316891527/Operit
branch: fix/tool-call-xml-and-proxy-params
status: 已整合 #291，候选验证待 CI
---

# 工具调用 XML 转义收口与代理参数规范化

## 问题背景

旧版本存在十余处各自维护的 XML 转义与反转义实现，其中工具调用提取与渲染路径把 `&amp;` 放在 `&quot;` 和 `&apos;` 之前解码，导致参数中包含 `&amp;quot;` 的合法命令被二次解码成裸引号而触发 JSON 解析失败。同时历史回放把 `package_proxy` 的 `params` 参数写成字符串，而流式转换器在遇到非标准 JSON 转义符时会直接吞掉反斜杠。

## 本次修改范围

- 在核心协议层新增单一真源 [XmlEscaper](../../../../app/src/main/java/com/ai/assistance/operit/core/chat/protocol/XmlEscaper.kt)，反转义采用单遍正则匹配 `&lt;`、`&gt;`、`&quot;`、`&apos;` 与 `&amp;`，并清理工具执行器、消息模型编解码、媒体链接读写、模型提供方与界面渲染组件中的重复实现与死代码。

- 在 [StreamingJsonXmlConverter](../../../../app/src/main/java/com/ai/assistance/operit/core/chat/protocol/StreamingJsonXmlConverter.kt) 中保留未知反斜杠转义序列和非法 Unicode 转义原文，避免静默改写 shell 或正则表达式。

- 在 [StructuredToolCallBridge](../../../../app/src/main/java/com/ai/assistance/operit/api/chat/protocol/StructuredToolCallBridge.kt) 中统一历史工具调用参数解析，将 `package_proxy` 与 `proxy` 的合法 `params` 对象还原为 `JSONObject` 以对齐工具定义和代理封装路径，同时补齐 `args` 与 `input` 字段归一化并收口 OpenAI 与 Mistral 的重复解析代码。

- 在 [ToolDisplayComponents](../../../../app/src/main/java/com/ai/assistance/operit/ui/features/conversation/chat/modules/messages/rendering/ToolDisplayComponents.kt) 中停止对未加外层引号的 JSON 参数正文全局剥离转义引号，将 [EnhancedAIService](../../../../app/src/main/java/com/ai/assistance/operit/api/chat/EnhancedAIService.kt) 的截断修复抽离到 [TruncatedToolRoundRepair](../../../../app/src/main/java/com/ai/assistance/operit/api/chat/TruncatedToolRoundRepair.kt)。

- 合入 #291 时让截断检测复用 [ToolCallMarkup](../../../../app/src/main/java/com/ai/assistance/operit/core/chat/protocol/ToolCallMarkup.kt) 的正文扫描。Markdown 行内代码、代码围栏与普通正文中的无名完整起始标签保持原文。同轮真实调用照常执行，流末尾真正截断的工具调用仍可进入修复流程。

## 预期结果

工具调用执行与界面展示不再因 `&amp;quot;` 二次解码或错误剥离 `\"` 而失败，多轮对话历史中代理工具的 `params` 类型保持一致，流式与历史解析链路收敛到单一所有权位置。

## 原 PR #294 的验证记录

贡献者记录了本地修改与目标 JVM 单元测试（64 个协议/工具/Provider 相关套件共 420 项用例全部通过）、`compileDebugAndroidTestKotlin` / `:app:assembleDebugAndroidTest` 编译、`check_distribution.py`（18 项）、开启 `-Poperit.bundleProjectResources=true` 的 `:app:assembleDebug`（生成 `com.ai.assistance.operit.debug`，`versionCode=88`、`versionName=2.0.0`，内置 30 个 `.js` 工具包与 193 个模板文件），并已在 REDMI K90 Pro Max 上完成实机验收：冷启动与 `ToolPkg` 30 个内置包零错误就绪，连接 PC Magpie 网关（`ai-studio/gemini-4-hydrogen`）成功跑通 3 并发 `use_package`、多轮 `package_proxy` 历史回放，以及同轮并发 `visit_web` + `package_proxy`（`super_admin:shell` 携带双引号、`&quot;` 与 `\x27` 成功执行并汇总，全程无工具报错或 JSON 泄漏）；`index=0` 代理优先与 XML 字面 `&amp;quot;` 边界已由 JVM 单测覆盖，`androidTest` 真机装包因 HyperOS USB 安装确认框暂未执行。
