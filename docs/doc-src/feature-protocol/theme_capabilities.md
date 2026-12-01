# 主题能力与接口索引

本页按 `dev@0a7e31d849375f6620f26798824be1e030e3094b` 的模型、校验器与工作室接入核对。机器协议仍为 `apiVersion: 1`；已有字段保持原义。具体效果是否已在某台设备通过，以对应构建的验收记录为准。

## 当前可用范围

| 目标或能力 | 现有范围 | 制作入口 |
| --- | --- | --- |
| 通用区域 | 23 个，含背景、消息、输入、系统状态栏和三个聊天弹起菜单 | `surfaces`，见[区域字段](theme_authoring_guide.md#surfaces) |
| 独立动作按钮 | 12 个，每个容器分别设置形状、颜色、图层及状态 | `surfaces["composer.send"]` 等，图像仍由 `icons` 管理 |
| 页面背景 | 65 个稳定页面目标，不携带会话 ID 或路由参数 | `surfaces["page.packages"]` 等，见[完整目标列表](theme_foundation_extensions.md) |
| 图标素材 | 13 个槽位，保留原有按钮业务和无障碍语义 | `icons` |
| 配色 | 36 个原生 Material token，可分别配置浅深 | `palette.light/dark` |
| 文字样式 | 全局、区域以及 15 个文字角色和 9 个语义位置 | `typography`、`surfaces[id].textStyle`、`textStyles[id]` |
| 文字轮廓 | 独立颜色与 0–8 dp 宽度；0 关闭，省略继承 | `stroke`，与部件边框分开 |
| 渐变 | 线性和径向，2–16 个停点；部件填充与绘图层 | `fillGradient`、`gradient`，与同位置纯色互斥 |
| 图层 | 矩形、椭圆、线、图片、九宫格；前后景和原生状态条件 | `layers`，所有区域合计最多 128 层 |
| 原生反馈 | 按下等状态的过渡及涟漪配置，保持原点击处理 | `transition`、`ripple`，仅交互部件 |
| 聊天弹起菜单 | 附件、模型、聊天设置分别定制，整体位置可向上、下、左调整 | `popupOffset`，各方向 0–256 dp |
| 输入提示 | 自定义占位文字、空字符串隐藏或恢复默认 | `surfaces.input.placeholder` |
| 模糊 | 单图层 0–8 dp，全局或页面背景整体 0–30 dp | 非零要求 Android 12/API 31 以上 |
| 素材 | PNG、JPEG、WebP、静态 SVG、TTF、OTF，共 96 个资源 ID | 工作室“资源”；素材、源码与清单分别受预算限制 |

`surfaces` 共接受 100 个合法标识，但它们有不同用途；页面背景只提供背景外观，图标槽只替换图像。不能将这些数量理解为任意创建 100 类业务控件。每个接入位置实际消费的字段见手册。

## 从效果找到文件

- 配色、消息形状和已有设置读取：先用[入门工程](../../../plugins/examples/theme-script/starter/README.md)
- 页面渐变与独立文字目标：[foundation.js](../../../plugins/examples/theme-script/foundation.js)
- 原生过渡与涟漪：[interaction.ts](../../../plugins/examples/theme-script/interaction.ts)，在外部编译成 CommonJS JS
- 渐变、独立发送按钮、占位文字和文字目标组合：[capabilities.js](../../../plugins/examples/theme-script/capabilities.js)，可以直接作为 JS 入口导入
- 完整类型提示：[oktheme.d.ts](../../../plugins/examples/theme-script/oktheme.d.ts)

自定义 `render` 应合并需要保留的 `context.appearance`。模式会在送入 JS 前展开；新增示例会替换自己声明的目标对象，并保留其他目标。`capabilities.js` 不新增业务事件或外部素材，不修改已有的发送、停止、输入风格或角色资料。

可从工作室源码区导入 JS，检查明暗预览后应用到角色草稿，再返回主题页保存。源码编辑器的浅深配色只服务代码可读性，与正在制作的主题色板分开。

## JS 上下文与边界

`render(context)` 同步返回 `Appearance`。上下文提供 `apiVersion`、实际 `mode`、展开的基础 `appearance`、完整 `colors` 和只读 `settings` 四张类型映射。已知设置键及默认值见[设置参考](theme_settings_reference.md)。

当前没有窗口宽高、系统能力目录、系统动态色板、聊天正文、时钟、网络、文件、原生桥、按钮事件回调或任意组件树。原生按下状态、渐变绘制和过渡不逐帧执行 JS。

源码 64 KiB、结果 128 KiB、QuickJS 内存 16 MiB，模块加载和 render 各最多 100 ms。素材上限为 96 个 ID、单文件 8 MiB、总源码加素材 64 MiB、解码位图 41,943,040 像素。字体不计入位图像素；SVG 另限 512 KiB。完整主题根 JSON 最多 17 层，脚本工程和结果最多 16 层；完整包另限 64 个 ZIP 条目，与素材 ID 数分别计算。详见[完整预算](theme_authoring_guide.md#limits)。

## 接口是否需要继续扩展

现有外观能力已经超过旧制作目录列出的范围。当前优先改善接口发现、错误定位与资料同步，制作时就能使用已经存在的字段。本次修复源码配色、补齐手册和示例、修正 TypeScript 与运行时目标差异，并提供可重复导出资料的脚本，没有新增运行时协议字段。

| 后续方向 | 具体价值 | 需要先明确的边界 |
| --- | --- | --- |
| 能力与平台信息 | 在制作前获知哪些字段和平台效果可用，减少导入后才发现不支持 | 与机器协议和严格校验共用目录；不能把文档数量当作可执行功能探测 |
| 结构化源码诊断与补全 | 错误定位到文件、字段路径或源码行列，提供已知目标和素材 ID 提示 | 复用校验器和类型声明，保留当前未同步草稿与错误提示流程 |
| 窗口环境 | 用稳定的可用宽高 dp、density、fontScale 区分紧凑和宽窗口 | 正式页面与小预览分别传实际容器尺寸；按配置变化求值，不逐帧运行脚本 |
| 更细的图标与状态素材 | 按导航项或原生状态选择素材，改善完整皮肤覆盖 | 需要稳定语义目标及素材预算，保留原业务按钮和无障碍行为 |
| 系统动态色 | 在支持系统上为作者提供 Material You 色板 | 与当前主题色区分，明确平台版本、可用性和角色选择语义 |
| 投影、发光与遮罩 | 增加层次和边缘效果 | 独立离屏绘制、裁剪、缓存与像素预算；现有 elevation 不能代表任意发光 |

前两项最适合下一步制作体验优化。窗口环境适合确有跨尺寸制作需求时增加；任意 Shader、逐帧 JS 和业务操作能力应单独设计，不能通过放宽已有颜色或对象字段实现。

## 资料更新与核对

在仓库根目录执行 `node tools/theme_authoring.mjs --check`，静态核对 Kotlin 与 TypeScript 的目标集合、示例 JSON、JS 语法及文档链接。导出到一个新的空路径使用：

```sh
node tools/theme_authoring.mjs --output /tmp/theme-authoring-new
```

导出会生成本地可读手册、声明、示例、能力清单和 SHA-256 校验表，并重写仓库相对链接。导出路径必须尚不存在，避免覆盖作者笔记和验收记录；更新既有制作目录前先保留历史资料。

上述检查不启动 Android，不执行主题 `render`，也不替代 QuickJS、原生素材与手机观感验收。
