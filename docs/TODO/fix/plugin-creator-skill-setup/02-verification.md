# 包创作技能安装验证

本候选修复截图中的旧工具调用，并让完整资料校验成为安装成功的前提。括号匹配的调查另见[调查记录](03-bracket-investigation.md)，编辑器运行时未在本次修改。

## 静态核对 [DONE]

- `git diff --check` 通过
- `node --check tools/sandboxpackage_dev_install_or_update.js` 通过，未执行安装脚本
- `node --check ci/test/sandbox_package_installer.test.cjs` 通过，仅解析回归源码
- 9 份现有语言资源 XML 与 2 份工作流 YAML 解析通过；两个安装文案的 key 和占位符一致
- 技能说明的 JSON 命令示例可解析，活动说明与界面不再引用已移除的枚举工具；新增 Markdown 相对链接均有目标
- 安装器、技能说明和类型声明均来自本次 APK 的 `syncMainAssets` 输入，细节见构建脚本；Java 桥文件校验类标记 Keep

调查时独立文档仓库完整树未截断，含 47 个文件；示例目录含 30 个文件。安装器不把这两个数作为固定上限，而是按固定提交的完整目录生成并校验清单。

## 回归源码 [DONE]

`QuickPluginCreatorSetupContractTest` 包含 6 个 JVM 用例，覆盖当前结构化命令、路径保真、600000 ms 等待、宿主和运行时失败、安装业务失败、缺失或不完整回执以及完整成功回执。

`SandboxPackageInstallerFilesTest` 包含 5 个 JVM 用例，使用已知 Git blob 验证正常文件、空文件、部分下载、等长错误内容和无效元数据。

`ci/test/sandbox_package_installer.test.cjs` 包含 12 个 Node 用例，运行实际安装器并在内存中模拟桥边界，覆盖动态新增章节与素材、首次安装、自定义文件保留、完整树要求、路径拒绝、HTTP 与下载失败、大小及内容校验、并行任务收敛、清单写入失败和目录切换失败。

上述 23 个场景尚未在本地执行，JVM 和 Android 构建也未在本地运行。Node 回归已接入 PR Check 与 Android Tests；远端运行完成结果、设备桥行为及实际安装结果分别验收，不能用启动记录代替成功结论。

## 手机验收

1. 安装本修复候选的新 Debug APK，在包管理的脚本页打开“快速创作你的插件”，点击“安装或更新”；应进入运行状态，不再出现旧工具未找到错误
2. 等待安装结束，打开 `Download/Operit/skills/SandboxPackage_DEV/install-manifest.json`，核对 `installation_verified: true`、`documentation_count` 与 `documentation_verified_count` 一致，逐项文件记录含路径、大小和 SHA
3. 打开文档入口、深层章节、README、LICENSE、类型声明和包示例；数量按清单核对，不能只检查目录存在
4. 先放一个自定义脚本到 `scripts/`，再次更新后核对内容保持；已管理的旧文档、类型与示例以完整新快照替换，原目录保存在 `.skill-backups/` 对应安装标识下
5. 断网或让下载失败后再次运行，界面必须显示具体失败，正式资料不得被半成品替换；恢复网络后可重新安装，按钮状态正常恢复
6. 手动执行本地安装器时，使用技能说明中的 `operit_editor:operit_editor` 与 `script run` 参数，并提供 `wait_ms: 600000`；仅脚本运行完成但业务 `success: false` 时仍应判定安装失败
