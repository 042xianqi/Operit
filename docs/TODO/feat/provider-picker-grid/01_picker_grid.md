# 选择面板布局与回归

选择器使用加宽的居中弹窗。每组标题占一整行，条目由 Logo 和完整名称组成。未选中的条目使用透明背景，当前选项整格高亮。名称根据栏宽换行，列数随面板宽度和系统字号变化。[Operit2 布局参考](https://github.com/AAswordman/Operit2/blob/16117c5880dc7396cb8a9beac019d352f3fa8290/apps/flutter/app/lib/ui/features/settings/model/ProviderTypePicker.dart)

「通用兼容」「插件」「专有供应商」「模型聚合」「本地模型」按此顺序显示。「插件」读取已启用 ToolPkg 的现有提供商注册结果。搜索可按完整显示名称或提供商 ID 过滤。选中项目后使用模型配置原有的保存流程。

`ApiProviderPickerAndroidTest` 检查手机两列布局、大字号单列、长名称的渲染边界、插件分组与选择回执，以及搜索和清空。设备执行待验收。

[DONE]

Grok 使用 Operit2 的方形 xAI 标识，加载后随主题前景色着色。[上游 SVG](https://github.com/AAswordman/Operit2/blob/16117c5880dc7396cb8a9beac019d352f3fa8290/apps/flutter/app/assets/model_logos/XAI.svg)
