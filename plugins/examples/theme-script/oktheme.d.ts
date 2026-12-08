/** Android 原生主题外观协议；apiVersion 仅用于机器校验。 */
export type SurfaceId = "background" | "userMessage" | "assistantMessage" | "composer" |
    "userAvatar" | "assistantAvatar" | "statusBar" | "appBar" | "navigation" | "navigationItem" |
    "button" | "iconButton" | "input" | "settingsCard" | "dialog" | "sheet" | "menu" |
    "listItem" | "status" | "toolCard" | "attachmentMenu" | "modelMenu" | "chatSettingsMenu" | ActionButtonId | PageId;
export type IconId = "composer.settings" | "composer.attachment" | "composer.microphone" |
    "composer.send" | "composer.stop" | "composer.fullscreen" | "composer.queue" |
    "composer.expand" | "appBar.back" | "appBar.menu" | "appBar.workspace" |
    "appBar.floating" | "navigation.item";
/** 动作按钮容器与图标素材分别声明，未声明容器时继承共用 iconButton。 */
export type ActionButtonId = Exclude<IconId, "navigation.item">;
/** 六位是 RGB，八位是 ARGB。 */
export type Color = `#${string}`;
export type ColorToken = "primary" | "onPrimary" | "primaryContainer" | "onPrimaryContainer" |
    "inversePrimary" | "secondary" | "onSecondary" | "secondaryContainer" | "onSecondaryContainer" |
    "tertiary" | "onTertiary" | "tertiaryContainer" | "onTertiaryContainer" |
    "background" | "onBackground" | "surface" | "onSurface" | "surfaceVariant" | "onSurfaceVariant" |
    "surfaceTint" | "inverseSurface" | "inverseOnSurface" | "error" | "onError" | "errorContainer" |
    "onErrorContainer" | "outline" | "outlineVariant" | "scrim" | "surfaceBright" | "surfaceDim" |
    "surfaceContainerLowest" | "surfaceContainerLow" | "surfaceContainer" |
    "surfaceContainerHigh" | "surfaceContainerHighest";
