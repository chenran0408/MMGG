package com.leaf.hyperdragshare.codex

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Blocklist
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.hyperglass.ui.theme.HyperAppTheme
import com.hyperglass.ui.theme.HyperThemeActivity
import com.hyperglass.ui.theme.HyperThemeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt


internal sealed interface SettingsRoute : NavKey, java.io.Serializable {
    data object Main : SettingsRoute
    data object Visibility : SettingsRoute
    data object Order : SettingsRoute
    data object Blacklist : SettingsRoute
    data object Games : SettingsRoute
    data object About : SettingsRoute
    data object Diagnostics : SettingsRoute
    data object ProblemDiagnostics : SettingsRoute
    data class Module(val module: SettingModule, val focusId: String? = null) : SettingsRoute
    data object BottomTargets : SettingsRoute
    data object HoneycombLayout : SettingsRoute
    data object HoneycombTargets : SettingsRoute
    data object Licenses : SettingsRoute
    data object GestureTutorial : SettingsRoute
}

internal fun SettingEntry.openSearchResult(): SettingsRoute? = when {
    isUnifiedDiagnosticsEntryId(id) -> SettingsRoute.ProblemDiagnostics
    enabled && open != null -> { open.invoke(); null }
    else -> SettingsRoute.Module(module, id)
}

private val settingsBackStackSaver = listSaver<SnapshotStateList<NavKey>, SettingsRoute>(
    save = { stack -> stack.filterIsInstance<SettingsRoute>() },
    restore = { routes -> mutableStateListOf<NavKey>().apply { addAll(routes) } },
)

@Composable
fun DragShareSettingsApp(context: Context, theme: HyperThemeState, openGestures: Boolean = false) {
    var settings by remember { mutableStateOf(DragShareSettings.readLocal(context)) }
    val backStack = rememberSaveable(saver = settingsBackStackSaver) { mutableStateListOf<NavKey>(SettingsRoute.Main).apply {
        if (openGestures) add(SettingsRoute.Module(SettingModule.GESTURES))
    } }
    var gestureCategoryId by remember { mutableStateOf<String?>(null) }
    val settingsScrollPositions = rememberSaveable(saver = SettingsScrollPositionStore.Saver) {
        SettingsScrollPositionStore()
    }
    val currentTheme = rememberUpdatedState(theme)

    val persist: (DragShareSettingsMutation) -> DragShareSettings = { mutation ->
        val next = updateDragShareSettingsWithNotice(context, settings, mutation)
        settings = next
        next
    }
    HyperAppTheme(theme) {
        val dark = when (theme.mode) {
            ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> true
            ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> false
            else -> androidx.compose.foundation.isSystemInDarkTheme()
        }
        var runtimeAction by rememberSaveable { mutableStateOf<RuntimeAction?>(null) }
        val openTargets: (String) -> Unit = { group ->
            backStack.add(when (group) {
                "bottom" -> SettingsRoute.BottomTargets
                "honeycomb" -> SettingsRoute.HoneycombTargets
                else -> error("Unknown gesture target group: $group")
            })
        }
        val legacyGesturePrefs = remember(context) {
            com.leaf.hyperdragshare.gestures.config.ConfigStore(context).preferences()
        }
        val legacyGestureEnabled = legacyGesturePrefs.getBoolean(
            com.leaf.hyperdragshare.gestures.config.ConfigContract.KEY_ENABLED,
            com.leaf.hyperdragshare.gestures.config.ConfigContract.DEFAULT_ENABLED,
        )
        val (featureEntries, featureFlags, portalRestartPending, gesturesRestartPending) = hookFeatureSettingEntries(
            context, legacyGestureEnabled,
            onApply = { runtimeAction = RuntimeAction.Android },
        )
        val activationMonitor = rememberActivationMonitor(context, featureFlags?.portal, portalRestartPending)
        val directory = (featureEntries + portalSettingEntries(context, settings,
            overlayGranted = activationMonitor.overlayGranted,
            portalEnabled = featureFlags?.portal, portalRestartPending = portalRestartPending,
            onRuntimeAction = { runtimeAction = it },
            onOpenVisibility = { backStack.add(SettingsRoute.Visibility) },
            onOpenOrder = { backStack.add(SettingsRoute.Order) },
            onOpenBlacklist = { backStack.add(SettingsRoute.Blacklist) },
            onOpenGames = { backStack.add(SettingsRoute.Games) },
            onOpenAbout = { backStack.add(SettingsRoute.About) }, persist = persist,
            onOpenProblemDiagnostics = { backStack.add(SettingsRoute.ProblemDiagnostics) },
            onOpenGestureTutorial = { backStack.add(SettingsRoute.GestureTutorial) },
        ) + gestureSettingEntries(
            context,
            gesturesEnabled = featureFlags?.gestures(legacyGestureEnabled) ?: legacyGestureEnabled,
            onManageTargets = openTargets,
            previewPageActive = (backStack.lastOrNull() as? SettingsRoute.Module)?.module
                == SettingModule.GESTURES
                && gestureCategoryId == "bottom",
        )).sortedWith(
            compareBy({ it.module.ordinal }, { it.module.groups.indexOf(it.group) }))
        val currentDirectory = rememberUpdatedState(directory)
        val currentSettings = rememberUpdatedState(settings)
        val currentPersist = rememberUpdatedState(persist)
        val currentActivationMonitor = rememberUpdatedState(activationMonitor)
        val settingsEntryProvider = remember(backStack) {
            entryProvider<NavKey> {
                entry(SettingsRoute.Main) {
                    SettingsHomePage(
                        context, currentDirectory.value,
                        currentTheme.value,
                        isCurrent = backStack.lastOrNull() == SettingsRoute.Main,
                        activation = currentActivationMonitor.value,
                        onOpenDiagnostics = { backStack.add(SettingsRoute.Diagnostics) },
                        onOpenModule = { backStack.add(SettingsRoute.Module(it)) },
                        onOpenResult = { entry -> entry.openSearchResult()?.let { backStack.add(it) } },
                    )
                }
                entry<SettingsRoute.Module> { route ->
                    SettingsModulePage(route.module, currentDirectory.value.filter { it.module == route.module },
                        route.focusId, settingsScrollPositions, backStack.lastOrNull() == route,
                        onGestureCategoryChanged = { gestureCategoryId = it },
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) })
                }
                entry(SettingsRoute.BottomTargets) {
                    GestureTargetsContent(context, "bottom", onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    })
                }
                entry(SettingsRoute.HoneycombTargets) {
                    GestureTargetsContent(context, "honeycomb", onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    }, onEditHoneycombLayout = { backStack.add(SettingsRoute.HoneycombLayout) })
                }
                entry(SettingsRoute.HoneycombLayout) {
                    val store = remember(context) {
                        com.leaf.hyperdragshare.gestures.config.ConfigStore(context)
                    }
                    GestureHoneycombLayout(store, onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    })
                }
                entry(SettingsRoute.Visibility) {
                    VisibilityPage(
                        context = context,
                        settings = currentSettings.value,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        persist = currentPersist.value,
                    )
                }
                entry(SettingsRoute.Order) {
                    OrderPage(
                        context = context,
                        settings = currentSettings.value,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        persist = currentPersist.value,
                    )
                }
                entry(SettingsRoute.Blacklist) {
                    AccessibilityBlacklistPage(
                        context = context,
                        settings = currentSettings.value,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        persist = currentPersist.value,
                    )
                }
                entry(SettingsRoute.Games) {
                    GameAppsPage(
                        context = context,
                        settings = currentSettings.value,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        persist = currentPersist.value,
                    )
                }
                entry(SettingsRoute.About) {
                    DragShareAboutPage(
                        context = context,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        onOpenLicenses = { backStack.add(SettingsRoute.Licenses) },
                        onOpenDiagnostics = { backStack.add(SettingsRoute.Diagnostics) },
                    )
                }
                entry(SettingsRoute.Licenses) {
                    DragShareOpenSourceLicensePage(
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                    )
                }
                entry(SettingsRoute.GestureTutorial) {
                    GestureTutorialPage(settings = currentSettings.value, onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    })
                }
                entry(SettingsRoute.Diagnostics) {
                    ActivationDiagnosticsPage(
                        context = context,
                        monitor = currentActivationMonitor.value,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        onOpenProblemDiagnostics = { backStack.add(SettingsRoute.ProblemDiagnostics) },
                    )
                }
                entry(SettingsRoute.ProblemDiagnostics) {
                    ProblemDiagnosticsPage(
                        context = context,
                        monitor = currentActivationMonitor.value,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        onOpenTouchDiagnostics = {
                            context.startActivity(
                                Intent(context, TouchProbeActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                }
            }
        }
        val entries = rememberDecoratedNavEntries(
            backStack = backStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            entryProvider = settingsEntryProvider,
        )

        SyncSystemBars(dark)
        CompositionLocalProvider(LocalGesturesRestartPending provides gesturesRestartPending) {
            NavDisplay(
                entries = entries,
                modifier = Modifier.fillMaxSize(),
                onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            )
        }
        RuntimeActionDialog(context, runtimeAction, onDismiss = { runtimeAction = null },
            onAppReloaded = activationMonitor.refresh)
    }
}

