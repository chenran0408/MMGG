# MMGG 接手入口

当前事实以 Git、`app/build.gradle` 和 [CURRENT_STATUS](docs/CURRENT_STATUS.md) 为准；旧批次与历史分支的指令不得覆盖用户最新要求。面向用户的版本号只写 `x.y.z`，不带内部 versionCode。

## 工作与提交

- 主工作树 `C:/Users/28892/.gemini/antigravity/scratch/MMGG`，维护分支 `repair-from-189`。
- 写入前核对 `git status --short`、`git branch --show-current`、`git log -1`、`git worktree list`。保留他人未提交的修改。
- 分块提交，只暂存本次明确路径。分支/远程操作服从当轮授权，只推 `origin`。
- 参考实现（HyperCustomSuite、HyperIsland 等）只做行为与接口研究，遵守其许可证。

## 工程风格

- 最小可靠改动：一次提交解决一件事；修 Bug 先补一个失败再通过的测试。
- 不写无证据的防御：不新增 try/catch、重试、超时、空值兜底或参数校验，除非该失败模式真的发生过。确需兜底时写一行原因并记一次日志，不静默降级。
- 死代码直接删；巨型文件只减不增。
- 先跑受影响模块的单测，再集中回归；不为未改动路径补测试。

## 行为底线

1. Root＋LSPosed，入口 `MainHook`（API 82）。不恢复无 Root 模式或系统无障碍服务声明。Root 取词的 UiAutomation 不等于 AccessibilityService。
2. 按压默认 600ms，可调 250–3000ms。单指长按达到时长显示预览，继续拖动，未拖松手取消；第二指在单指确认前加入则升级双指并单独计时，图片先识字；确认后手指数变化不改变出口。evdev 轴值不当屏幕 px 阈值。
3. Root 流进入活动拖拽后是唯一权威输入，真实 UP/CANCEL 才结束；Portal `cancelTask`/257/258 不能提前结束，结束后按需回放复位宿主。
4. 拖拽预览与边缘菜单保持 `FLAG_NOT_TOUCHABLE`、被动跟手；退出、取消、服务销毁释放窗口、任务、Bitmap 与 InputMonitor。
5. Hook 精确到包、进程、类和方法；不批量杀系统进程，不全局关闭 phantom/内存回收。
6. 配置存于模块 UID 私有 SharedPreferences；不清用户数据，不用重置配置掩盖问题。
7. 分享图片保留 `data`、`EXTRA_STREAM`、`ClipData`、MIME 与 read grant；stage/grant/revoke 仍限模块与 Portal UID。
8. 拖放由接收方决定处理；取消/拒绝保留内容与选区。截图/OCR 不冒充原图，节点缩略图持续标注“缩略图”。
9. UiAutomation 全局一个注册位，可能被 GKD 等占用：不抢占他人会话，取词不可用时说明并降级，不影响拖拽与手势。
10. 焦点通知/超级岛使用系统原生 `miui.focus.*` 协议；系统未放行时回退普通通知，如实展示状态。
11. 界面沿用 Miuix/HyperGlass，保留返回、编辑、取消选择语义；浮层不加全屏动效。

## 必要检查

JDK21，输出 Java/Kotlin 17；SDK 37，build-tools 37.0.0；AGP/Gradle 以项目文件为准。不读取或输出签名口令。

```powershell
git status --short
git branch --show-current
git log -1 --oneline
git worktree list
git diff --check
```

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
# 交付时（含 R8）
.\gradlew.bat assembleRelease
```

实机操作以当轮授权为准：不抢占正在操作的界面，不清数据；安装后核对实际版本与证书，不把安装或单测通过当成宿主已加载。

## 证据入口

- 当前能力与待办：[CURRENT_STATUS](docs/CURRENT_STATUS.md)
- 分支与 Git：[BRANCHES](docs/BRANCHES.md)；已替代方案：[DECISIONS](docs/DECISIONS.md)
- 配置字段与兼容：[CONFIGURATION](docs/CONFIGURATION.md)
- 拖拽动作与线程边界：[DRAG_ACTIONS](docs/DRAG_ACTIONS.md)
- 跨进程链路与证据：[OPERATION_TRACING](docs/OPERATION_TRACING.md)
- 触控/焦点边界：[TOUCH_STREAM_DIAGNOSTICS](docs/TOUCH_STREAM_DIAGNOSTICS.md)
- 识字与按压连接：[OCR_CONNECTION_DIAGNOSTICS](docs/OCR_CONNECTION_DIAGNOSTICS.md)
- 诊断与导出：[DIAGNOSTICS](docs/DIAGNOSTICS.md)
- 窗口退出与资源归属：[EXIT_LIFECYCLE](docs/EXIT_LIFECYCLE.md)
- 中转站：[STASH](docs/STASH.md)；手势/小窗：[IMPLEMENTATION](docs/IMPLEMENTATION.md)、[FANFREEFORM_INTEGRATION](docs/FANFREEFORM_INTEGRATION.md)
- 实机验证：[DEVICE_VALIDATION](docs/DEVICE_VALIDATION.md)
