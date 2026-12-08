---
repo: https://github.com/3316891527/Operit
branch: feat/theme-text-decorators
---

# 主题消息文字装饰器

主题作者可在 `main.js` 中为台词、旁白及其他正文片段定义局部样式，并在原生聊天预览检查浅深色效果。

- 从 `message.textDecorators(context)` 收集规则，沿用冻结的主题上下文。按规则名称报告字段错误。
- 在 Android 用户消息和 AI 正文上应用局部文字样式，重叠命中按属性比较优先级。
- 在主题求值时编译 RE2/J 表达式，按正文块匹配和缓存。工作室同步脚本接口、类型声明、入口补全和预览样例。

接口定义和样例见[聊天正文文字装饰器](../../../doc-src/feature-protocol/theme_script_api.md#聊天正文文字装饰器)。 兼容扩展见[Markdown 正文选择器](05-markdown-selectors.md)。

## 输入区菜单动效

附件和聊天设置按钮在展开时渐显主题色高光与细描边。默认附件加号转动 45° 成为关闭图标，设置滑杆仅变化高光和描边。附件和聊天设置按钮打开时请求一次系统轻触反馈。面板从实际按钮中心以弹簧曲线展开，按原有 `popupOffset` 和窗口约束落位。附件分组与子页见[附件菜单分组与轻触反馈](04-attachment-menu.md)。

Compose 曲线采样的缩放峰值为 1.094，出现在约 160 毫秒。菜单定位的 6 项 JVM 回归通过，覆盖主题偏移、RTL、小窗口和位于面板外的缩放原点。共享按钮与面板已通过定向 Compose 编译和 D8 转换，完整 APK 的动效体验待设备验收。

后续变更见[输入菜单转场门控](06-menu-transition-gate.md)和[正文局部文字渐变](07-text-color-gradient.md)。

## 验证记录

- Kotlin 2.2.21 与 RE2/J 1.8 的定向 JVM 检查覆盖规则交集、Unicode、编译预算、取消、缓存、既有描边协议和编辑器补全，共 60 项通过。
- 流式 JVM 回放使用 48 个已完成段落与 240 次尾段更新。已完成段落有 11,520 次缓存命中，尾段在引号闭合后首次产生装饰结果。
- 制作资料 `node tools/theme_authoring.mjs --check` 和 TypeScript 严格类型检查通过。Node VM 验证浅深色规则输出和 JS 收集逻辑。
- Compose 与原生文字改动通过定向编译检查，使用 Compose UI 1.10.4 和 Android API 28 类型。
- 使用 AGP 8.13.2 自带的 D8 8.13.19，以 `--debug --min-api 26` 定向转换 Kotlin/Compose 产物。`124f3e5d1` 的 `return@key` 留下 `NON_LOCAL_RETURN` 占位调用，复现 `dexBuilderDebug` 的方法名错误。缓存分支改用 `if/else` 表达式后，D8 成功生成 `classes.dex`。
- Android 设备验收覆盖 Cursor、气泡、流式及定稿正文、局部描边与字体、链接和复制。待使用 Debug APK 执行真机预览与仪器测试。
- Android API 36 使用 D8 生成的 DEX 运行规则解码对照。旧版因计数重复预检使用了未转义的右花括号，在初始化 `ThemeTextDecorators` 时抛出 `PatternSyntaxException`，空规则也受影响。显式转义后，空规则、合法计数重复、带转义花括号的字面量和超预算拒绝均通过，60 项定向 JVM 回归通过。