export interface Palette {
    light?: Partial<Record<ColorToken, Color>>;
    dark?: Partial<Record<ColorToken, Color>>;
}
/** 文字轮廓使用 dp；区域省略 stroke 时继承全局，width 为 0 时单独关闭。 */
export interface TextStroke { color?: Color; width?: number; }
export interface Typography {
    /** 1..1000；省略时保留基础字重。 */
    weight?: number | null;
    family?: "default" | "sans-serif" | "serif" | "monospace" | "cursive" | `asset:${string}` | null;
    scale?: number;
    lineHeight?: number;
    letterSpacing?: number;
    /** 全局或区域文字颜色；null 表示沿用原有配色。 */
    color?: Color | null;
    stroke?: TextStroke | null;
}
export interface Shape { type?: "rounded" | "cut" | "circle"; radius?: number; }
export interface IconAsset { asset: string; size?: number; opacity?: number; useContentTint?: boolean; tintColor?: Color | null; }
/** 位置为 -1..1，宽高为 (0,1]；平移保持尺寸，超出部件边缘的部分裁剪。 */
export interface Bounds { x?: number; y?: number; width?: number; height?: number; }
/** 内容留白使用 dp，九宫格切片使用原图像素。 */
export interface Insets { start?: number; top?: number; end?: number; bottom?: number; }
interface BaseLayer {
    id?: string | null;
    bounds?: Bounds;
    opacity?: number;
    placement?: "background" | "foreground";
    sampling?: "smooth" | "nearest";
    alignment?: "center" | "top" | "bottom" | "start" | "end";
    /** 0..8 dp；非零值要求 Android 12 或更新系统。 */
    blur?: number;
    state?: "always" | "pressed" | "focused" | "selected" | "disabled" | "error";
}
export interface PaintLayer extends BaseLayer {
    type: "rect" | "ellipse" | "line";
    color?: Color | null;
    /** 与 color 互斥。 */
    gradient?: Gradient | null;
    strokeColor?: Color | null;
    strokeWidth?: number;
    radius?: number;
}
export interface ImageLayer extends BaseLayer {
    type: "image";
    asset: string;
    fit?: "fill" | "fit" | "crop" | "tile";
}
export interface NineSliceLayer extends BaseLayer {
    type: "nineSlice";
    asset: string;
    slices: Insets;
}
export type Layer = PaintLayer | ImageLayer | NineSliceLayer;
/** 仅三个聊天弹起菜单使用；每项为 0..256 dp，向上与向下取差，不提供向右偏移。 */
export interface PopupOffset { up?: number; down?: number; left?: number; }
/** 原生按钮和导航项的状态过渡；0..1000 ms，零表示立即切换。 */
export interface StateTransition { durationMillis?: number; }
/** 原生按钮和导航项的点击反馈；未声明时继承应用默认设置。 */
export interface Ripple { enabled?: boolean; color?: Color | null; }
export interface Surface {
    transition?: StateTransition | null;
    ripple?: Ripple | null;
    /** 整个弹起菜单的物理位置偏移，窗口边缘限制与实际命中区域同步生效。 */
    popupOffset?: PopupOffset;
    padding?: Insets;
    layers?: readonly Layer[];
    opacity?: number;
    states?: Partial<Record<"pressed" | "focused" | "selected" | "disabled" | "error", SurfaceState>>;
    shape?: Shape | null;
    fillColor?: Color | null;
    /** 与 fillColor 互斥。 */
    fillGradient?: Gradient | null;
    /** 仅全局及页面背景使用，0..30 dp；零关闭，需要 Android 12 或更新版本。 */
    backgroundBlur?: number;
    /** statusBar 仅按颜色亮度选择深色或浅色系统图标，省略时随主题明暗。 */
    contentColor?: Color | null;
    strokeColor?: Color | null;
    strokeWidth?: number;
    elevation?: number | null;
    minHeight?: number;
    /** 仅用于头像，单位 dp。 */
    size?: number | null;
    /** 仅用于消息，为现有最大宽度的比例。 */
    messageWidth?: number;
    textStyle?: Typography;
    /** 仅用于 input；省略或 null 保留原生提示，空字符串隐藏占位符。 */
    placeholder?: string | null;
}
/** 空状态字段继承该部件的默认值，透明度与默认透明度相乘。 */
export interface SurfaceState {
    fillColor?: Color | null;
    contentColor?: Color | null;
    strokeColor?: Color | null;
    strokeWidth?: number | null;
    opacity?: number;
}
/** 只覆盖声明的部件；单个部件以完整局部外观替换公共声明。 */
export interface AppearanceMode {
    surfaces?: Partial<Record<SurfaceId, Surface>>;
    icons?: Partial<Record<IconId, IconAsset>>;
    typography?: Typography | null;
    textStyles?: Partial<Record<TextTarget, Typography>>;
}
export interface Appearance {
    apiVersion: 1;
    surfaces?: Partial<Record<SurfaceId, Surface>>;
    icons?: Partial<Record<IconId, IconAsset>>;
    palette?: Palette;
    typography?: Typography;
    textStyles?: Partial<Record<TextTarget, Typography>>;
    modes?: Partial<Record<"light" | "dark", AppearanceMode>>;
}
/** 宿主实测的只读布局环境；赋值、删除、重定义和替换均被运行时冻结阻止。 */
export interface ThemeViewport {
    readonly widthDp: number;
    readonly heightDp: number;
    /** 按宽度 dp 分类：小于 600、600 至小于 840、至少 840。 */
    readonly widthSizeClass: "compact" | "medium" | "expanded";
    readonly density: number;
    /** Android 系统字号缩放，不是主题自己的 font_scale 设置。 */
    readonly fontScale: number;
}
export interface ThemeContext {
    readonly viewport: ThemeViewport;
    readonly apiVersion: 1;
    readonly mode: "light" | "dark";
    readonly colors: Readonly<Record<ColorToken, Color>>;
    readonly appearance: Readonly<Appearance>;
    readonly settings: {
        readonly strings: Readonly<Record<string, string>>;
        readonly booleans: Readonly<Record<string, boolean>>;
        readonly ints: Readonly<Record<string, number>>;
        readonly floats: Readonly<Record<string, number>>;
    };
}
/** 局部字号相对于消息基础字号。省略或 null 保留下层属性。 */
export interface ThemeTextDecoratorStyle {
    family?: Typography["family"];
    scale?: number | null;
    weight?: number | null;
    letterSpacing?: number | null;
    color?: Color | null;
    /** 与 color 互斥；按命中片段的每个显示行定位。 */
    colorGradient?: Gradient | null;
    stroke?: TextStroke | null;
    fontStyle?: "normal" | "italic" | null;
    backgroundColor?: Color | null;
    underline?: boolean | null;
    strikethrough?: boolean | null;
}
export type ThemeMarkdownTextSelector =
    | { markdown: "heading"; level?: 1 | 2 | 3 | 4 | 5 | 6 }
    | {
        markdown: "paragraph" | "blockquote" | "listItem" | "definitionTerm" | "definitionDescription" | "footnote"
            | "emphasis" | "strong" | "underline" | "strikethrough" | "highlight" | "subscript" | "superscript" | "link";
        level?: never;
    };
type ThemeMarkdownSelectorList = readonly [ThemeMarkdownTextSelector, ...ThemeMarkdownTextSelector[]];
export type ThemeTextDecoratorMatch = RegExp
    | (ThemeMarkdownTextSelector & { anyOf?: never; allOf?: never })
    | { anyOf: ThemeMarkdownSelectorList; allOf?: never; markdown?: never; level?: never }
    | { allOf: ThemeMarkdownSelectorList; anyOf?: never; markdown?: never; level?: never };
