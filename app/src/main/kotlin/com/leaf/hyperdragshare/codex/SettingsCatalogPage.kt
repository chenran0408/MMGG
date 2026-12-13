package com.leaf.hyperdragshare.codex

import androidx.compose.foundation.lazy.itemsIndexed
import com.hyperglass.ui.util.FoldUnder
import com.hyperglass.ui.util.LocalAnimateBackground
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import com.hyperglass.ui.theme.LocalHyperTheme
import com.hyperglass.ui.util.firstCard
import android.content.Context
import com.hyperglass.ui.HyperAppShell
import com.hyperglass.ui.HyperTab
import com.hyperglass.ui.HyperTabScope
import com.hyperglass.ui.component.*
import com.hyperglass.ui.theme.HyperThemeState
import com.hyperglass.ui.util.AppCard
import com.hyperglass.ui.util.PageScaffold
import com.hyperglass.ui.util.nextCard
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Activity
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class CatalogTab(val title: String) { HOME("MMGG"), FEATURES("功能"), SETTINGS("设置") }

@Composable
internal fun rememberCatalogQueries() = CatalogTab.entries.associateWith {
    rememberSaveable { mutableStateOf("") }
}

@Composable
internal fun rememberSearchHighlight(focusId: String?): State<String?> {
    val state = rememberSaveable(focusId) { mutableStateOf(focusId) }
    var highlighted by state
    LaunchedEffect(highlighted) {
        if (highlighted != null) {
            delay(1800)
            highlighted = null
        }
    }
    return state
}

internal fun pendingFocusGroup(entries: List<SettingEntry>, focusId: String?, handled: Boolean): String? =
    if (handled || focusId == null) null else entries.firstOrNull { it.id == focusId }?.group

