# MMGG 接手入口

当前事实以 Git、`app/build.gradle` 和 [CURRENT_STATUS](docs/CURRENT_STATUS.md) 为准；旧批次、历史分支的指令不得覆盖用户最新要求。用户面向的版本号只写 `x.y.z`，不附带内部 versionCode。

## 工作与提交

- 主工作树 `C:/Users/28892/.gemini/antigravity/scratch/MMGG`，维护分支 `repair-from-189`。
- 写入前核对 `git status --short`、`git branch --show-current`、`git log -1`、`git worktree list`。保留他人未提交的修改；确有并发写入者时先只读调查。
- 分块提交，只暂存本次明确路径；不把旧实验整条合并回来。分支/远程操作服从当轮用户授权，只推 `origin`，`upstream` 仅作参考。
- 临时脚本、导出物放在对话 artifact 目录或仓库 `work/`，不散落到仓库源码树。
- 参考实现（如 HyperCustomSuite、HyperIsland）只用于行为与接口研究，遵守其许可证，不做整段搬运式抄袭。

## 工程风格

- 最小可靠改动：一次提交只解决一件事；修 Bug 先补一个失败再通过的测试；不因小需求引入新抽象层、新配置项或新回调。
- 禁止无证据防御：不新增 try/catch、重试、超时、空值兜底或参数校验，除非该失败模式真实发生过或产品约束要求。确需兜底时写一行原因并记一次日志，不静默降级。
- 删除是合法修复：死代码直接删，被取代的旧路径同批删除。
- 巨型文件只减不增；超过约 1500 行的既有文件，能整体搬出就搬出，否则原地最小修改。
- 验证从最窄开始：先跑受影响模块的单测，再集中回归；不为未改动路径补防御性测试。
- 诊断数据是用户自愿导出的本地文件：只打码凭据/令牌/密码字段与默认模式下的正文，其余原样记录；新增打码先改清单。

## 产品约束

1. 面向 Root＋LSPosed，入口为 API 82 `MainHook`。不恢复无 Root 模式、系统无障碍服务声明或 `content_capture_mode` 来源选择。Root helper 的 UiAutomation 节点读取不等于 AccessibilityService。
2. 按压使用 Root evdev 时长/位移，默认 600ms，可调 250–3000ms，保留合法旧配置与旧键。单指长按达到时长显示预览，继续按住拖动，未拖就松手取消；第二指在单指确认前加入则升级为双指，自第二指加入起独立计时，达到时长即分词，图片先识字。确认后的手指数变化不重新指定出口，也不允许迟到的第二指加入单指拖拽。不得把原始 evdev 轴值当屏幕 px 阈值。不再接入 `probe/`。
3. Root 流进入活动拖拽后是唯一权威输入。真实 UP/CANCEL 决定结束；Portal `cancelTask`、257/258、重复 pick 不能提前结束会话。cancelTask/257 在真实结束后回放以复位宿主，258 移动取消继续抑制。不得混入旧 MIUI 监听或凭私有控制码伪造松手。
4. 拖拽预览与边缘菜单保持 `FLAG_NOT_TOUCHABLE`、被动跟手；交互窗口（分词、中转站）按各自策略处理，不能扩成所有窗口永久穿透。退出/取消/服务销毁必须释放窗口、任务、Bitmap、InputMonitor，旧回调不得影响新会话。
5. Hook 精确限制包、进程、类和方法；作用域以 `MainHook.java` 与 `res/values/arrays.xml` 核对。不加入/强停 `com.miui.contentcatcher`，不批量杀系统进程，不全局关闭 phantom/内存回收。普通运行时不导入 Xposed，仅 Hook 入口/适配层使用。
6. 传送门 5.1.5 私有接口不可猜测改名或控制码；跨版本先核对目标实现。沿用其原生 `TextContentExtensionService`，不恢复 Provider-only 缓存进程保活。模块注入以当前构建＋存活 Binder/PID 为准，不把进程存在、普通 get_settings、历史报告或命令零退出码当功能可用。
7. Root、模块注入、服务、输入、取词、悬浮窗、OCR 分别判断状态；证据不足是未知，不能写成未授权。
8. 配置由模块 UID 私有 SharedPreferences 保存，Provider 受限读取；不改 world-readable，不清用户数据或用重置配置掩盖问题。边缘距离按 dp、速度按 dp/s；数据库降级前先备份。
9. 分享图片保留 `data`、`EXTRA_STREAM`、`ClipData`、MIME 与 read grant 组合；ShareImageProvider 的 UUID 能力 URI 与显式 grant 不随意收紧，stage/grant/revoke 仍限模块/Portal UID。公开图库副本不默认开启。
10. 目标是内容直接拖放至当前聊天，接收方决定处理。不恢复透明填框或联系人选择器替代。drop accepted/startActivity 成功不等于发送成功。取消/拒绝保留内容与选区；图文混选未支持时明确拒绝。
11. 不把截图/OCR 区域冒充微信原媒体。原媒体只信任验证过的 Portal 来源；节点缩略图必须保留 NODE_THUMBNAIL 来源并标注“缩略图”，不开放泛 OCR 区域或 UNKNOWN 图片拖拽。节点只在明确请求、按压分类/确认或主动点取时读取，不空闲遍历或截图。
12. UiAutomation 全局只有一个注册位，可能被其他无障碍/自动化应用（如 GKD）占用：不抢占他人会话，也不运行会抢注册位的 `uiautomator dump`；取词按“可选能力”处理，不可用时说明占用方并降级，不影响拖拽与手势。剪贴板文字/URI 仅经 stdin，不改 AppOps 掩盖失败，不清理用户暂存或照片。
13. 采用现有 Miuix/HyperGlass 主题与组件，保留返回、编辑、取消选择语义；浮层不注入全屏动效。
14. 原生复制提醒/复制直达沿用系统入口；不恢复旧自绘全局气泡或全局剪贴板 Hook。不绕过小米翻译 CTA，不把 Root UID0 当 system UID1000。现代玻璃有 ROM 支持限制与回退，不承诺所有 ROM。
15. 焦点通知/超级岛走系统原生协议（`miui.focus.*`）；不实现绕过系统白名单或焦点通知准入的开关。未获放行时如实展示状态并回退普通通知。

## 必要检查

构建用 JDK21，输出 Java/Kotlin 17；SDK 37，build-tools 37.0.0；AGP/Gradle 以项目文件为准。不读取或输出签名口令。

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

实机操作以当轮授权为准：不抢占正在操作的界面，不发送私人消息，不清数据；安装后核对实际版本与证书，不把安装、热重载或单测通过当成所有宿主已加载。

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
