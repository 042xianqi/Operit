---
repo: https://github.com/3316891527/Operit
branch: fix/theme-source-authoring-refresh
pull_request: https://github.com/3316891527/Operit/pull/304
---

# 主题源码复用工作区编辑器

当前主题源码页独立维护输入框、撤销、查找、按钮式补全和常驻错误面板，与工作区编辑器交互不一致，并占用过多编辑空间。

源码标签直接嵌入共享编辑器，保留主题工程上下文。常驻行只含文件选择与撤销、重做、保存、编辑和更多图标。主题工程选项进入编辑菜单，格式化与能力查询按文档上下文显示。源码模式隐藏重复的顶部工程操作及底部保存/应用栏，应用到角色草稿仍可通过工程选项执行。

补全接入上下文候选、点击选择、实体键盘上下键、Tab 和 Esc。错误按 UTF-16 范围绘制波浪线，光标进入范围时显示不抢焦点的说明。通用 JSON 格式化可一次撤销，语法失败保留原文。

- [01：共享编辑能力与主题接入](01-editor-services.md)
- [02：验证与验收](02-verification.md)
- [03：编译失败与修正](03-compile-fix.md)
- [04：保存反馈、回车补全与括号匹配](04-polish-and-brackets.md)
- [05：单个花括号后的回车补齐](05-brace-newline.md)
- [06：实体回车与输入法回车的补全分发](06-enter-ime-dispatch.md)
- [07：成对编辑、粘贴、折叠与导航反馈](07-editing-ux.md)
- [08：高亮、光标与主题补全修正](08-highlight-caret-completion.md)
- [09：高亮回归运行环境与箭头参数边界修正](09-ci-highlight-completion.md)
- [10：JavaScript 跨行声明结束规则兼容修正](10-javascript-grammar-ends.md)
- [11：原始源码草稿保存](11-source-text-draft.md)
- [12：括号高亮刷新与草稿保存提示](12-bracket-draft-feedback.md)
- [13：折叠箭头与行号共用紧凑侧栏](13-compact-fold-gutter.md)
- [14：选区、空白与编辑浮层细节](14-selection-lifecycle-polish.md)
- [15：按词编辑、行块移动与键盘导航](15-editor-productivity.md)
- [16：行边界、符号切换与保存基线](16-boundaries-wrap-save.md)

手机反馈后恢复共享编辑器括号匹配，具体范围见 04；后续新增单个花括号后的回车补齐，具体范围见 05。主题包格式与公开运行时接口保持原义。

共享编辑器主体、编译修正及本轮手机细节的实现与静态核对已完成。54bb96158 的首次远端主源码编译失败，47e8e96fd 修正窗口焦点回调与图标导入，见 03；回车补全和括号匹配见 04，单个花括号后的回车补齐见 05。远端运行创建、构建／测试成功和设备验收分别记录。
