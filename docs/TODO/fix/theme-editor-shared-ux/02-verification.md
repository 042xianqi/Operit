# 验证与验收

## 本地静态核对

本地未执行 Gradle 编译、构建或测试。本轮完成以下核对：

- git diff --check：通过，UTF-8、无 BOM、LF 与异常字符核对通过
- Kotlin tree-sitter：15 个改动或新增文件解析通过；此结果不等于 Kotlin 编译通过
- XML：9 份改动资源可解析，新菜单文案覆盖 values、en、es、id、ja、ko、ms、pt-rBR、ro
- node tools/theme_authoring.mjs --check：22 份制作资料、101 个相对链接、8 个 JSON 代码块通过，目标集合与入门清单一致，JS 仅作语法核对
- tools/icons/sync_material_icons.py --check：通过；显式使用 terminal 固定提交 13e7e9139dcf2c34ea9de357014bb7675f81f918 的 64 份 Kotlin 源码，逐个核对 Git blob，资料保存在工作区外
- CI 范围分类：本轮包含 Android JVM、设备测试编译、资源翻译和文档；整个 PR 另外包含完整 Android、QuickJS JNI、工具包、YAML 与 CI 范围

共享格式化和语言服务新增 8 个 JVM 场景，主题候选新增 5 个 JVM 场景。主题交互设备用例迁移并扩充为 8 个场景，覆盖光标诊断、点击与键盘补全、菜单焦点、格式化撤销、能力及工程入口、切文件历史与模板刷新。以上为回归源码，尚未在本地执行。

资源占位符、仓库卫生和 Markdown 链接使用仓内检查脚本按提交范围复核；运行结果随 PR 交付证据记录。

## 远端与手机验收

提交上传后启动 assembleDebug、Android Tests 和 PR Check，确认运行创建后停止查询。Android Tests 执行 JVM 并编译、打包设备用例，不表示已在手机运行 QuickJS 与 Compose 场景。

验收覆盖主题各文件与设计切换、工程草稿保存／导入／导出／应用、撤销与格式化、JSON 字段和值补全、点击及实体键盘、IME 组合输入、错误波浪线和光标说明、软换行／滚动／字号变化，以及普通工作区文件编辑。具体步骤见[源码专项验收](../../../doc-src/feature-protocol/theme_source_acceptance.md)。

源码原始空白只在本次会话保留，ZIP 的 JSON 按配置序列化。JS 成员补全不是完整语言服务。安装新 Debug APK 后分别填写交互和观感结果，不预填设备通过结论。