export interface ThemeTextDecoratorRule {
    /** 以字母起始，最多 64 个 ASCII 字母、数字、下划线和连字符。 */
    name: string;
    type: "userMessage" | "aiMessage";
    /** 使用宿主 RE2/J 正则子集，或选择 AI Markdown 的可见文字。 */
    match: ThemeTextDecoratorMatch;
    style: ThemeTextDecoratorStyle;
    /** 32 位整数，默认 0，同值时后声明的规则优先。 */
    priority?: number;
}
export interface ThemeScript {
    apiVersion: 1;
    render(context: ThemeContext): Appearance;
    message?: {
        textDecorators(context: ThemeContext): readonly ThemeTextDecoratorRule[];
    };
}
/** 制作信息与相对 assets/ 空目录随完整主题包保留。 */
export interface StudioMetadata {
    id?: string;
    name?: string;
    author?: string;
    version?: string;
    description?: string;
    license?: string;
    folders?: readonly string[];
}
export interface ScriptManifest {
    apiVersion: 1;
    entry: string;
    assets?: Record<string, string>;
    appearance?: Appearance;
    studio?: StudioMetadata;
}

/** 稳定页面标识，与具体路由参数无关。 */
export type PageId =
    "page.aiChat"
    | "page.memoryBase"
    | "page.memorySpaceDetail"
    | "page.packages"
    | "page.packageDetail"
    | "page.market"
    | "page.marketCategory"
    | "page.marketNotifications"
    | "page.builtInMarketDetail"
    | "page.marketEntryDetail"
    | "page.marketAuthor"
    | "page.marketManage"
    | "page.artifactPublish"
    | "page.artifactContinuePublish"
    | "page.artifactEdit"
    | "page.repoPublish"
    | "page.repoEdit"
    | "page.repoPublishVersion"
    | "page.shizukuCommands"
    | "page.settings"
    | "page.gitHubAccount"
    | "page.help"
    | "page.about"
    | "page.agreement"
    | "page.updateHistory"
    | "page.workflow"
    | "page.workflowDetail"
    | "page.tokenConfig"
    | "page.userPreferencesSettings"
    | "page.toolPermission"
    | "page.modelConfig"
    | "page.speechServicesSettings"
    | "page.mnnModelDownload"
    | "page.personaCardGeneration"
    | "page.waifuModeSettings"
    | "page.customEmojiManagement"
    | "page.tagMarket"
    | "page.modelPromptsSettings"
    | "page.functionalConfig"
    | "page.themeSettings"
    | "page.globalDisplaySettings"
    | "page.dataStorageManagement"
    | "page.localModelStorage"
    | "page.linuxEnvironmentStorage"
    | "page.workspaceMediaStorage"
    | "page.chatHistoryStorage"
    | "page.memoryLibraryStorage"
    | "page.backupExportStorage"
    | "page.configurationResourceStorage"
    | "page.chatHistorySettings"
    | "page.chatBackupSettings"
    | "page.languageSettings"
    | "page.tokenUsageStatistics"
    | "page.performanceMonitor"
    | "page.contextSummarySettings"
    | "page.toolPkgComposeDsl"
    | "page.toolPkgPluginConfig"
    | "page.terminal"
    | "page.terminalSetup"
    | "page.terminalAutoConfig"
    | "page.uIDebugger"
    | "page.logcat"
    | "page.markdownDemo"
    | "page.speechToText"
    | "page.defaultAssistantGuide";

export type TextTarget =
    "displayLarge"
    | "displayMedium"
    | "displaySmall"
    | "headlineLarge"
    | "headlineMedium"
    | "headlineSmall"
    | "titleLarge"
    | "titleMedium"
    | "titleSmall"
    | "bodyLarge"
    | "bodyMedium"
    | "bodySmall"
    | "labelLarge"
    | "labelMedium"
    | "labelSmall"
    | "chat.modelName"
    | "chat.title"
    | "chat.tokenCount"
    | "navigation.title"
    | "package.name"
    | "package.description"
    | "package.version"
    | "settings.title"
    | "settings.description";

/** 归一化坐标：X 向右、Y 向下，不随布局方向变化。 */
export interface GradientPoint { x: number; y: number; }
export interface GradientStop { offset: number; color: Color; }
/** 2..16 个严格递增且覆盖 0..1 的停点；半径以短边为单位。 */
export interface Gradient {
    type?: "linear" | "radial";
    stops: readonly GradientStop[];
    start?: GradientPoint;
    end?: GradientPoint;
    center?: GradientPoint;
    radius?: number;
}
