# 实体回车与输入法回车的补全分发

## 反馈与原因

实测数字区 Enter 能接受候选，字母区 Enter 和手机输入法回车仍直接换行。旧设备用例直接调用 onKeyDown 或 commitText，没有覆盖输入法前的按键分发，以及无组合输入时先收到 finishComposingText 的连续通知。

EditorInputConnection.finishComposingText 无条件清空补全请求，updateCompletion 随即隐藏已显示候选并启动异步计算；同一批输入消息中的回车因此失去当前候选。setComposingText 提交单个换行也未经过统一回车入口。

## 实施与验收

- [x] 有效候选的实体 Enter 在输入法处理前接受，并消费对应抬键和长按重复，避免一次操作额外换行
- [x] 无实际组合的结束通知保持当前候选与选择项；真正组合结束后仍重算
- [x] 单独的组合换行与 commitText 换行、编辑器完成动作共用入口；多行粘贴和中文组合保留原义
- [x] 补充实际 dispatchKeyEventPreIme 与连续 InputConnection 通知的设备回归，覆盖主题 main.js 的 context 成员
- [x] 实现与静态检查完成，交付到 PR #304；远端运行创建与结果另行记录

圆括号、方括号和花括号都提供匹配高亮；按回车补写闭括号仍只支持上轮明确约定的单个花括号，不扩展到圆括号和方括号。

## 验证记录

新增 6 个设备回归方法，覆盖输入法前主 Enter/数字区 Enter 的按下、重复和抬起，重复结束组合后 LF/CRLF、IME 完成动作、输入法按键、setComposingText 换行，以及选中 JSON 候选和中文组合边界。设备用例通过 NativeCodeEditor 的真实按键分发入口触发，不直接调用 onKeyDown 来代替实际分发。

本轮两份 Kotlin 的语法、类体方法签名、显式图标导入，改动 Markdown 链接与 git diff --check 已通过；候选提交继续执行仓库卫生、资源一致性和 Markdown 基线比较。未在本地执行编译、构建或设备测试，新增回归源码不等同于实机通过。

手机验收：在 main.js 输入 context.ap，候选出现后分别使用字母区 Enter、数字区 Enter 和输入法回车，应只接受候选且一次撤销还原；没有候选及 Shift+Enter 继续换行，中文组合仍由输入法确认。

[DONE] 代码和回归源码完成，远端运行结果与设备验收待确认。
