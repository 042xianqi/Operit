# 原生主题制作资料

这份资料覆盖当前 Kotlin 运行时已经接受的主题字段。机器协议保持 `apiVersion: 1`，主题完整包使用 `.oktheme`。制作能力和未来接口建议分别记录，不把静态核对当作手机实测。

先读[能力与接口索引](../../../docs/doc-src/feature-protocol/theme_capabilities.md)，再按效果查[制作手册](../../../docs/doc-src/feature-protocol/theme_authoring_guide.md)和[渐变、页面与文字扩展](../../../docs/doc-src/feature-protocol/theme_foundation_extensions.md)。已有主题参数可查[只读设置参考](../../../docs/doc-src/feature-protocol/theme_settings_reference.md)，流程与归档规则见[接口概览](../../../docs/doc-src/feature-protocol/theme_script_api.md)。

工作室源码页提供停笔检查、错误位置跳转、JSON 字段/目标/枚举/真实素材补全，以及当前安装包与 Android 系统的能力查询。JS 语法检查只编译，不执行脚本。操作与错误示例见[源码辅助](../../../docs/doc-src/feature-protocol/theme_source_assistance.md)。

新增[只读窗口环境](../../../docs/doc-src/feature-protocol/theme_viewport.md)供响应式外观使用；`context.viewport` 及其字段由运行时冻结，不能赋值、删除或替换。

## 可以直接使用的文件

| 文件 | 用途 |
| --- | --- |
| [starter/README.md](starter/README.md) | 无外部素材工程，说明 JSON、清单与 JS 的导入顺序 |
| [minimal.ts](minimal.ts) | 保留基础外观并根据模式计算样式 |
| [foundation.js](foundation.js) | 页面渐变与独立文字样式，可作为 JS 入口导入 |
| [interaction.ts](interaction.ts) | 原生状态过渡与涟漪，外部编译为 CommonJS JS |
| [viewport.js](viewport.js) | 读取实际可用宽高 dp、宽度分类、density 和系统 fontScale，空输入框显示实测值 |
| [message-text-decorators.js](message-text-decorators.js) | 为聊天预览中的引号台词和 Markdown 旁白设置浅深色样式 |
| [capabilities.js](capabilities.js) | 页面渐变、独立发送按钮、输入提示和语义文字的组合示例 |
| [oktheme.d.ts](oktheme.d.ts) | 与运行时目标集合对齐的完整类型声明 |

当前包含 23 个通用区域、12 个独立动作按钮容器、65 个页面背景、13 个图标槽、36 个颜色 token、15 个文字角色与 9 个语义文字位置。素材清单最多 96 个 ID。各目标实际消费的字段、版本和平台要求见手册。

主题工作室“导入工程”只载入脚本工程；“应用到角色草稿”后还需在主题页保存。参数码不携带脚本或素材；完整主题导入按完整替换处理。源码编辑器使用独立浅深配色，主题颜色不影响代码可读性。

## 导出一份本地制作资料

在仓库根目录执行：

```sh
node tools/theme_authoring.mjs --check
node tools/theme_authoring.mjs --output /tmp/theme-authoring-new
```

导出路径必须尚不存在。导出的链接会指向本地文件或固定提交的仓库源码，附带能力清单、来源信息和 SHA-256 清单。可以把它作为新的制作资料目录；合入既有目录前保留作者笔记和已经填写的验收记录。

源码可读性专项见[本次验收说明](../../../docs/doc-src/feature-protocol/theme_source_acceptance.md)。设备验收见[基础验收步骤](../../../docs/doc-src/feature-protocol/theme_acceptance_checklist.md)及导出目录中的 `acceptance-current.md`。旧工程和旧构建的验收结果不自动代表本修订通过。