@Composable
internal fun SettingsHomePage(
    context: Context,
    directory: List<SettingEntry>,
    theme: HyperThemeState,
    isCurrent: Boolean,
    activation: ActivationMonitorState,
    onOpenDiagnostics: () -> Unit,
    onOpenModule: (SettingModule) -> Unit,
    onOpenResult: (SettingEntry) -> Unit,
) {
    val focus = LocalFocusManager.current
    val service by HookFeatureService.service.collectAsState()
    val queries = rememberCatalogQueries()
    val generalGroups = remember(directory) {
        directory.filter { it.module == SettingModule.GENERAL }.groupBy { it.group }
    }
    val catalog: @Composable HyperTabScope.(CatalogTab) -> Unit = { tab ->
        val (query, onQueryChange) = queries.getValue(tab)
        val searching = query.isNotBlank()
        val results = remember(directory, query) {
            if (searching) directory.filter { it.matches(query) } else emptyList()
        }
        BackHandler(enabled = isSelected && isCurrent && query.isNotEmpty()) {
            focus.clearFocus()
            onQueryChange("")
        }
        PageScaffold(tab.title, isBlurEnabled, bottomPadding) {
            item("search", contentType = "search") {
                SearchBar(
                    modifier = Modifier.firstCard(),
                    inputField = {
                        InputField(query = query, onQueryChange = onQueryChange,
                            onSearch = { focus.clearFocus() }, expanded = false,
                            onExpandedChange = {}, label = "搜索全部设置",
                            trailingIcon = {
                                if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) {
                                    Icon(MiuixIcons.Symbol.Close1.toImageVector(), contentDescription = "清除搜索", modifier = Modifier.size(22.dp))
                                }
                            })
                    }, expanded = false, onExpandedChange = {},
                ) {}
            }
            if (searching) {
                val showDiagnostics = matchesRuntimeDiagnostics(query)
                val count = results.size + if (showDiagnostics) 1 else 0
                item("search-count", contentType = "search-count") {
                    SmallTitle(if (count == 0) "没有找到相关设置" else "找到 $count 项设置")
                }
                if (showDiagnostics) item("runtime.diagnostics", contentType = "runtime.diagnostics") {
                    AppCard(Modifier.nextCard()) {
                        SettingsNavigationPreference("运行诊断", "首页 › 运行状态", MiuixIcons.Symbol.Activity.toImageVector(),
                            onClick = { focus.clearFocus(); onOpenDiagnostics() })
                    }
                }
                items(results, key = { it.id }, contentType = { "result" }) { entry ->
                    AppCard(Modifier.nextCard()) {
                        SettingsNavigationPreference(entry.title,
                            entry.location,
                            entry.icon,
                            onClick = { focus.clearFocus(); onOpenResult(entry) })
                        if (!entry.enabled && entry.prerequisite != null) Text(entry.prerequisite,
                            modifier = Modifier.padding(start = 64.dp, end = 16.dp, bottom = 12.dp),
                            fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            } else if (tab == CatalogTab.HOME) {
                item("status", contentType = "status") {
                    val snapshot = activation.snapshot
                    val status = activationPresentation(snapshot, activation.refreshing,
                        activation.portalInstalled, activation.aicrInstalled,
                        serviceConnected = service != null,
                        restartPending = directory.any { it.id.startsWith("runtime.apply.") })
                    BentoHeroGrid(
                        BentoStatusCardSpec(
                            when (status.homeState) {
                                ActivationState.NORMAL -> BentoStatus.Active
                                ActivationState.NEEDS_ACTION -> BentoStatus.Warning
                                else -> BentoStatus.Neutral
                            }, status.homeTitle,
                            status.homeSummary ?: if (activation.refreshing) "正在检查运行环境" else serviceConnectionLabel(service != null),
                            onClick = onOpenDiagnostics,
                        ),
                        BentoMetricCardSpec(if (activation.refreshing) "检查中" else snapshot?.injection.label(), "传送门注入"),
                        BentoMetricCardSpec(pressStatus(snapshot, activation.refreshing), "按压取词"),
                        modifier = Modifier.nextCard(),
                    )
                }
                item("quick", contentType = "quick") {
                    AppCard(Modifier.nextCard()) {
                        val stash = directory.first { it.id == "stash.open" }
                        SettingsNavigationPreference("打开中转站", stash.prerequisite,
                            stash.icon, enabled = stash.enabled, onClick = requireNotNull(stash.open))
                        SettingsNavigationPreference("功能管理", null,
                            MiuixIcons.Symbol.GridView.toImageVector(), onClick = { navigateTo(1) })
                    }
                }
            } else if (tab == CatalogTab.FEATURES) {
                item("modules", contentType = "modules") {
                    AppCard(Modifier.nextCard()) {
                        for (module in SettingModule.entries) {
                            if (module == SettingModule.GENERAL) continue
                            SettingsNavigationPreference(
                                title = module.title,
                                summary = module.featureSummary(),
                                icon = module.icon,
                                onClick = { focus.clearFocus(); onOpenModule(module) },
                            )
                        }
                    }
                }
            } else {
                generalGroups.forEach { (group, rows) ->
                    item(group, contentType = "settings-group") {
                        Column(Modifier.nextCard()) {
                            SettingsSectionTitle(group, settingGroupIcon(SettingModule.GENERAL, group))
                            AppCard {
                                for (row in rows) key(row.id) { SettingRow(row) }
                            }
                        }
                    }
                }
            }
        }
    }
    HyperAppShell(listOf(
        HyperTab("首页", MiuixIcons.Symbol.HomeScreen.toImageVector(), false) { catalog(CatalogTab.HOME) },
        HyperTab("功能", MiuixIcons.Symbol.GridView.toImageVector(), false) { catalog(CatalogTab.FEATURES) },
        HyperTab("设置", SettingModule.GENERAL.icon, false) { catalog(CatalogTab.SETTINGS) },
    ), theme)
    if (isCurrent && LocalAnimateBackground.current) FirstRunGuide(context, onOpenDiagnostics = onOpenDiagnostics)
}

internal fun SettingModule.featureSummary() = when (this) {
    SettingModule.PORTAL -> "长按取词、图片识字、拖拽分享与中转站"
    SettingModule.GESTURES -> "底角斜滑与蜂巢"
    SettingModule.FREEFORM -> "小窗启动、布局与窗外操作"
    SettingModule.COPY_DIRECT -> "复制卡片与浏览器"
    SettingModule.GENERAL -> null
}

internal fun pressStatus(snapshot: ActivationSnapshot?, refreshing: Boolean): String = when {
    refreshing -> "检查中"
    snapshot?.portalEnabled == null -> "待确认"
    !snapshot.portalEnabled || !snapshot.thumbTriggerEnabled -> "未开启"
    else -> when (snapshot.pressFeature) {
        ActivationState.NORMAL -> "可用"
        ActivationState.NEEDS_ACTION -> "待处理"
        ActivationState.CHECKING -> "检查中"
        else -> "待确认"
    }
}

internal fun serviceConnectionLabel(connected: Boolean) = if (connected) "LSPosed 服务已连接" else "LSPosed 服务未连接"

internal fun ActivationEvidence?.label() = when (this) {
    ActivationEvidence.READY -> "正常"
    ActivationEvidence.UNAVAILABLE -> "不可用"
    ActivationEvidence.NOT_APPLICABLE -> "不适用"
    ActivationEvidence.CHECKING -> "检查中"
    else -> "未知"
}

@Composable
internal fun SettingsModulePage(
    module: SettingModule,
    entries: List<SettingEntry>,
    focusId: String?,
    scrollPositions: SettingsScrollPositionStore,
    isCurrent: Boolean,
    onGestureCategoryChanged: (String?) -> Unit = {},
    onBack: () -> Unit,
) {
    if (module == SettingModule.GESTURES) {
        GestureSettingsModulePage(entries, focusId, scrollPositions, isCurrent,
            onGestureCategoryChanged, onBack)
    } else {
        StandardSettingsModulePage(module, entries, focusId, scrollPositions, onBack)
    }
}

@Composable
private fun StandardSettingsModulePage(
    module: SettingModule,
    entries: List<SettingEntry>,
    focusId: String?,
    scrollPositions: SettingsScrollPositionStore,
    onBack: () -> Unit,
) {
    val listState = rememberSettingsListState(scrollPositions, settingsModuleListKey(module))
    GroupedSettings(module.title, entries, focusId, listState, onBack)
}

@Composable
private fun GroupedSettings(
    title: String,
    entries: List<SettingEntry>,
    focusId: String?,
    listState: LazyListState,
    onBack: () -> Unit,
) {
    val groups = remember(entries) { entries.groupBy { it.group }.entries.toList() }
    val highlighted by rememberSearchHighlight(focusId)
    var handled by rememberSaveable(focusId) { mutableStateOf(false) }
    val target = pendingFocusGroup(entries, focusId, handled)
    LaunchedEffect(target) {
        if (target != null) listState.scrollToItem(groups.indexOfFirst { it.key == target })
    }
    PageScaffold(title, LocalHyperTheme.current.isBlurEnabled, onBack = onBack, listState = listState) {
        itemsIndexed(groups, key = { _, group -> group.key }, contentType = { _, _ -> "settings-group" }) { index, (group, rows) ->
            FoldUnder(visible = rows.any { it.visibleFor(highlighted) }, settled = true) {
                Column(if (index == 0) Modifier.firstCard() else Modifier.nextCard()) {
                    SmallTitle(group)
                    AppCard {
                        for (entry in rows) key(entry.id) {
                            FoldUnder(visible = entry.visibleFor(highlighted), settled = true) {
                                val focused = highlighted == entry.id
                                val requester = remember { BringIntoViewRequester() }
                                if (target == group && entry.id == focusId) {
                                    LaunchedEffect(focusId) {
                                        withFrameNanos { }
                                        requester.bringIntoView()
                                        handled = true
                                    }
                                }
                                Column(Modifier.bringIntoViewRequester(requester).background(
                                    if (focused) MiuixTheme.colorScheme.primary.copy(alpha = .14f)
                                    else androidx.compose.ui.graphics.Color.Transparent,
                                )) {
                                    SettingRow(entry)
                                    if (!entry.enabled && entry.prerequisite != null) Text(entry.prerequisite,
                                        modifier = Modifier.padding(start = 64.dp, end = 16.dp, bottom = 12.dp),
                                        fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (entries.isNotEmpty() && entries.none { it.visibleFor(highlighted) }) {
            item("prerequisite", contentType = "prerequisite") {
                AppCard(Modifier.firstCard()) { BasicComponent(title = entries.firstNotNullOf { it.prerequisite }) }
            }
        }
    }
}

@Composable
private fun GestureSettingsModulePage(
    entries: List<SettingEntry>,
    focusId: String?,
    scrollPositions: SettingsScrollPositionStore,
    isCurrent: Boolean,
    onGestureCategoryChanged: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val categories = GESTURE_SETTING_CATEGORIES
    val focusedCategory = remember(entries, focusId) { gestureFocusCategoryId(entries, focusId) }
    var selectedCategoryId by rememberSaveable(focusId) { mutableStateOf(focusedCategory) }
    val stateHolder = rememberSaveableStateHolder()
    val rootListState = rememberSettingsListState(scrollPositions, GESTURE_CATEGORIES_LIST_KEY)
    val category = categories.firstOrNull { it.id == selectedCategoryId }

    DisposableEffect(isCurrent, selectedCategoryId) {
        if (isCurrent) onGestureCategoryChanged(selectedCategoryId)
        onDispose {
            if (isCurrent) onGestureCategoryChanged(null)
        }
    }

    BackHandler(enabled = isCurrent && category != null) { selectedCategoryId = null }
    val back = {
        if (selectedCategoryId != null) selectedCategoryId = null else onBack()
    }

    if (category == null) {
        PageScaffold(
            title = SettingModule.GESTURES.title,
            isBlurEnabled = LocalHyperTheme.current.isBlurEnabled,
            onBack = back,
            listState = rootListState,
        ) {
            itemsIndexed(categories, key = { _, item -> item.id }, contentType = { _, _ -> "category" }) { index, item ->
                AppCard(if (index == 0) Modifier.firstCard() else Modifier.nextCard()) {
                    SettingsNavigationPreference(
                        item.title,
                        item.summary,
                        settingGroupIcon(SettingModule.GESTURES, item.title),
                        onClick = { selectedCategoryId = item.id },
                    )
                }
            }
        }
    } else {
        val rows = remember(entries, category) { entriesForGestureCategory(entries, category) }
        stateHolder.SaveableStateProvider(category.id) {
            val listState = rememberSettingsListState(scrollPositions, gestureCategoryListKey(category.id))
            GroupedSettings(category.title, rows, focusId, listState, back)
        }
    }
}

@Composable
internal fun rememberSettingsListState(
    positions: SettingsScrollPositionStore,
    key: String,
): LazyListState {
    val state = remember(positions, key) { positions.createListState(key) }
    DisposableEffect(positions, key, state) {
        onDispose { positions.save(key, state) }
    }
    LaunchedEffect(positions, key, state) {
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) -> positions.save(key, index, offset) }
    }
    return state
}

@Composable
private fun SettingRow(entry: SettingEntry) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(entry.icon, entry.enabled, PaddingValues(start = 16.dp))
        Box(Modifier.weight(1f)) { entry.content(entry.enabled) }
    }
}
