# 缺陷、崩溃与性能修复

- [Token 统计样本与来源覆盖](token-stats-sample-coverage/index.md)

- [Token 统计运行质量、计价与配置显示修补](token-statistics-quality-pricing/index.md)

- [硅基流动音频格式、请求重试与临时错误显示](voice-input-audio-retry/index.md)

修复既有行为、兼容性、崩溃和资源开销问题。

[返回 TODO 总览](../README.md)

## 计划索引
- [降低异步 JavaScript 工具结果的回传峰值](js-tool-result-serialization-memory/index.md)

- [文件日志 OOM 与队列积压](log-writer-backpressure/index.md)

- [个人化唤醒与 ToolPkg 高频调用的堆分配](reported-heap-pressure/index.md)
- [个人化唤醒 VAD 资源释放与帧分配](personal-wake-vad-memory/index.md)
- [外部存储文本打开路径](workspace-external-text-open/index.md)
- [编辑器滚动指示条显示和长度](workspace-editor-scrollbar/index.md)
- [主题源码可读性与制作资料更新](theme-source-authoring-refresh/index.md)
- [返回流式对话时工具块反复展开](chat-tool-collapse-on-return/index.md)
- [工具组批量挂载时的主线程工作](tool-group-render-burst/index.md)
- [冷启动首批会话消息](chat-startup-first-message/index.md)

- [文本编辑器首帧和滚动绘制](workspace-editor-first-paint/index.md)

- [工具标签示例导致旧会话持续返回 400](tool-history-invalid-names/index.md)

- [插入消息后的气泡显示积压](steered-stream-display-backlog/index.md)

- [刷新模型列表后保留所选模型](preserve-model-selection/index.md)
- [角色卡模型索引偏好类型修复](character-card-numeric-preferences/index.md)
- [只记录当前对话绑定的工作区](workspace-write-monitor-lock/index.md)
- [Waifu 头像对齐回复正文](waifu-avatar-body-alignment/index.md)

- [工作区文件列表的大文件大小显示](workspace-file-size-units/index.md)

- [总结完成后的自动续聊交接](summary-auto-continuation/index.md)

- [Waifu 连续过程分段与无气泡展示](waifu-continuous-process/index.md)
- [不支持的思考档位保存导致崩溃](thinking-option-crash/index.md)
- [快照导入后重绑主题脚本](snapshot-theme-script-paths/index.md)
- [总结后子代理消息恢复导致长会话 OOM](subagent-summary-message-loop/index.md)

- [子代理预览版窗口与工具展示修复](subagent-preview-window/index.md)

- [超级管理员 Shell 独立执行与卡住调查](shell-command-isolation/index.md)
- [聊天记录导入的消息级内存优化](chat-import-memory/index.md)
- [上游小修复同步与输入框玻璃预览](upstream-small-fixes/index.md)

- [正式构建的 Kotlin Gradle 脚本 Lint 崩溃](release-lint-kotlin-script/index.md)
- [新建对话入场动画请求生命周期修复](new-chat-intro-lifecycle/index.md)
- [市场与角色卡页面主题文字和菜单统一](market-character-theme/index.md)

- [OpenAI 绘图资源更新一致性](openai-draw-resource-updates/index.md)

- [提示词编辑状态与更新下载来源适配](prompt-editing-and-update-sources/index.md)
- [Code Runner 运行隔离与命令收尾](code-runner-execution-isolation/index.md)

- [密钥池错误的实际请求范围](key-pool-error-scope/index.md)

- [工作区复制内存与文件操作进度](workspace-copy-streaming-progress/index.md)

- [流式气泡停更修复](streaming-bubble-freeze/index.md)
- [提示、插件配置入口与 Waifu 首次展示](ux-stream-ui-followup/index.md)
- [语音条 WebView 挂载焦点修复](toolpkg-webview-focus/index.md) · `toolpkg-webview-focus`

- [包管理四标签等宽铺满](package-tabs-full-width/index.md)

- [流式协议元数据隐藏](streaming-protocol-meta/index.md) · `streaming-protocol-meta`
- [历史摘要协议负载过滤](summary-protocol-meta/index.md) · `summary-protocol-meta`
- [模型上下文协议手动启动与元数据兼容](mcp-manual-start/index.md) · `mcp-manual-start`
- [界面与媒体交互修复](interface-media-polish/index.md) · `interface-media-polish`