@Composable
internal fun portalSettingEntries(
    context: Context,
    settings: DragShareSettings,
    overlayGranted: Boolean,
    portalEnabled: Boolean?,
    portalRestartPending: Boolean,
    onRuntimeAction: (RuntimeAction) -> Unit,
    onOpenVisibility: () -> Unit,
    onOpenOrder: () -> Unit,
    onOpenBlacklist: () -> Unit,
    onOpenGames: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenProblemDiagnostics: () -> Unit,
    onOpenGestureTutorial: () -> Unit,
    persist: (DragShareSettingsMutation) -> DragShareSettings,
): List<SettingEntry> {
    val coroutineScope = rememberCoroutineScope()
    var copyDirectEnabled by remember(context) {
        mutableStateOf(IntegrationSettings.isCopyDirectEnabled(context))
    }
    val copyDirectBrowserChoices = remember(context) { CopyDirectBrowser.choices(context) }
    var copyDirectBrowserPackage by remember(context) {
        mutableStateOf(IntegrationSettings.getCopyDirectBrowserPackage(context))
    }
    val copyDirectBrowserUnavailable = copyDirectBrowserPackage.isNotEmpty() &&
        copyDirectBrowserChoices.none { it.packageName == copyDirectBrowserPackage }
    val copyDirectBrowserItems = remember(copyDirectBrowserChoices, copyDirectBrowserUnavailable) {
        buildList {
            if (copyDirectBrowserUnavailable) add("已选浏览器不可用，请重新选择")
            addAll(copyDirectBrowserChoices.map { it.label })
        }
    }
    val copyDirectBrowserIndex = if (copyDirectBrowserUnavailable) {
        0
    } else {
        copyDirectBrowserChoices.indexOfFirst { it.packageName == copyDirectBrowserPackage }
            .coerceAtLeast(0)
    }
    var backTapMode by remember(context) {
        mutableIntStateOf(IntegrationSettings.getBackTapMode(context))
    }
    var savingBackTap by remember { mutableStateOf(false) }
    val currentBackTapFeedback by rememberUpdatedState(backTapSavedMessage(portalEnabled, portalRestartPending))
    var trustServiceRiskDisabled by remember(context) {
        mutableStateOf(IntegrationSettings.isTrustServiceRiskDetectionDisabled(context))
    }
    var aicrGlobalSignatureAccessEnabled by remember(context) {
        mutableStateOf(IntegrationSettings.isAicrGlobalSignatureAccessEnabled(context))
    }
    var selectionHapticEnabled by remember(context) {
        mutableStateOf(BigBangSettings.isSelectionHapticEnabled(context))
    }
    var exitAfterCopyEnabled by remember(context) {
        mutableStateOf(BigBangSettings.isExitAfterCopyEnabled(context))
    }
    var launcherIconEnabled by remember(context) {
        mutableStateOf(LauncherIconSettings.isEnabled(context))
    }
    var edgeTriggerDp by remember(settings.edgeTriggerDp) {
        mutableFloatStateOf(settings.edgeTriggerDp.toFloat())
    }
    var scrollSpeed by remember(settings.scrollSpeedDpPerSecond) {
        mutableFloatStateOf(settings.scrollSpeedDpPerSecond.toFloat())
    }
    var simpleOpacity by remember(settings.simpleMenuOpacityPercent) {
        mutableFloatStateOf(settings.simpleMenuOpacityPercent.toFloat())
    }
    var simpleCornerRadius by remember(settings.simpleMenuCornerRadiusDp) {
        mutableFloatStateOf(settings.simpleMenuCornerRadiusDp.toFloat())
    }
    var simpleEdgeDistance by remember(settings.simpleMenuEdgeDistanceDp) {
        mutableFloatStateOf(settings.simpleMenuEdgeDistanceDp.toFloat())
    }
    var twoFingerLongPressTimeout by remember(settings.twoFingerLongPressTimeoutMillis) {
        mutableFloatStateOf(settings.twoFingerLongPressTimeoutMillis.toFloat())
    }
    var iconOpacity by remember(settings.iconOpacityPercent) {
        mutableFloatStateOf(settings.iconOpacityPercent.toFloat())
    }
    var modernBlurRadius by remember(settings.modernBlurRadiusDp) {
        mutableFloatStateOf(settings.modernBlurRadiusDp.toFloat())
    }
    var modernGlassOpacity by remember(settings.modernGlassOpacityPercent) {
        mutableFloatStateOf(settings.modernGlassOpacityPercent.toFloat())
    }
    val cleanupPrefs = remember(context) { context.getSharedPreferences(SharedImageCleanupJob.PREFS, Context.MODE_PRIVATE) }
    var cleanupError by remember(cleanupPrefs) { mutableStateOf(cleanupPrefs.getString(SharedImageCleanupJob.LAST_ERROR, null)) }
    DisposableEffect(cleanupPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == SharedImageCleanupJob.LAST_ERROR) cleanupError = prefs.getString(key, null)
        }
        cleanupPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { cleanupPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val entries = mutableListOf<SettingEntry>()
    val dragSharingEnabled = settings.textSharingEnabled || settings.imageSharingEnabled
    val dragSharingPrerequisite = if (dragSharingEnabled) null else "先启用文字分享或图片分享"
    fun row(
        id: String, title: String, module: SettingModule, group: String,
        summary: String = "", keywords: String = "", icon: androidx.compose.ui.graphics.vector.ImageVector = settingGroupIcon(module, group),
        enabled: Boolean = true, prerequisite: String? = null, open: (() -> Unit)? = null,
        body: @Composable (String, String, Boolean) -> Unit,
    ) {
        entries += SettingEntry(id, title, module, group, summary, keywords, icon, enabled, prerequisite, open) {
            body(title, summary, it)
        }
    }
    fun navigationRow(
        id: String,
        title: String,
        module: SettingModule,
        group: String,
        summary: String,
        keywords: String = "",
        icon: androidx.compose.ui.graphics.vector.ImageVector = settingGroupIcon(module, group),
        enabled: Boolean = true,
        prerequisite: String? = null,
        onClick: () -> Unit,
    ) {
        row(id, title, module, group, summary, keywords, icon, enabled, prerequisite, onClick) {
            rowTitle, rowSummary, rowEnabled ->
            ArrowPreference(
                title = rowTitle,
                summary = rowSummary.ifBlank { null },
                enabled = rowEnabled,
                onClick = onClick,
            )
        }
    }
    entries += thumbTriggerEntries(context, settings) { timeout ->
        persist { _ ->
            setAccessibilityLongPressTimeoutMillis(timeout)
        }
    }
    row("drag.disableSingleFingerInLandscape", "横屏时禁用单指长按", SettingModule.PORTAL, "触发与识别",
        summary = "双指长按分词仍可使用",
        keywords = "横屏 单指 长按 拖拽 误触",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.disableSingleFingerInLandscape,
            onCheckedChange = { disabled ->
                persist { _ -> setDisableSingleFingerInLandscape(disabled) }
            },
            enabled = enabled,
        )
    }
    row("drag.twoFingerLongPressTimeout", "双指分词确认时间", SettingModule.PORTAL, "触发与识别",
        summary = "开启按压触发后生效。从第二指按下开始计时",
        keywords = "双指 长按 时间 毫秒 分词 大爆炸 触发 拖拽 单指 第二指",
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            summary = summary,
            value = twoFingerLongPressTimeout,
            valueText = "${twoFingerLongPressTimeout.roundToInt()} ms",
            valueRange = DragShareSettings.MIN_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS.toFloat()
                ..DragShareSettings.MAX_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS.toFloat(),
            steps = 24,
            showKeyPoints = true,
            keyPoints = listOf(250f, 600f, 1200f, 2000f, 3000f),
            onValueChange = { twoFingerLongPressTimeout = it },
            onValueChangeFinished = {
                persist { _ -> setTwoFingerLongPressTimeoutMillis(twoFingerLongPressTimeout.roundToInt()) }
            },
            enabled = enabled,
        )
    }
    row("stash.island", "超级岛中转站", SettingModule.PORTAL, "中转站",
        summary = "单指拖拽时在顶部显示超级岛，松手存入中转站",
        keywords = "超级岛 岛 拖拽 存入",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.stashIslandEnabled,
            onCheckedChange = { checked -> persist { _ -> setStashIslandEnabled(checked) } },
            enabled = enabled,
        )
    }
    val openStash = { StashOverlayPanel.show(context); Unit }
    navigationRow("stash.open", "打开侧边中转站", SettingModule.PORTAL, "中转站",
        summary = "临时收集图文，按住内容拖出",
        icon = MiuixIcons.Symbol.Folder.toImageVector(), onClick = openStash,
    )
    RuntimeAction.entries.forEach { action ->
        val common = action == RuntimeAction.ReloadApps
        navigationRow(
            if (common) "runtime.reload" else "runtime.restart.${action.name}",
            action.title, SettingModule.GENERAL,
            if (common) "运行与权限" else "高级重启",
            summary = "",
            keywords = if (common) "热重载 重载模块 应用进程 复制直达 作用域" else "重启 重载系统框架",
            onClick = { onRuntimeAction(action) },
        )
    }
    row("trustservice.disableRisk", "禁用风险检测", SettingModule.GENERAL, "运行与权限",
        summary = "用于 MiTrustService 连接受限。修改后仅重载 MiTrustService，可能中断连接。",
        keywords = "MiTrustService MRM 风险 root 系统服务 Hook",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = trustServiceRiskDisabled,
            onCheckedChange = { disabled ->
                IntegrationSettings.setTrustServiceRiskDetectionDisabled(context, disabled)
                trustServiceRiskDisabled = disabled
                coroutineScope.launch {
                    val failure = withContext(Dispatchers.IO) {
                        try {
                            ScopeRestart.reloadTrustService()
                            null
                        } catch (error: java.io.IOException) {
                            DragShareLog.w(
                                "DragShare/TrustService",
                                "MiTrustService restart failed",
                                error,
                            )
                            error.message ?: error.javaClass.simpleName
                        }
                    }
                    Toast.makeText(
                        context,
                        if (failure == null) {
                            "设置已保存，已请求重载 MiTrustService"
                        } else {
                            "设置已保存，但 MiTrustService 重启失败：$failure"
                        },
                        Toast.LENGTH_LONG,
                    ).show()
                }
            },
            enabled = enabled,
        )
    }
    row(
        "aicr.globalSignatureAccess",
        "全局兼容澎湃 AI 引擎签名校验",
        SettingModule.GENERAL,
        "运行与权限",
        summary = "开启后，普通应用可通过 AICR Core 的指定系统签名比较；插件版本、能力和其他权限检查仍有效。调用方提交的文字或图片会交给 AICR 处理。默认关闭。",
        keywords = "AICR 小米 澎湃AI 白名单 签名 全局 所有应用 OCR 条码权限",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = aicrGlobalSignatureAccessEnabled,
            onCheckedChange = { allow ->
                IntegrationSettings.setAicrGlobalSignatureAccessEnabled(context, allow)
                aicrGlobalSignatureAccessEnabled = allow
                Toast.makeText(context, "已保存；从下一次 AICR Core 请求起生效", Toast.LENGTH_SHORT).show()
            },
            enabled = enabled,
        )
    }
    cleanupError?.let { message ->
        row("stash.cleanupError", "上次暂存图片清理未完成", SettingModule.GENERAL, "工具与诊断", summary = message) {
            title, summary, _ -> BasicComponent(title = title, summary = summary)
        }
    }
    row("ocr.backtap", "背部轻敲启动屏幕识字", SettingModule.PORTAL, "触发与识别",
        summary = "使用系统框架作用域",
        keywords = "识字 OCR 屏幕 双击 三击",
    ) { title, summary, enabled ->
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = listOf("关闭", "双击", "三击", "双击和三击"),
            selectedIndex = backTapMode,
            onSelectedIndexChange = { selected ->
                if (savingBackTap) return@OverlayDropdownPreference
                savingBackTap = true
                val previousMode = backTapMode
                val requestedMode = BackTapMode.normalize(selected)
                IntegrationSettings.setBackTapMode(context, requestedMode)
                backTapMode = requestedMode
                coroutineScope.launch {
                    val applied = withContext(Dispatchers.IO) {
                        IntegrationSettings.syncBackTapModeAsRoot(context)
                    }
                    if (!applied) {
                        IntegrationSettings.setBackTapMode(context, previousMode)
                        backTapMode = previousMode
                        Toast.makeText(
                            context,
                            "写入系统设置失败，请确认 Root 已授权",
                            Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            if (requestedMode == BackTapMode.OFF) "已关闭背部轻敲识字" else currentBackTapFeedback,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    savingBackTap = false
                }
            },
            enabled = enabled && !savingBackTap,
        )
    }

    navigationRow("avoid.blacklist", "应用黑名单", SettingModule.PORTAL, "应用避让",
        summary = "自动取词和 Hyper 手势共用此名单；桌面、输入法的内置排除只影响取词",
        keywords = "黑名单 取词 手势 排除", icon = MiuixIcons.Symbol.Blocklist.toImageVector(),
        onClick = onOpenBlacklist,
    )

    row("avoid.games", "游戏内暂停自动触发", SettingModule.PORTAL, "应用避让",
        summary = "游戏中暂停自动取词和 Hyper 手势；手动点取、主动识屏仍可用",
        keywords = "游戏 取词 手势 避让",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.pauseAutomaticInGames,
            onCheckedChange = { enabled ->
                persist { _ ->
                    setPauseAutomaticInGames(enabled)
                }
            },
            enabled = enabled,
        )
    }

    navigationRow("avoid.gameApps", "手动添加游戏", SettingModule.PORTAL, "应用避让",
        summary = if (settings.manualGamePackages.isEmpty()) {
            "手动选择应用，自动取词和 Hyper 手势均会避让"
        } else {
            "已选 ${settings.manualGamePackages.size} 个；自动取词和 Hyper 手势均会避让"
        },
        keywords = "游戏 名单 手动 添加",
        onClick = onOpenGames,
    )

    row("segmentation.haptic", "选词触感反馈", SettingModule.PORTAL, "分词与取用",
        keywords = "选词 震动 触感",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = selectionHapticEnabled,
            onCheckedChange = { enabled ->
                BigBangSettings.setSelectionHapticEnabled(context, enabled)
                selectionHapticEnabled = enabled
                Toast.makeText(context, "下次分词选词时生效", Toast.LENGTH_SHORT).show()
            },
            enabled = enabled,
        )
    }

    row("segmentation.exitCopy", "复制后退出", SettingModule.PORTAL, "分词与取用",
        keywords = "分词 复制 退出",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = exitAfterCopyEnabled,
            onCheckedChange = { enabled ->
                BigBangSettings.setExitAfterCopyEnabled(context, enabled)
                exitAfterCopyEnabled = enabled
                Toast.makeText(context, "下次在分词面板复制时生效", Toast.LENGTH_SHORT).show()
            },
            enabled = enabled,
        )
    }

    row("drag.text", "启用文字分享", SettingModule.PORTAL, "拖拽分享",
        keywords = "文字 分享 拖拽",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.textSharingEnabled,
            onCheckedChange = { checked ->
                persist { _ ->
                    setTextSharingEnabled(checked)
                }
            },
            enabled = enabled,
        )
    }

    row("drag.image", "启用图片分享", SettingModule.PORTAL, "拖拽分享",
        keywords = "图片 分享 拖拽",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.imageSharingEnabled,
            onCheckedChange = { checked ->
                persist { _ ->
                    setImageSharingEnabled(checked)
                }
            },
            enabled = enabled,
        )
    }

    navigationRow("drag.targets", "拖拽分享目标", SettingModule.PORTAL, "拖拽分享",
        summary = "按应用分别控制每个分享入口",
        keywords = "分享目标 应用 显示 隐藏 菜单可见性",
        icon = MiuixIcons.Symbol.Show.toImageVector(), onClick = onOpenVisibility,
    )

    navigationRow("drag.order", "拖拽分享目标排序", SettingModule.PORTAL, "拖拽分享",
        summary = "拖动应用条目调整显示顺序",
        keywords = "分享目标 应用 排序 菜单排序",
        icon = MiuixIcons.Symbol.Sort1.toImageVector(), onClick = onOpenOrder,
    )

    row("stash.storage", "图片暂存", SettingModule.PORTAL, "中转站",
        summary = "分享副本满24小时后在使用时清理，保留中转站原内容",
        keywords = "图片 暂存 清理",
    ) { title, summary, enabled ->
        BasicComponent(
            title = title,
            summary = summary,
        )
    }

    row("drag.style", "拖拽样式", SettingModule.PORTAL, "拖拽菜单外观",
        summary = "现代样式含选中弹起、发光与柔光玻璃；系统不支持时使用普通模糊",
        keywords = "简洁 流光 环形 现代 选中目标 弹起 动画 发亮 柔光 玻璃",
        enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite,
    ) { title, summary, enabled ->
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = listOf("简洁", "流光", "环形", "现代"),
            selectedIndex = settings.uiStyle.coerceIn(0, 3),
            onSelectedIndexChange = { selected ->
                persist { _ ->
                    setUiStyle(selected.coerceIn(0, 3))
                }
            },
            enabled = enabled,
        )
    }

    row("drag.position", "菜单出现位置", SettingModule.PORTAL, "拖拽菜单外观",
        summary = "靠近手：向左拖在左侧、向右拖在右侧；跟随拖拽边可切换四边",
        keywords = "菜单 顶部 底部 左侧 右侧 靠近手 跟随拖拽边 位置",
        enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite,
    ) { title, summary, enabled ->
        val positions = listOf(
            DragShareSettings.SIMPLE_MENU_POSITION_TOP,
            DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM,
            DragShareSettings.SIMPLE_MENU_POSITION_LEFT,
            DragShareSettings.SIMPLE_MENU_POSITION_RIGHT,
            DragShareSettings.SIMPLE_MENU_POSITION_NEAR_HAND,
            DragShareSettings.SIMPLE_MENU_POSITION_DRAG_EDGE,
        )
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = listOf("顶部", "底部", "左侧", "右侧", "靠近手", "跟随拖拽边"),
            selectedIndex = settings.simpleMenuPosition.coerceIn(0, positions.lastIndex),
            onSelectedIndexChange = { selected ->
                persist { _ ->
                    setSimpleMenuPosition(positions[selected.coerceIn(0, positions.lastIndex)])
                }
            },
            enabled = enabled,
        )
    }

    row("drag.simple.opacity", "背景不透明度", SettingModule.PORTAL, "拖拽菜单外观",
        summary = "",
        keywords = "简洁 背景 透明",
        enabled = dragSharingEnabled && settings.uiStyle == DragShareSettings.STYLE_SIMPLE,
        prerequisite = dragSharingPrerequisite ?: "选择简洁拖拽样式后可调整",
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            value = simpleOpacity,
            valueText = "${simpleOpacity.roundToInt()}%",
            valueRange = DragShareSettings.MIN_SIMPLE_MENU_OPACITY_PERCENT.toFloat()
                ..DragShareSettings.MAX_SIMPLE_MENU_OPACITY_PERCENT.toFloat(),
            steps = 15,
            showKeyPoints = true,
            keyPoints = listOf(20f, 40f, 60f, 80f, 100f),
            onValueChange = { simpleOpacity = it },
            onValueChangeFinished = {
                persist { _ ->
                    setSimpleMenuOpacityPercent(simpleOpacity.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    row("drag.simple.radius", "背景圆角", SettingModule.PORTAL, "拖拽菜单外观",
        summary = "",
        keywords = "简洁 背景 圆角",
        enabled = dragSharingEnabled && settings.uiStyle == DragShareSettings.STYLE_SIMPLE,
        prerequisite = dragSharingPrerequisite ?: "选择简洁拖拽样式后可调整",
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            value = simpleCornerRadius,
            valueText = "${simpleCornerRadius.roundToInt()} dp",
            valueRange = DragShareSettings.MIN_SIMPLE_MENU_CORNER_RADIUS_DP.toFloat()
                ..DragShareSettings.MAX_SIMPLE_MENU_CORNER_RADIUS_DP.toFloat(),
            steps = 16,
            showKeyPoints = true,
            keyPoints = listOf(0f, 8f, 16f, 24f, 32f),
            onValueChange = { simpleCornerRadius = it },
            onValueChangeFinished = {
                persist { _ ->
                    setSimpleMenuCornerRadiusDp(simpleCornerRadius.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    row("drag.simple.edge", "菜单到屏幕边缘距离", SettingModule.PORTAL, "拖拽菜单外观",
        summary = "简洁与现代样式使用此距离；底侧菜单会向上留出间距，并按可用安全区域定位。",
        keywords = "简洁 菜单 边缘 距离",
        enabled = dragSharingEnabled && (settings.uiStyle == DragShareSettings.STYLE_SIMPLE
                || settings.uiStyle == DragShareSettings.STYLE_MODERN),
        prerequisite = dragSharingPrerequisite ?: "选择简洁或现代拖拽样式后可调整",
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            value = simpleEdgeDistance,
            valueText = "${simpleEdgeDistance.roundToInt()} dp",
            valueRange = DragShareSettings.MIN_SIMPLE_MENU_EDGE_DISTANCE_DP.toFloat()
                ..DragShareSettings.MAX_SIMPLE_MENU_EDGE_DISTANCE_DP.toFloat(),
            steps = 16,
            showKeyPoints = true,
            keyPoints = listOf(0f, 8f, 16f, 32f, 64f),
            onValueChange = { simpleEdgeDistance = it },
            onValueChangeFinished = {
                persist { _ ->
                    setSimpleMenuEdgeDistanceDp(simpleEdgeDistance.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    val modernEnabled = dragSharingEnabled && settings.uiStyle == DragShareSettings.STYLE_MODERN
    row("drag.modern.nativeGlass", "优先使用原生柔光玻璃", SettingModule.PORTAL, "拖拽菜单外观",
        summary = "关闭或材质不可用时使用普通窗口模糊，系统不支持模糊时使用纯色",
        enabled = modernEnabled, prerequisite = dragSharingPrerequisite ?: "选择现代拖拽样式后可调整",
    ) { title, summary, enabled ->
        SwitchPreference(title = title, summary = summary, enabled = enabled,
            checked = settings.modernNativeGlassEnabled,
            onCheckedChange = { value -> persist { _ -> setModernNativeGlassEnabled(value) } })
    }
    row("drag.modern.blur", "模糊半径", SettingModule.PORTAL, "拖拽菜单外观",
        keywords = "现代 柔光 玻璃 背景 模糊",
        enabled = dragSharingEnabled && settings.uiStyle == DragShareSettings.STYLE_MODERN,
        prerequisite = dragSharingPrerequisite ?: "选择现代拖拽样式后可调整",
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            summary = summary,
            value = modernBlurRadius,
            valueText = "${modernBlurRadius.roundToInt()} dp",
            valueRange = DragShareSettings.MIN_MODERN_BLUR_RADIUS_DP.toFloat()
                ..DragShareSettings.MAX_MODERN_BLUR_RADIUS_DP.toFloat(),
            steps = 30,
            showKeyPoints = true,
            keyPoints = listOf(0f, 20f, 40f, 60f, 100f, 150f),
            onValueChange = { modernBlurRadius = it },
            onValueChangeFinished = {
                persist { _ ->
                    setModernBlurRadiusDp(modernBlurRadius.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    row("drag.modern.opacity", "底板不透明度", SettingModule.PORTAL, "拖拽菜单外观",
        summary = if (modernBlurRadius.roundToInt() == 0) "模糊半径为 0，当前使用纯色底板" else "系统支持窗口模糊时生效",
        keywords = "现代 柔光 玻璃 底板 透明 不透明度",
        enabled = modernEnabled && modernBlurRadius.roundToInt() > 0,
        prerequisite = if (modernEnabled) null else dragSharingPrerequisite ?: "选择现代拖拽样式后可调整",
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            summary = summary,
            value = modernGlassOpacity,
            valueText = "${modernGlassOpacity.roundToInt()}%",
            valueRange = DragShareSettings.MIN_MODERN_GLASS_OPACITY_PERCENT.toFloat()
                ..DragShareSettings.MAX_MODERN_GLASS_OPACITY_PERCENT.toFloat(),
            steps = 8,
            showKeyPoints = true,
            keyPoints = listOf(68f, 76f, 84f, 92f, 100f),
            onValueChange = { modernGlassOpacity = it },
            onValueChangeFinished = {
                persist { _ ->
                    setModernGlassOpacityPercent(modernGlassOpacity.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    row("drag.icons.opacity", "图标不透明度", SettingModule.PORTAL, "拖拽菜单外观",
        summary = "同时影响应用图标和名称",
        keywords = "分享菜单 图标 透明",
        enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite,
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            summary = summary,
            value = iconOpacity,
            valueText = "${iconOpacity.roundToInt()}%",
            valueRange = DragShareSettings.MIN_ICON_OPACITY_PERCENT.toFloat()
                ..DragShareSettings.MAX_ICON_OPACITY_PERCENT.toFloat(),
            steps = 20,
            showKeyPoints = true,
            keyPoints = listOf(0f, 25f, 50f, 75f, 100f),
            onValueChange = { iconOpacity = it },
            onValueChangeFinished = {
                persist { _ ->
                    setIconOpacityPercent(iconOpacity.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    row("drag.blockTouch", "阻止背景滑动", SettingModule.PORTAL, "拖拽触摸与滚动",
        summary = "MMGG 开始后尝试取消原页面触摸",
        keywords = "拖拽 背景 触摸 滑动",
        enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite,
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.blockBackgroundScroll,
            onCheckedChange = { checked ->
                persist { _ ->
                    setBlockBackgroundScroll(checked)
                }
            },
            enabled = enabled,
        )
    }

    row("drag.close", "离开菜单区域时关闭", SettingModule.PORTAL, "拖拽触摸与滚动",
        summary = "离开菜单或触发区域后关闭；重新进入可再次打开",
        keywords = "分享菜单 离开 关闭",
        enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite,
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.closeMenuWhenPointerLeaves,
            onCheckedChange = { checked ->
                persist { _ ->
                    setCloseMenuWhenPointerLeaves(checked)
                }
            },
            enabled = enabled,
        )
    }

    row("drag.scrollEdge", "菜单边缘滚动范围", SettingModule.PORTAL, "拖拽触摸与滚动",
        summary = "靠近当前菜单两端时滚动（横屏左右、竖屏上下），每端最多约占菜单长度的一半。呼出距离下限为 72 dp，圆形菜单为 76 dp。",
        keywords = "边缘触发距离 滚动",
        enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite,
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            summary = summary,
            value = edgeTriggerDp,
            valueText = "${edgeTriggerDp.roundToInt()} dp",
            valueRange = DragShareSettings.MIN_EDGE_TRIGGER_DP.toFloat()
                ..DragShareSettings.MAX_EDGE_TRIGGER_DP.toFloat(),
            steps = 21,
            showKeyPoints = true,
            keyPoints = listOf(24f, 56f, 100f, 150f, 200f),
            onValueChange = { edgeTriggerDp = it },
            onValueChangeFinished = {
                persist { _ ->
                    setEdgeTriggerDp(edgeTriggerDp.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    row("drag.scrollSpeed", "滚动速度", SettingModule.PORTAL, "拖拽触摸与滚动",
        keywords = "分享菜单 滚动 速度",
        enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite,
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            summary = summary,
            value = scrollSpeed,
            valueText = "${scrollSpeed.roundToInt()} dp/s",
            valueRange = DragShareSettings.MIN_SCROLL_SPEED_DP_PER_SECOND.toFloat()
                ..DragShareSettings.MAX_SCROLL_SPEED_DP_PER_SECOND.toFloat(),
            steps = 26,
            showKeyPoints = true,
            keyPoints = listOf(120f, 320f, 560f, 800f, 1200f),
            onValueChange = { scrollSpeed = it },
            onValueChangeFinished = {
                persist { _ ->
                    setScrollSpeedDpPerSecond(scrollSpeed.roundToInt())
                }
            },
            enabled = enabled,
        )
    }

    row("copy.enabled", "复制直达与分词", SettingModule.COPY_DIRECT, "启用与触发",
        summary = "使用系统复制直达卡片，保留分词和指定浏览器，去除应用商店推广；需启用传送门/AICR作用域",
        keywords = "剪贴板 复制卡片 实体 识别 执行动作",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = copyDirectEnabled,
            onCheckedChange = { enabled ->
                IntegrationSettings.setCopyDirectEnabled(context, enabled)
                copyDirectEnabled = enabled
                if (enabled) coroutineScope.launch {
                    val ready = withContext(Dispatchers.IO) {
                        ModuleActivation.ensureCopyDirectCardReady(context)
                    }
                    Toast.makeText(
                        context,
                        if (ready) {
                            "下次复制识别时生效"
                        } else {
                            "设置已保存，但系统复制直达卡片准备失败，请查看诊断日志。"
                        },
                        if (ready) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "下次复制识别时生效",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            enabled = enabled,
        )
    }

    row("copy.browser", "复制直达浏览器", SettingModule.COPY_DIRECT, "目标应用",
        summary = if (copyDirectBrowserUnavailable) {
            "当前已选浏览器不可用，请重新选择；也可改为跟随系统默认"
        } else if (copyDirectBrowserPackage.isEmpty()) {
            "跟随系统默认浏览器；在系统设置中更换后，下次打开链接自动跟随"
        } else {
            "固定使用所选浏览器；选择“跟随系统默认浏览器”可与系统设置同步"
        },
        keywords = "链接 网页 浏览器 默认 系统 同步",
        enabled = copyDirectEnabled,
        prerequisite = "先启用复制直达与分词",
    ) { title, summary, enabled ->
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = copyDirectBrowserItems,
            selectedIndex = copyDirectBrowserIndex,
            onSelectedIndexChange = { selected ->
                val choiceIndex = selected - if (copyDirectBrowserUnavailable) 1 else 0
                copyDirectBrowserChoices.getOrNull(choiceIndex)?.let { choice ->
                    IntegrationSettings.setCopyDirectBrowserPackage(context, choice.packageName)
                    copyDirectBrowserPackage = choice.packageName
                    Toast.makeText(
                        context,
                        if (choice.packageName.isEmpty()) "已跟随系统默认浏览器"
                        else "下次打开链接时使用所选浏览器",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            enabled = enabled,
        )
    }

    val activityContext = androidx.compose.ui.platform.LocalContext.current
    navigationRow("app.theme", "主题与外观", SettingModule.GENERAL, "主题与显示",
        summary = "设置界面配色、液态玻璃与流光背景", keywords = "浅色 深色 系统 莫奈 强调色",
        onClick = {
            val intent = HyperThemeActivity.intent(activityContext)
            if (activityContext !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activityContext.startActivity(intent)
        },
    )

    row("launcher.icon", "隐藏桌面图标", SettingModule.GENERAL, "主题与显示",
        summary = stringResource(R.string.launcher_icon_summary),
        keywords = "桌面 图标 隐藏",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = !launcherIconEnabled,
            onCheckedChange = { hidden ->
                val enabled = !hidden
                if (LauncherIconSettings.setEnabled(context, enabled)) {
                    launcherIconEnabled = enabled
                    Toast.makeText(
                        context,
                        if (enabled) {
                            R.string.launcher_icon_restored
                        } else {
                            R.string.launcher_icon_hidden
                        },
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        R.string.launcher_icon_change_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            enabled = enabled,
        )
    }

    row("theme", "悬浮面板主题", SettingModule.GENERAL, "主题与显示",
        summary = "仅影响悬浮面板",
        keywords = "深色 暗色 浅色 跟随系统",
    ) { title, summary, enabled ->
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = listOf("浅色", "深色", "跟随系统"),
            selectedIndex = settings.colorMode,
            onSelectedIndexChange = { selected ->
                persist { _ ->
                    setColorMode(selected)
                }
            },
            enabled = enabled,
        )
    }

    navigationRow("permission.overlay", "悬浮窗权限", SettingModule.GENERAL, "运行与权限",
        summary = if (overlayGranted) "已授权" else "未授权",
        keywords = "悬浮窗 权限 浮窗",
        onClick = { openOverlayPermissionSettings(context) },
    )

    row("log.level", "日志输出等级", SettingModule.GENERAL, "工具与诊断",
        summary = when (settings.logLevel) {
            DragShareSettings.LOG_LEVEL_DISABLED -> "不输出模块日志"
            DragShareSettings.LOG_LEVEL_DEBUG -> "记录运行环境与输入诊断步骤"
            else -> "记录当前常规运行信息"
        },
        keywords = "调试 信息 日志",
    ) { title, summary, enabled ->
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = listOf("禁用", "信息", "调试"),
            selectedIndex = settings.logLevel.coerceIn(
                DragShareSettings.LOG_LEVEL_DISABLED,
                DragShareSettings.LOG_LEVEL_DEBUG,
            ),
            onSelectedIndexChange = { selected ->
                persist { _ -> setLogLevel(selected) }
                DragShareDiagnostics.captureRuntimeOnce(
                    context,
                    "logging level changed",
                    null,
                )
                DragShareDiagnostics.captureInputInventory(
                    context,
                    "logging level changed",
                    null,
                    null,
                )
            },
            enabled = enabled,
        )
    }

    row("log.destination", "日志保存位置", SettingModule.GENERAL, "工具与诊断",
        summary = if (settings.logDestination == DragShareSettings.LOG_DESTINATION_FILE) {
            "存储到 ${DragShareLog.LOG_DIRECTORY}"
        } else {
            "写入系统日志（Logcat）"
        },
        keywords = "文件 系统 Logcat 日志",
    ) { title, summary, enabled ->
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = listOf("系统日志", "文件"),
            selectedIndex = settings.logDestination.coerceIn(
                DragShareSettings.LOG_DESTINATION_SYSTEM,
                DragShareSettings.LOG_DESTINATION_FILE,
            ),
            onSelectedIndexChange = { selected ->
                persist { _ -> setLogDestination(selected) }
                DragShareDiagnostics.captureRuntimeOnce(
                    context,
                    "logging destination changed",
                    null,
                )
                DragShareDiagnostics.captureInputInventory(
                    context,
                    "logging destination changed",
                    null,
                    null,
                )
            },
            enabled = enabled,
        )
    }

    entries += unifiedDiagnosticsEntry(onOpenProblemDiagnostics)
    navigationRow("gesture.tutorial", "操作教程", SettingModule.GENERAL, "工具与诊断",
        summary = "分词拖出文字与拖出图片的演示", keywords = "帮助 使用 教程 文字 图片 拖拽",
        onClick = onOpenGestureTutorial)

    row("app.update", "检查更新", SettingModule.GENERAL, "关于",
        summary = "查看正式版更新说明，下载并安装新版本",
        keywords = "更新 版本 升级 下载 安装 release", icon = MiuixIcons.Symbol.Update.toImageVector(),
    ) { title, _, enabled -> AppUpdatePreference(title = title, enabled = enabled) }
    navigationRow("about", "关于 MMGG", SettingModule.GENERAL, "关于",
        summary = "版本 ${BuildConfig.VERSION_NAME}",
        keywords = "版本 说明 许可 使用指南",
        onClick = onOpenAbout,
    )

    return entries
}


@Suppress("DEPRECATION")
@Composable
internal fun SyncSystemBars(dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            ?: (view.context as? Activity)?.window ?: return@SideEffect
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        val insetsController = WindowCompat.getInsetsController(window, view)
        insetsController.isAppearanceLightStatusBars = !dark
        insetsController.isAppearanceLightNavigationBars = !dark
    }
}
