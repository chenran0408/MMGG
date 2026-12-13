package com.leaf.hyperdragshare.codex

import android.app.Activity
import androidx.compose.runtime.derivedStateOf
import com.hyperglass.ui.util.LocalAnimateBackground
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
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
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.Blocklist
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.GameConsole
import top.yukonga.miuix.kmp.icon.symbol.HapticIntensity
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Log1
import top.yukonga.miuix.kmp.icon.symbol.NotificationsStatusBar
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.SecurityStatus
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.SystemPersonalization
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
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
fun DragShareSettingsApp(
    context: Context,
    theme: HyperThemeState,
    openGestures: Boolean = false,
    welcomeVisible: Boolean = false,
    onWelcome: () -> Unit = {},
) {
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
        val pressListening = rememberPressListening(context)
        val activationMonitor = rememberActivationMonitor(context, featureFlags?.portal,
            portalRestartPending, pressListening.value)
        val previewActive by remember(backStack) {
            derivedStateOf {
                gestureCategoryId == "bottom" &&
                    (backStack.lastOrNull() as? SettingsRoute.Module)?.module == SettingModule.GESTURES
            }
        }
        val portalEntries = portalSettingEntries(context, settings,
            overlayGranted = activationMonitor.overlayGranted, pressListening = pressListening,
            portalEnabled = featureFlags?.portal, portalRestartPending = portalRestartPending,
            onOpenVisibility = { backStack.add(SettingsRoute.Visibility) },
            onOpenOrder = { backStack.add(SettingsRoute.Order) },
            onOpenBlacklist = { backStack.add(SettingsRoute.Blacklist) },
            onOpenGames = { backStack.add(SettingsRoute.Games) },
            onOpenAbout = { backStack.add(SettingsRoute.About) }, onWelcome = onWelcome, persist = persist,
            onOpenProblemDiagnostics = { backStack.add(SettingsRoute.ProblemDiagnostics) },
        )
        val gestureEntries = gestureSettingEntries(
            context,
            gesturesEnabled = featureFlags?.gestures(legacyGestureEnabled) ?: legacyGestureEnabled,
            onManageTargets = openTargets,
            previewPageActive = previewActive,
        )
        val directory = remember(featureEntries, portalEntries, gestureEntries, featureFlags) {
            settingsDirectory(featureEntries, portalEntries, gestureEntries, featureFlags)
        }
        val currentDirectory = rememberUpdatedState(directory)
        val currentSettings = rememberUpdatedState(settings)
        val currentPersist = rememberUpdatedState(persist)
        val currentActivationMonitor = rememberUpdatedState(activationMonitor)
        val showingWelcome = rememberUpdatedState(welcomeVisible)
        @Composable
        fun Route(route: NavKey, content: @Composable () -> Unit) {
            val visible = !showingWelcome.value && backStack.lastOrNull() == route
            CompositionLocalProvider(LocalAnimateBackground provides visible, content = content)
        }
        val settingsEntryProvider = remember(backStack) {
            entryProvider<NavKey> {
                entry(SettingsRoute.Main) {
                    Route(SettingsRoute.Main) {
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
                }
                entry<SettingsRoute.Module> { route ->
                    Route(route) {
                        val rows = remember(currentDirectory.value, route.module) {
                            currentDirectory.value.filter { it.module == route.module }
                        }
                        SettingsModulePage(route.module, rows,
                            route.focusId, settingsScrollPositions, backStack.lastOrNull() == route,
                            onGestureCategoryChanged = { gestureCategoryId = it },
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) })
                    }
                }
                entry(SettingsRoute.BottomTargets) {
                    Route(SettingsRoute.BottomTargets) {
                        GestureTargetsContent(context, "bottom", onBack = {
                            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                        })
                    }
                }
                entry(SettingsRoute.HoneycombTargets) {
                    Route(SettingsRoute.HoneycombTargets) {
                        GestureTargetsContent(context, "honeycomb", onBack = {
                            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                        }, onEditHoneycombLayout = { backStack.add(SettingsRoute.HoneycombLayout) })
                    }
                }
                entry(SettingsRoute.HoneycombLayout) {
                    Route(SettingsRoute.HoneycombLayout) {
                        val store = remember(context) {
                            com.leaf.hyperdragshare.gestures.config.ConfigStore(context)
                        }
                        GestureHoneycombLayout(store, onBack = {
                            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                        })
                    }
                }
                entry(SettingsRoute.Visibility) {
                    Route(SettingsRoute.Visibility) {
                        VisibilityPage(
                            context = context,
                            settings = currentSettings.value,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            persist = currentPersist.value,
                        )
                    }
                }
                entry(SettingsRoute.Order) {
                    Route(SettingsRoute.Order) {
                        OrderPage(
                            context = context,
                            settings = currentSettings.value,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            persist = currentPersist.value,
                        )
                    }
                }
                entry(SettingsRoute.Blacklist) {
                    Route(SettingsRoute.Blacklist) {
                        AccessibilityBlacklistPage(
                            context = context,
                            settings = currentSettings.value,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            persist = currentPersist.value,
                        )
                    }
                }
                entry(SettingsRoute.Games) {
                    Route(SettingsRoute.Games) {
                        GameAppsPage(
                            context = context,
                            settings = currentSettings.value,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            persist = currentPersist.value,
                        )
                    }
                }
                entry(SettingsRoute.About) {
                    Route(SettingsRoute.About) {
                        DragShareAboutPage(
                            context = context,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            onOpenLicenses = { backStack.add(SettingsRoute.Licenses) },
                            onOpenDiagnostics = { backStack.add(SettingsRoute.Diagnostics) },
                        )
                    }
                }
                entry(SettingsRoute.Licenses) {
                    Route(SettingsRoute.Licenses) {
                        DragShareOpenSourceLicensePage(
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        )
                    }
                }
                entry(SettingsRoute.Diagnostics) {
                    Route(SettingsRoute.Diagnostics) {
                        ActivationDiagnosticsPage(
                            context = context,
                            monitor = currentActivationMonitor.value,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            onOpenProblemDiagnostics = { backStack.add(SettingsRoute.ProblemDiagnostics) },
                        )
                    }
                }
                entry(SettingsRoute.ProblemDiagnostics) {
                    Route(SettingsRoute.ProblemDiagnostics) {
                        ProblemDiagnosticsPage(
                            context = context,
                            monitor = currentActivationMonitor.value,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        )
                    }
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
    onOpenVisibility: () -> Unit,
    onOpenOrder: () -> Unit,
    onOpenBlacklist: () -> Unit,
    onOpenGames: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenProblemDiagnostics: () -> Unit,
    persist: (DragShareSettingsMutation) -> DragShareSettings,
    onWelcome: () -> Unit = {},
    pressListening: androidx.compose.runtime.MutableState<Boolean> = rememberPressListening(context),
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
        body: @Composable (String, String?, Boolean) -> Unit,
    ) {
        entries += SettingEntry(id, title, module, group, summary, keywords, icon, enabled, prerequisite, open) {
            body(title, summary.ifBlank { null }, it)
        }
    }
    fun navigationRow(
        id: String,
        title: String,
        module: SettingModule,
        group: String,
        summary: String = "",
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
                summary = rowSummary,
                enabled = rowEnabled,
                onClick = onClick,
            )
        }
    }
    var listening by pressListening
    val single = listening && settings.singleFingerDragEnabled
    val dual = listening && settings.twoFingerBigBangEnabled
    fun changePress(singleEnabled: Boolean, dualEnabled: Boolean) {
        persist { _ ->
            setSingleFingerDragEnabled(singleEnabled)
            setTwoFingerBigBangEnabled(dualEnabled)
        }
        listening = ThumbTriggerSettings.updateGestures(context, singleEnabled, dualEnabled)
    }
    val pressEntries = thumbTriggerEntries(context, settings,
        onSingleChanged = { changePress(it, dual) },
        onDualChanged = { changePress(single, it) },
        listening = listening,
    ) { timeout ->
        persist { _ ->
            setAccessibilityLongPressTimeoutMillis(timeout)
        }
    }
    entries += pressEntries.takeWhile { it.id != "press.dual" }
    row("drag.disableSingleFingerInLandscape", "横屏时禁用单指长按", SettingModule.PORTAL, "触发与识别",
        enabled = single,
        prerequisite = if (!single) "先开启单指长按拖拽" else null,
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
    row("drag.pressOcrEngine", "截屏 OCR 取词", SettingModule.PORTAL, "触发与识别",
        summary = "不占用系统无障碍注册位，改用 root 截图识别；切换后可对比两者延时",
        keywords = "取词 引擎 OCR 截图 无障碍 UiAutomation GKD 延时 速度",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.pressOcrEngine,
            onCheckedChange = { ocr -> persist { _ -> setPressOcrEngine(ocr) } },
            enabled = enabled,
        )
    }
    entries += pressEntries.single { it.id == "press.dual" }
    row("drag.twoFingerLongPressTimeout", "双指分词确认时间", SettingModule.PORTAL, "触发与识别",
        icon = MiuixIcons.Symbol.Timer.toImageVector(),
        summary = "从第二指按下开始计时",
        enabled = dual,
        prerequisite = if (!dual) "先开启双指长按分词" else null,
        keywords = "双指 长按 时间 毫秒 分词 大爆炸 第二指",
    ) { title, summary, enabled ->
        SliderPreference(
            title = title,
            summary = summary,
            value = twoFingerLongPressTimeout,
            valueText = "${twoFingerLongPressTimeout.roundToInt()} ms",
            valueRange = DragShareSettings.MIN_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS.toFloat()
                ..DragShareSettings.MAX_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS.toFloat(),
            steps = 54,
            showKeyPoints = true,
            keyPoints = listOf(250f, 600f, 1200f, 2000f, 3000f),
            onValueChange = { twoFingerLongPressTimeout = it },
            onValueChangeFinished = {
                persist { _ -> setTwoFingerLongPressTimeoutMillis(twoFingerLongPressTimeout.roundToInt()) }
            },
            enabled = enabled,
        )
    }
    entries += pressEntries.single { it.id == "press.tile" }
    val notificationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) StashFocusIslandNotifier.refresh() }
    val requestNotifications = {
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            StashFocusIslandNotifier.refresh()
        } else {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    row("stash.island", "超级岛中转站", SettingModule.PORTAL, "中转站与分词",
        icon = MiuixIcons.Symbol.NotificationsStatusBar.toImageVector(),
        summary = "拖到顶部松手存入。开启通知后，点开超级岛进入中转站拖出图文",
        keywords = "超级岛 焦点通知 拖拽 存入 点开 拖出",
    ) { title, summary, enabled ->
        SwitchPreference(
            title = title,
            summary = summary,
            checked = settings.stashIslandEnabled,
            onCheckedChange = { checked ->
                persist { _ -> setStashIslandEnabled(checked) }
                if (checked) requestNotifications()
            },
            enabled = enabled,
        )
    }
    row("stash.preview", "发送样式预览岛", SettingModule.PORTAL, "中转站与分词",
        icon = MiuixIcons.Symbol.NotificationsStatusBar.toImageVector(),
        keywords = "超级岛 样式预览 预览岛 焦点通知 示例",
    ) { _, _, enabled ->
        var sent by remember { mutableStateOf(false) }
        val ready = StashFocusIslandNotifier.access(context) == StashFocusIslandNotifier.Access.READY
        ArrowPreference(
            title = "发送样式预览岛",
            enabled = enabled,
            summary = when {
                sent -> "已发送，预览会自动关闭"
                !ready -> "需要先允许通知，点此申请"
                !StashFocusIslandNotifier.hasFocusPermission(context) ->
                    "系统未放行焦点通知（协议 v${StashFocusIslandNotifier.focusProtocolVersion(context)}），可能只显示普通通知"
                else -> "示例不会改动中转站内容，45 秒后自动关闭"
            },
            onClick = {
                if (StashFocusIslandNotifier.access(context) == StashFocusIslandNotifier.Access.READY) {
                    StashFocusIslandNotifier.preview()
                    sent = true
                } else {
                    requestNotifications()
                }
            },
        )
    }
    row("stash.notifications", "中转站通知", SettingModule.PORTAL, "中转站与分词",
        keywords = "超级岛 通知权限 通知管理 通知渠道",
    ) { title, _, enabled ->
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        var access by remember(context) { mutableStateOf(StashFocusIslandNotifier.access(context)) }
        DisposableEffect(owner, context) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    val next = StashFocusIslandNotifier.access(context)
                    if (access != next && next == StashFocusIslandNotifier.Access.READY) StashFocusIslandNotifier.refresh()
                    access = next
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        ArrowPreference(title = title, enabled = enabled, summary = when (access) {
            StashFocusIslandNotifier.Access.APP_BLOCKED -> "通知未授权，点此允许通知"
            StashFocusIslandNotifier.Access.CHANNEL_BLOCKED -> "通知类别已关闭，点此开启「超级岛中转站」"
            StashFocusIslandNotifier.Access.READY -> buildString {
                append(if (settings.stashIslandEnabled) "通知已开启" else "通知已允许，超级岛中转站未开启")
                append(" · 焦点")
                append(if (StashFocusIslandNotifier.hasFocusPermission(context)) "已放行" else "未放行")
                append(" · 协议 v").append(StashFocusIslandNotifier.focusProtocolVersion(context))
            }
        }, onClick = { context.startActivity(StashFocusIslandNotifier.settingsIntent(context)) })
    }
    val openStash = { StashOverlayPanel.show(context); Unit }
    navigationRow("stash.open", "打开顶部中转站", SettingModule.PORTAL, "中转站与分词",
        icon = MiuixIcons.Symbol.Folder.toImageVector(), onClick = openStash,
    )
    row("trustservice.disableRisk", "禁用风险检测", SettingModule.GENERAL, "运行与权限",
        icon = MiuixIcons.Symbol.SecurityStatus.toImageVector(),
        summary = "修改后会重载 MiTrustService，连接可能中断",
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
        icon = MiuixIcons.Symbol.Key.toImageVector(),
        summary = "普通应用可通过指定签名校验，将图文交给 AICR 处理",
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
        summary = "自动取词和手势共用，桌面与输入法的内置排除仅限取词",
        keywords = "黑名单 取词 手势 排除", icon = MiuixIcons.Symbol.Blocklist.toImageVector(),
        onClick = onOpenBlacklist,
    )

    row("avoid.games", "游戏内暂停自动触发", SettingModule.PORTAL, "应用避让",
        icon = MiuixIcons.Symbol.GameConsole.toImageVector(),
        summary = "暂停自动取词和手势，仍可手动点取或识屏",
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
        icon = MiuixIcons.Symbol.AddCircle.toImageVector(),
        summary = if (settings.manualGamePackages.isEmpty()) "" else "已选 ${settings.manualGamePackages.size} 个",
        keywords = "游戏 名单 手动 添加",
        onClick = onOpenGames,
    )

    row("segmentation.haptic", "选词触感反馈", SettingModule.PORTAL, "中转站与分词",
        icon = MiuixIcons.Symbol.HapticIntensity.toImageVector(),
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

    row("segmentation.exitCopy", "复制后退出", SettingModule.PORTAL, "中转站与分词",
        icon = MiuixIcons.Symbol.Copy.toImageVector(),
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
        icon = MiuixIcons.Symbol.Document.toImageVector(),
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
        icon = MiuixIcons.Symbol.Image.toImageVector(),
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
        keywords = "分享目标 应用 显示 隐藏 菜单可见性",
        icon = MiuixIcons.Symbol.Show.toImageVector(), enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite, onClick = onOpenVisibility,
    )

    navigationRow("drag.order", "拖拽分享目标排序", SettingModule.PORTAL, "拖拽分享",
        keywords = "分享目标 应用 排序 菜单排序",
        icon = MiuixIcons.Symbol.Sort1.toImageVector(), enabled = dragSharingEnabled, prerequisite = dragSharingPrerequisite, onClick = onOpenOrder,
    )

    row("stash.storage", "图片暂存", SettingModule.PORTAL, "中转站与分词",
        icon = MiuixIcons.Symbol.Image.toImageVector(),
        summary = "分享副本满 24 小时后在下次使用时清理，保留原件",
        keywords = "图片 暂存 清理",
    ) { title, summary, enabled ->
        BasicComponent(
            title = title,
            summary = summary,
        )
    }

    row("drag.style", "拖拽样式", SettingModule.PORTAL, "菜单外观",
        summary = "现代样式在玻璃不可用时使用普通模糊",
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

    row("drag.position", "菜单出现位置", SettingModule.PORTAL, "菜单外观",
        icon = MiuixIcons.Symbol.Location.toImageVector(),
        summary = "靠近手按拖动方向选左右，跟随拖拽边可切换四边",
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

    row("drag.simple.opacity", "背景不透明度", SettingModule.PORTAL, "菜单外观",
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

    row("drag.simple.radius", "背景圆角", SettingModule.PORTAL, "菜单外观",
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

    row("drag.simple.edge", "菜单到屏幕边缘距离", SettingModule.PORTAL, "菜单外观",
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
    row("drag.modern.nativeGlass", "优先使用原生柔光玻璃", SettingModule.PORTAL, "菜单外观",
        summary = "不可用时依次回退到普通模糊、纯色",
        enabled = modernEnabled, prerequisite = dragSharingPrerequisite ?: "选择现代拖拽样式后可调整",
    ) { title, summary, enabled ->
        SwitchPreference(title = title, summary = summary, enabled = enabled,
            checked = settings.modernNativeGlassEnabled,
            onCheckedChange = { value -> persist { _ -> setModernNativeGlassEnabled(value) } })
    }
    row("drag.modern.blur", "模糊半径", SettingModule.PORTAL, "菜单外观",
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

    row("drag.modern.opacity", "底板不透明度", SettingModule.PORTAL, "菜单外观",
        summary = if (modernBlurRadius.roundToInt() == 0) "模糊半径为 0，当前使用纯色底板" else "系统支持窗口模糊时生效",
        keywords = "现代 柔光 玻璃 底板 透明 不透明度",
        enabled = modernEnabled && modernBlurRadius.roundToInt() > 0,
        prerequisite = if (modernEnabled) "请先调高模糊半径" else dragSharingPrerequisite ?: "选择现代拖拽样式后可调整",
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

    row("drag.icons.opacity", "图标不透明度", SettingModule.PORTAL, "菜单外观",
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

    row("drag.blockTouch", "阻止背景滑动", SettingModule.PORTAL, "拖拽分享",
        icon = MiuixIcons.Symbol.Prohibit.toImageVector(),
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

    row("drag.close", "离开菜单区域时关闭", SettingModule.PORTAL, "拖拽分享",
        icon = MiuixIcons.Symbol.Close1.toImageVector(),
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

    row("drag.scrollEdge", "菜单边缘滚动范围", SettingModule.PORTAL, "拖拽分享",
        summary = "每端最多占菜单长度的一半",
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

    row("drag.scrollSpeed", "滚动速度", SettingModule.PORTAL, "拖拽分享",
        icon = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(),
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
        summary = "需启用传送门和 AI 引擎作用域",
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
        icon = MiuixIcons.Symbol.OpenWithOtherApp.toImageVector(),
        summary = if (copyDirectBrowserUnavailable) "所选浏览器不可用，请重新选择" else "",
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
        keywords = "配色 液态玻璃 流光背景 浅色 深色 系统 莫奈 强调色",
        onClick = {
            val intent = HyperThemeActivity.intent(activityContext)
            if (activityContext !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activityContext.startActivity(intent)
        },
    )

    row("launcher.icon", "隐藏桌面图标", SettingModule.GENERAL, "主题与显示",
        icon = MiuixIcons.Symbol.Hide.toImageVector(),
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
        icon = MiuixIcons.Symbol.SystemPersonalization.toImageVector(),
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
        icon = MiuixIcons.Symbol.SmallWindow.toImageVector(),
        summary = if (overlayGranted) "已授权" else "未授权",
        keywords = "悬浮窗 权限 浮窗",
        onClick = { openOverlayPermissionSettings(context) },
    )

    row("log.level", "日志输出等级", SettingModule.GENERAL, "工具与诊断",
        icon = MiuixIcons.Symbol.Log1.toImageVector(),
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
        icon = MiuixIcons.Symbol.Folder.toImageVector(),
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
    row("app.update", "检查更新", SettingModule.GENERAL, "关于",
        keywords = "更新 版本 升级 下载 安装 release", icon = MiuixIcons.Symbol.Update.toImageVector(),
    ) { title, _, enabled -> AppUpdatePreference(title = title, enabled = enabled) }
    navigationRow("welcome.replay", "重播欢迎动画", SettingModule.GENERAL, "关于",
        keywords = "首次 启动 动画", onClick = onWelcome,
    )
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
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        val insetsController = WindowCompat.getInsetsController(window, view)
        insetsController.isAppearanceLightStatusBars = !dark
        insetsController.isAppearanceLightNavigationBars = !dark
    }
}