- [Antigravity OAuth 修复、移除 Vertex AI 登录与指纹伪装](antigravity_oauth_repair_20260928/index.md) · `antigravity_oauth_repair_20260928`
- [API Key 首次引导修复](api_key_onboarding/index.md) · `api_key_onboarding`
- [Calculator Qualified API Repair](calculator_qualified_api_repair_20260809/index.md) · `calculator_qualified_api_repair_20260809`
- [聊天角色卡 UUID 绑定回退](character_card_uuid_binding_rollback_20260805/index.md) · `character_card_uuid_binding_rollback_20260805`
- [会话删除状态与锁定提示修复](chat-delete-state/index.md) · `chat-delete-state`
- [聊天历史加载与分块渲染性能](chat-history-render-performance/index.md) · `chat-history-render-performance`
- [长聊天卡片的单层滚动渲染](chat-single-scroll/index.md) · `chat-single-scroll`
- [会话累计 Token 统计恢复](chat-token-stat-restoration/index.md) · `chat-token-stat-restoration`
- [超大聊天消息读取修复](chat_large_message_io_20260806/index.md) · `chat_large_message_io_20260806`
- [Claude 工具结果配对修复](claude_tool_result_pairing_repair_20260907/index.md) · `claude_tool_result_pairing_repair_20260907`
- [Codex Auth Keystore Restore Crash](codex_auth_keystore_restore_20260904/index.md) · `codex_auth_keystore_restore_20260904`
- [崩溃报告自动换行开关反馈](crash-report-wrap-feedback/index.md)
- [DeepSeek Responses Reasoning Replay](deepseek_responses_reasoning_replay_20260907/index.md) · `deepseek_responses_reasoning_replay_20260907`
- [悬浮窗 NaN 崩溃修复](floating_window_nan_crash_20260917/index.md) · `floating_window_nan_crash_20260917`
- [悬浮聊天窗口的几何更新去重](floating-window-redundant-layout/index.md)
- [Gemini tool history and thinking repair](gemini_tool_history_and_thinking_repair_20260907/index.md) · `gemini_tool_history_and_thinking_repair_20260907`
- [GitHub 登录浏览器选择](github_login_browser_choice_20260801/index.md) · `github_login_browser_choice_20260801`
- [GitHub OAuth Broker](github_oauth_broker/index.md) · `github_oauth_broker`
- [GitHub OAuth Completion Delivery](github_oauth_completion_delivery/index.md) · `github_oauth_completion_delivery`
- [中断回合统计修复](issue-741-interrupted-turn-stats/index.md) · `issue-741-interrupted-turn-stats`
- [Issue 853 待发送消息队列](issue-853-pending-message-queue/index.md) · `issue-853-pending-message-queue`
- [Issue 854 Android 16 前台通知](issue-854-android16-foreground-notification/index.md) · `issue-854-android16-foreground-notification`
- [Issue 858 MCP 工具参数完整性](issue-858-mcp-tool-argument-integrity/index.md) · `issue-858-mcp-tool-argument-integrity`
- [Issue 767 头像配置持久化修复](issue_767_avatar_config_persistence/index.md) · `issue_767_avatar_config_persistence`
- [Issue 782 Theme Editor Drafts](issue_782_theme_editor_drafts/index.md) · `issue_782_theme_editor_drafts`
- [Issue 782 Character Theme Persistence](issue_782_theme_persistence/index.md) · `issue_782_theme_persistence`
- [Issue 782 Theme Runtime Snapshot](issue_782_theme_runtime_snapshot/index.md) · `issue_782_theme_runtime_snapshot`
- [Issue 842 Gemini 思考参数传递](issue_842_gemini_thinking_config/index.md) · `issue_842_gemini_thinking_config`
- [QuickJS 执行上下文生命周期](js_engine_lifecycle_20260801/index.md) · `js_engine_lifecycle_20260801`
- [Kotlin 与 TypeScript 桥接接口对齐](kt_ts_bridge_alignment_20260809/index.md) · `kt_ts_bridge_alignment_20260809`
- [长会话发送前性能优化](long-history-send-cost/index.md) · `long-history-send-cost`
- [Incremental Private Publisher Projection](market_private_publisher_incremental_20260728/index.md) · `market_private_publisher_incremental_20260728`
- [Marketplace client-version compatibility](market_version_compatibility_20260805/index.md) · `market_version_compatibility_20260805`
- [市场版本范围下载状态](market_version_download_state/index.md) · `market_version_download_state`
- [记忆工作台选择器与默认空间删除状态](memory-workbench-selectors/index.md)
- [记忆检索相关性与诊断（#1320）](memory-search-1320/01-relevance-and-diagnostics.md) · `memory-search-1320`
- [降低本地记忆搜索的实体加载峰值](memory-search-bounded-materialization/index.md)
- [额外信息注入并发时限](message_insert_parallel_deadline_20260808/index.md) · `message_insert_parallel_deadline_20260808`
- [模型配置默认启用 Tool Call](model_tool_call_default_20260807/index.md) · `model_tool_call_default_20260807`
- [工作流并发、总结与语音条内存排查](oom-workflow-audio/index.md) · `oom-workflow-audio`
- [OpenCode provider current requirements](opencode_provider_current_requirements_20260907/index.md) · `opencode_provider_current_requirements_20260907`
- [工具结果按调用顺序输出](ordered-tool-results/index.md) · `ordered-tool-results`
- [Phone Orientation Layout](phone_orientation_layout_860/index.md) · `phone_orientation_layout_860`
- [插件页面生命周期与聊天草稿](plugin-page-lifecycle-and-drafts/index.md) · `plugin-page-lifecycle-and-drafts`
- [断网中断消息保留修复](preserve_interrupted_ai_output_20260814/index.md) · `preserve_interrupted_ai_output_20260814`
- [Publish Asset Source Selector](publish_asset_source_selector_20260729/index.md) · `publish_asset_source_selector_20260729`
- [移除内置表情与恢复默认](remove-builtin-emoji/index.md) · `remove-builtin-emoji`
- [预编译删除思考正则](remove_thinking_regex_anr_20260913/index.md) · `remove_thinking_regex_anr_20260913`
- [替换资源后的私有文件清理](replaced-resource-cleanup/index.md) · `replaced-resource-cleanup`
- [总结请求的实时进度与错误提示](summary-retry-notices/index.md)
- [请求终止错误传播与重试规则](request-error-feedback/index.md) · `request-error-feedback`
- [重试状态与显示设置转场修复](retry-status-settings-transition/index.md) · `retry-status-settings-transition`
- [设置页提醒与协议阅读显示修复](settings-display-feedback/index.md) · `settings-display-feedback`
- [共享流异常收尾契约](shared_stream_failure_observation_20260824/index.md) · `shared_stream_failure_observation_20260824`
- [原始快照导入自动恢复媒体引用](snapshot_media_restore/index.md) · `snapshot_media_restore`
- [Streaming Markdown Cache Invalidation](stream_markdown_cache_invalidation_20260729/index.md) · `stream_markdown_cache_invalidation_20260729`
- [终端与离线资源紧急修复](terminal-resource-hotfix/index.md) · `terminal-resource-hotfix`
- [终端异常退出后的会话回收](terminal_session_auto_recovery_20260808/index.md) · `terminal_session_auto_recovery_20260808`
- [思考 token 边界](thinking-token-boundary/index.md) · `thinking-token-boundary`
- [Third-Party Market Content Updates](third_party_market_content_updates_20260816/index.md) · `third_party_market_content_updates_20260816`
- [Token 统计 Long 迁移](token_statistics_long_20260801/index.md) · `token_statistics_long_20260801`
- [Token Statistics Activity Refresh](token_stats_activity_refresh_20260816/index.md) · `token_stats_activity_refresh_20260816`
- [Token Statistics Legacy Cache Write Semantics](token_stats_legacy_cache_write_20260821/index.md) · `token_stats_legacy_cache_write_20260821`
- [Token Statistics Legacy Identity Runtime Repair](token_stats_legacy_identity_runtime_20260821/index.md) · `token_stats_legacy_identity_runtime_20260821`
- [Token Statistics Mode And Range Linkage](token_stats_mode_range_linkage_20260822/index.md) · `token_stats_mode_range_linkage_20260822`
- [Restore Token Statistics Migration](token_stats_restore_20260821/index.md) · `token_stats_restore_20260821`
- [Token Statistics Success-Only Cleanup](token_stats_success_only_20260816/index.md) · `token_stats_success_only_20260816`
- [工具结果正文与卡片边界](tool-result-content/index.md) · `tool-result-content`
- [工具结果按调用独立限制](tool-result-per-call-limit_20260909/index.md) · `tool-result-per-call-limit_20260909`
- [工具结果大字符串 OOM 定点修复](tool-result-string-oom/index.md) · `tool-result-string-oom`
- [ToolPkg toolCall dispatch repair](toolpkg_api_version_and_toolcall_repair_20260907/index.md) · `toolpkg_api_version_and_toolcall_repair_20260907`
- [ToolPkg 引擎超时与生命周期修复](toolpkg_engine_timeout/index.md) · `toolpkg_engine_timeout`
- [ToolPkg Hook Timeout Toast](toolpkg_hook_timeout_toast_20260807/index.md) · `toolpkg_hook_timeout_toast_20260807`
- [ToolPkg 发布处理](toolpkg_publish_provenance_20260729/index.md) · `toolpkg_publish_provenance_20260729`
- [未匹配工具历史修复](unmatched_tool_history_20260908/index.md) · `unmatched_tool_history_20260908`
- [变体消息持久化事件修复](variant_message_persisted_event_20260908/index.md) · `variant_message_persisted_event_20260908`
- [Weather injection timeout](weather_injection_timeout_20260805/index.md) · `weather_injection_timeout_20260805`
- [工作流启动前异常状态](workflow_pre_execution_failure_status/index.md) · `workflow_pre_execution_failure_status`
- [Workflow Runtime Initialization](workflow_runtime_init_20260731/index.md) · `workflow_runtime_init_20260731`
- [工作流存储稳定性](workflow_storage_stability_20260828/index.md) · `workflow_storage_stability_20260828`
- [工作流定时执行](workflow-scheduling/index.md) · `workflow-scheduling`

- [包工具 JSON 参数诊断](package-proxy-json-diagnostics/index.md)
- [A2UI 编译说明与消息投递](a2ui-generation-delivery/index.md)
- [多工具交错参数完整性](interleaved-tool-call-arguments/index.md)

- [终端非零退出码统一判为失败](terminal-nonzero-exit/index.md)

- [use_package 激活失败状态](use-package-result/index.md)

- [应用升级保留外置扩展安装](upgrade-package-preservation/index.md)

- [GitHub 工具包保留终端失败输出](github-terminal-result/index.md)
- [对话历史长列表滚动重叠](history-scroll-placement/index.md)
- [移植 DSL 与设置页滚动状态修复](scroll-state-preservation/index.md)
- [保留消息复制预览选区与滚动位置](copy-preview-state/index.md)
- [修复浏览器 ref 点击的 WebView 线程访问](browser-ref-main-thread/index.md)

- [工具失败说明去重](tool-error-deduplication/index.md)

- [离线语音试听回调崩溃](offline-tts-callback/index.md)

- [文字描边输入与显示一致性](theme-text-stroke-consistency/index.md)

- [模型服务缓存与持久化配置一致性](model-service-cache-refresh/index.md)
- [BLE 写入属性、MTU 分片与会话串行化](ble-write-properties-and-mtu/index.md)

- [世界书管理界面 IPC 生命周期](worldbook-ui-ipc-registration/index.md)
- [清理统计列表中的已删除配置](hide-deleted-configuration-usage/index.md)
- [Activity 重建保留页面与返回栈](retain-navigation-on-recreation/index.md)
- [插件更新过程与结果反馈](extension-update-feedback/index.md)
- [插件文字主题色、复制预览自动滚动与 A2UI 即时渲染](theme-copy-a2ui-stream/index.md) · `fix/theme-copy-a2ui-stream`
- [协议标签与流式停更的行内代码边界修复](stream-meta-live-refresh/index.md)
- [内置浏览器浮窗内容递归](browser-overlay-content-recursion/index.md)
- [工作区交互与聊天导入内存优化](workspace-review-and-chat-import/index.md)
- [终端文件变化采集与来源](terminal-file-observation/index.md)
- [子代理最终报告补写与产出保留](subagent-final-report-recovery/index.md)

- [终端观察基线内存优化](terminal-baseline-memory/index.md)
- [大任务操作历史的增量存储与有界提交](workspace-history-memory/index.md)

- [解除文件监控对工具与目录浏览的阻塞](monitor-tool-blocking/index.md)

- [过程块的执行阶段与回复用时](tool-block-execution/index.md)
- [工具执行中的实时耗时](live-tool-execution-timing/index.md)

- [工具调用 XML 转义收口与代理参数规范化](tool-call-xml-and-proxy-params/index.md) · `fix/tool-call-xml-and-proxy-params`

- [包创作技能安装修复](plugin-creator-skill-setup/index.md)
- [请求逐次结果与错误明细](token-request-attempt-outcomes/index.md)：重试失败单列、已有本地错误分类、持久化迁移与请求详情。

- [包创作技能下载字节错位](skill-install-range-download/index.md)
- [自定义主题占位符与输入焦点](theme-input-placeholder-focus/index.md)
