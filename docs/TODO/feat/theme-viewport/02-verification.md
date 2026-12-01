# 只读窗口环境验证记录

本记录对应 PR #304 的窗口环境候选。源码与静态资料核对完成；Android 构建、JVM 运行和设备执行须分别记录，不能用工作流启动代替成功结果。

## 静态核对 [DONE]

执行 `git diff --check` 和 `node tools/theme_authoring.mjs --check`，核对 22 份制作资料、100 个 Markdown 相对链接、8 个 JSON 代码块、JS 示例语法、现有目标集合以及入门清单一致性。导出脚本同时比较 Kotlin 模型和 TypeScript 的五个只读字段，并从模型读取 600/840 dp 分类边界。

中英文源码辅助的 20 个字符串占位符一致，包含当前环境信息使用的浮点精度格式。工作室相关 41 个 Kotlin 文件的 567 处字符串引用均能在默认资源目录找到。

实际 CommonJS 包装经 Node V8 解析，未执行 `render`；这不能替代 QuickJS 验证。默认不在本地运行 Gradle 编译、构建或测试。

## 回归源码 [DONE]

- `ThemeScriptViewportTest`：7 个 JVM 用例，覆盖 px/dp、600/840 边界、小数与零尺寸、非法环境、序列化和只读能力目录、系统字号与主题字号的区别
- `ThemeScriptViewportAndroidTest`：4 个 QuickJS 用例，覆盖真实值与冻结描述符、10 种写入拒绝、复制品隔离、按尺寸分支保留基础外观
- `ThemeScriptViewportLayoutAndroidTest`：4 个 Compose 用例，覆盖有界约束与区域扣减、resize 与系统密度、显示缩放和内容高度隔离、普通重组复用与尺寸变化重新求值

上述用例未在本地编译或执行。既有脚本测试与源码交互测试已补入明确的测试环境，不在生产接口中设置虚构尺寸默认值。

## 远端与手机验收

提交上传后启动 `assembleDebug` 与 Android Tests 的 `build_device_tests: true`。后者执行 JVM 回归，并编译、打包设备用例；不会自动在手机运行 QuickJS 或 Compose 用例。PR Check 随分支更新启动，确认运行记录后停止查询进度。

正式界面按有界根容器扣除 safe-drawing 区域；工作室使用扣除系统栏与显示刘海的完整参照画布；普通主题页使用高度 420 dp、内容内部滚动的独立预览窗口。旧有独立悬浮聊天渲染器未在本轮迁移为脚本宿主。

手机步骤见[窗口环境验收](../../../doc-src/feature-protocol/theme_viewport.md#手机验收)。资料更新应保留原稿、原验收记录与学习包，并在下载目录交付带来源提交的 ZIP。安装、实际只读错误、横竖屏、分屏、系统缩放与键盘效果待设备验收。
