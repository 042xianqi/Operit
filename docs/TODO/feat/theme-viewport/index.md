---
repository: https://github.com/3316891527/Operit
branch: fix/theme-source-authoring-refresh
---

# 只读窗口环境

在 PR #304 继续增加 `context.viewport`，一次提供实际布局宽高 dp、宽度类别、系统字号缩放与像素密度。保持 `apiVersion: 1` 和原外观字段，脚本不能修改或替换宿主环境。

## 测量与接口

- 宿主以主题外的有界布局约束测量，dp 由实际像素和 Compose density 转换。根界面扣除系统栏、刘海与 IME 占用；不根据主题输出、内容高度或屏幕全尺寸补值
- 工作室扣除参照窗口的系统栏与显示刘海后读取未缩放的画布布局尺寸；缩放只用于显示。主题页的内嵌样例使用固定高度可滚动预览窗口，避免主题高度影响环境高度
- `widthDp`、`heightDp`、`widthSizeClass`、`fontScale`、`density` 均来自宿主。宽度类别采用 `<600` compact、`600..<840` medium、`>=840` expanded
- 复用现有深度冻结流程，检查字段赋值、对象替换、删除和重定义均失败。TypeScript 同步 readonly，能力查询说明环境不属于可写外观输出
- 窗口与密度变化参与求值 key，保留 75 ms 合并变化及过期结果取消。同一输入的普通重组不重复运行脚本

## 交付与验证

实现与静态核对已完成，详见[验证记录](02-verification.md)。远端工作流与手机执行状态分别记录。

1. 新增纯模型与范围/边界回归，接入正式宿主、两种预览及应用导出验证
2. 新增 QuickJS 只读及 Compose 容器/resize/密度/不反复求值用例；本地不运行 Gradle，远端执行 Debug 构建与 JVM 回归、编译设备用例
3. 同步类型、示例、能力索引、制作文档与导出脚本；更新 `/tmp/op内容/theme-authoring`，保留原记录并交付手机资料包
4. 沿用 PR #304 上传新提交，更新说明并启动远端工作流；确认启动后不轮询完成进度
