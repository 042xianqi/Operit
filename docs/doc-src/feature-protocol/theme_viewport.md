# 只读窗口与显示环境

PR #304 的当前候选在 `render(context)` 中增加 `context.viewport`。这是宿主提供的数据，使用普通 CommonJS 属性读取，不需要新增语法。机器协议仍为 `apiVersion: 1`；原 JSON 外观字段和主题包格式保持原义。

已有脚本可以继续忽略此属性。使用新属性的脚本需要安装带本接口的新 APK，旧构建不会因制作资料更新而获得运行时字段。源码“能力查询”可搜索 `context.viewport` 并查看当前预览画布的数据。

## 五个字段，四类信息

| 只读字段 | 类型与单位 | 来源与含义 |
| --- | --- | --- |
| `widthDp` | 有限、非负数，dp | 宿主提供的实际可用布局宽度，保留小数 |
| `heightDp` | 有限、非负数，dp | 宿主提供的实际可用布局高度，保留小数 |
| `widthSizeClass` | `compact`、`medium`、`expanded` | 按 `widthDp` 分类：小于 600、600 至小于 840、至少 840 |
| `density` | 有限正数，px/dp | 当前 Compose 宿主的像素密度，`px = dp × density` |
| `fontScale` | 有限正数，无单位 | Android 系统字号缩放，与主题设置 `settings.floats.font_scale` 分开 |

尺寸只除以 `density`，不除以 `fontScale`。宽度分类只看可用宽度，不根据横竖屏标签猜测；窄分屏仍可以是 `compact`。零尺寸布局如实记录为零，不能把未获得的大小填成整块屏幕尺寸。

## 只读由运行时保证

`context` 和 `context.viewport` 在执行用户模块之前递归冻结。以下写入会在严格模式下报错，既不改变宿主，也不影响下一次求值：

```js
// 每项分别展示无效操作，请勿一起作为正常主题导入。
context.viewport.widthDp = 800;
context.viewport.fontScale = 2;
context.viewport = {};
delete context.viewport.heightDp;
Object.defineProperty(context.viewport, "density", { value: 1 });
```

`Object.isFrozen(context.viewport)` 为 `true`，各字段不可写、不可重新配置，也不能添加字段或更换对象原型。类型声明中的所有成员以及 `ThemeContext.viewport` 都是 `readonly`。

可以复制为自己的局部对象后计算，修改复制品不等于修改环境。最终 `render` 仍返回 `Appearance`；不要把 `viewport` 写进 `theme.json`、`manifest.appearance` 或返回外观，这些位置的严格校验会拒绝未知字段。

## 尺寸测量边界

正式应用以主题内容外层的有界宿主约束测量，扣除 safe-drawing 区域，包括系统栏、显示刘海和键盘占用。分屏、横竖屏、窗口调整和键盘变化会更新环境。这里表示主题宿主的可用区域，不是扣掉聊天顶栏、输入框以后剩余的消息列表高度，也不是每个图层自己的矩形。

工作室先按参照窗口扣除系统栏与显示刘海建立完整预览画布，脚本使用该画布的布局宽高。小预览和全屏预览展示同一画布，缩放、查看范围与滚动不改变逻辑尺寸；主题不会因为预览显示得小就收到缩小后的 dp。参照窗口改变时画布重新生成。应用和导出前的两种模式验证也使用这份画布环境。

普通主题页的内嵌样例使用独立预览窗口，宽度按实际可用空间测量，高度设为 420 dp 并受父容器约束。较长内容在窗口内滚动。它和完整工作室画布用途不同，尺寸也不同，读到实际各自的值是预期行为。

尺寸在主题内容之前确定，不以脚本输出的留白、字号、装饰或最小高度重新测量，避免“主题改高度 → 环境变高 → 再次改主题”的循环。本接口只影响已经挂载 `ThemeScriptHost` 的界面，本轮不把旧有独立悬浮聊天渲染器迁移为新的主题宿主。

## 更新与求值

`widthDp`、`heightDp`、`density` 或 `fontScale` 改变后会触发重新求值，仍使用宿主原有的 75 ms 合并变化。过期任务取消后不能把旧尺寸结果写入新会话。同一工程、配色、设置与环境不变时，普通界面重组复用已有结果。

窗口调整期间可能多次重新计算，脚本仍受模块加载和 `render` 各 100 ms、16 MiB 内存及现有资源预算约束。每次计算返回静态外观，不提供逐帧 JS 回调。

## 可复制示例

完整示例见 [viewport.js](../../../plugins/examples/theme-script/viewport.js)，不需要外部素材。它按宽度档位设置输入容器留白，按高度与系统字号调整最小高度，并把一像素边框换算为 dp。空输入框的占位提示显示五个值，便于手机统一验收。

```js
module.exports = {
  apiVersion: 1,
  render(context) {
    const base = context.appearance;
    const v = context.viewport;
    return {
      ...base,
      surfaces: {
        ...base.surfaces,
        composer: {
          ...base.surfaces.composer,
          minHeight: v.fontScale > 1.2 ? 64 : 48,
          padding: {
            start: v.widthSizeClass === "expanded" ? 12 : 4,
            end: v.widthSizeClass === "expanded" ? 12 : 4,
            top: 4,
            bottom: 4
          }
        }
      }
    };
  }
};
```

## 手机验收

1. 安装当前候选的新 Debug APK，打开工作室源码的“能力查询”，搜索 `context.viewport`，核对字段、只读标记、画布宽高和系统缩放
2. 保留工程原稿后导入 `viewport.js`，查看空输入框占位提示。小预览与全屏预览应显示相同的画布数据；滚动预览或改变装饰不能让这些值持续变化
3. 应用到角色草稿并在主题页保存，分别检查竖屏、横屏、分屏与键盘弹出／收起。正式界面的可用尺寸可以与预览不同，宽度分类须跟随实际 dp
4. 分别改变 Android 系统字号、显示大小，再检查 `fontScale`、`density` 和宽高；仅改变主题自己的字体缩放，`viewport.fontScale` 不应被当成主题值覆盖
5. 分别用上述写入操作代替 `render` 中的一行，语法检查可以通过，但执行时应得到只读错误。修改失败后环境原值和已保存工程不应被改写
6. 恢复原脚本或正常示例，检查浅深模式、保存、导出、重导和旧工程。旧脚本忽略新字段仍可工作

本地验证只包括源码、资料、声明与示例语法的静态核对。JVM、QuickJS 与容器交互回归由远端构建和设备步骤分别记录；工作流启动不代表构建或实机已通过。