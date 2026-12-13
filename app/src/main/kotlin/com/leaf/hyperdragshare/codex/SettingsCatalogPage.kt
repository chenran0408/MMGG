package com.leaf.hyperdragshare.codex

import androidx.compose.foundation.lazy.itemsIndexed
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
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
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
    val catalog: @Composable HyperTabScope.(CatalogTab) -> Unit = { tab ->
        val (query, onQueryChange) = queries.getValue(tab)
        val searching = query.isNotBlank()
        val results = if (searching) directory.filter { it.matches(query) } else emptyList()
        BackHandler(enabled = isSelected && isCurrent && query.isNotEmpty()) {
            focus.clearFocus()
            onQueryChange("")
        }
        PageScaffold(tab.title, isBlurEnabled, bottomPadding) {
            item("search") {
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
                item("search-count") {
                    SmallTitle(if (count == 0) "没有找到相关设置" else "找到 $count 项设置")
                }
                if (showDiagnostics) item("runtime.diagnostics") {
                    AppCard(Modifier.nextCard()) {
                        SettingsNavigationPreference("运行诊断", "首页 › 运行状态", MiuixIcons.Symbol.HomeScreen.toImageVector(),
                            onClick = { focus.clearFocus(); onOpenDiagnostics() })
                    }
                }
                items(results, key = { it.id }) { entry ->
                    AppCard(Modifier.nextCard()) {
                        SettingsNavigationPreference(entry.title,
                            entry.location,
                            entry.icon,
                            onClick = { focus.clearFocus(); onOpenResult(entry) })
                        if (!entry.enabled && entry.prerequisite != null) Text(entry.prerequisite,
                            modifier = Modifier.padding(start = 54.dp, end = 16.dp, bottom = 12.dp),
                            fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            } else if (tab == CatalogTab.HOME) {
                item("status") {
                    val snapshot = activation.snapshot
                    val status = activationPresentation(snapshot, activation.checking,
                        activation.portalInstalled, activation.aicrInstalled)
                    BentoHeroGrid(
                        BentoStatusCardSpec(
                            when (status.overallState) {
                                ActivationState.NORMAL -> BentoStatus.Active
                                ActivationState.NEEDS_ACTION -> BentoStatus.Warning
                                else -> BentoStatus.Neutral
                            }, status.homeTitle,
                            status.homeSummary ?: "Root ${snapshot?.root.label()}\n${serviceConnectionLabel(service != null)}",
                            onClick = onOpenDiagnostics,
                        ),
                        BentoMetricCardSpec(if (activation.refreshing) "检查中" else snapshot?.injection.label(), "传送门注入"),
                        BentoMetricCardSpec(pressStatus(snapshot, activation.refreshing), "按压取词"),
                        modifier = Modifier.nextCard(),
                    )
                }
                item("quick") {
                    AppCard(Modifier.nextCard()) {
                        val stash = directory.first { it.id == "stash.open" }
                        SettingsNavigationPreference("打开中转站", stash.prerequisite,
                            stash.icon, enabled = stash.enabled, onClick = requireNotNull(stash.open))
                        SettingsNavigationPreference("功能管理", null,
                            SettingModule.GESTURES.icon, onClick = { navigateTo(1) })
                    }
                }
            } else if (tab == CatalogTab.FEATURES) {
                item("modules") {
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
                val general = directory.filter { it.module == SettingModule.GENERAL }
                general.groupBy { it.group }.forEach { (group, rows) ->
                    item(group) {
                        Column(Modifier.nextCard()) {
                            SmallTitle(group)
                            AppCard {
                                for (row in rows) key(row.id) { row.content(row.enabled) }
                            }
                        }
                    }
                }
            }
        }
    }
    HyperAppShell(listOf(
        HyperTab("首页", MiuixIcons.Symbol.HomeScreen.toImageVector(), false) { catalog(CatalogTab.HOME) },
        HyperTab("功能", SettingModule.GESTURES.icon, false) { catalog(CatalogTab.FEATURES) },
        HyperTab("设置", SettingModule.GENERAL.icon, false) { catalog(CatalogTab.SETTINGS) },
    ), theme)
    FirstRunGuide(context, onOpenDiagnostics = onOpenDiagnostics)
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
    // Keep inactive parameters out of the normal page; search can still reveal one
    // with its prerequisite instead of enabling the feature on the user's behalf.
    val visibleEntries = entries.filter { it.enabled || it.prerequisite == null || it.id == focusId }
    val groups = visibleEntries.groupBy { it.group }
    var collapsedGroups by rememberSaveable(module) {
        mutableStateOf(defaultCollapsedSettingGroups(module).toList())
    }
    // Headers and rows share the same flattened order used by LazyColumn.
    val rowKeys = settingEntryListKeys(visibleEntries, collapsedGroups.toSet())
    val focusTarget = settingsFocusTarget(rowKeys, focusId)
    var focusHandled by rememberSaveable(module, focusId) { mutableStateOf(false) }
    val highlighted by rememberSearchHighlight(focusId)
    LaunchedEffect(focusId, collapsedGroups) {
        val focusGroup = pendingFocusGroup(visibleEntries, focusId, focusHandled) ?: return@LaunchedEffect
        if (focusGroup in collapsedGroups) {
            collapsedGroups = collapsedGroups - focusGroup
            return@LaunchedEffect
        }
        val index = focusTarget.index ?: error("Setting is no longer registered: $focusId")
        listState.scrollToItem(index)
        focusHandled = true
    }
    PageScaffold(
        title = module.title,
        isBlurEnabled = LocalHyperTheme.current.isBlurEnabled,
        onBack = onBack,
        listState = listState,
    ) {
        groups.forEach { (group, rows) ->
            item("group:$group") {
                val expanded = group !in collapsedGroups
                Row(Modifier
                    .fillMaxWidth()
                    .clickable { collapsedGroups = if (expanded) collapsedGroups + group else collapsedGroups - group }
                    .padding(start = 28.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(settingGroupIcon(module, group), contentDescription = null,
                        tint = MiuixTheme.colorScheme.onBackgroundVariant, modifier = Modifier.size(18.dp))
                    SmallTitle(group, insideMargin = PaddingValues(start = 8.dp))
                    Spacer(Modifier.weight(1f))
                    Icon(
                        if (expanded) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ExpandMore1.toImageVector(),
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = MiuixTheme.colorScheme.onBackgroundVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (group !in collapsedGroups) {
                items(rows, key = { it.id }) { entry ->
                    AppCard(Modifier.nextCard()) {
                        Column(Modifier.background(if (highlighted == entry.id)
                            MiuixTheme.colorScheme.primary.copy(alpha = .14f)
                            else androidx.compose.ui.graphics.Color.Transparent)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(entry.icon, contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions.copy(alpha = if (entry.enabled) 1f else .4f),
                                    modifier = Modifier.padding(start = 16.dp).size(22.dp))
                                Box(Modifier.weight(1f)) { entry.content(entry.enabled) }
                            }
                            if (!entry.enabled && entry.prerequisite != null) Text(entry.prerequisite,
                                modifier = Modifier.padding(start = 54.dp, end = 16.dp, bottom = 12.dp),
                                fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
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
    var focusHandled by rememberSaveable(focusId) { mutableStateOf(false) }
    val highlighted by rememberSearchHighlight(focusId)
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
            itemsIndexed(categories, key = { _, item -> item.id }) { index, item ->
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
        val allEntries = entriesForGestureCategory(entries, category)
        val categoryEntries = visibleGestureEntries(allEntries, focusId)
        var collapsedGroups by rememberSaveable(category.id) {
            mutableStateOf(emptyList<String>())
        }
        stateHolder.SaveableStateProvider(category.id) {
            val listState = rememberSettingsListState(scrollPositions, gestureCategoryListKey(category.id))
            LaunchedEffect(focusId, category.id, collapsedGroups) {
                val focusGroup = pendingFocusGroup(categoryEntries, focusId, focusHandled) ?: return@LaunchedEffect
                if (focusGroup in collapsedGroups) {
                    collapsedGroups = collapsedGroups - focusGroup
                    return@LaunchedEffect
                }
                val index = settingEntryListIndex(categoryEntries, requireNotNull(focusId), collapsedGroups.toSet())
                if (index != null) listState.scrollToItem(index)
                focusHandled = true
            }
            PageScaffold(
                title = category.title,
                isBlurEnabled = LocalHyperTheme.current.isBlurEnabled,
                onBack = back,
                listState = listState,
            ) {
                if (categoryEntries.isEmpty()) allEntries.firstNotNullOfOrNull { it.prerequisite }?.let { reason ->
                    item("prerequisite") {
                        AppCard(Modifier.firstCard()) { BasicComponent(title = reason) }
                    }
                }
                categoryEntries.groupBy { it.group }.forEach { (group, rows) ->
                    item("group:$group") {
                        val expanded = group !in collapsedGroups
                        Row(Modifier
                            .fillMaxWidth()
                            .clickable { collapsedGroups = if (expanded) collapsedGroups + group else collapsedGroups - group }
                            .padding(start = 28.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(settingGroupIcon(SettingModule.GESTURES, group), contentDescription = null,
                                tint = MiuixTheme.colorScheme.onBackgroundVariant, modifier = Modifier.size(18.dp))
                            SmallTitle(group, insideMargin = PaddingValues(start = 8.dp))
                            Spacer(Modifier.weight(1f))
                            Icon(
                                if (expanded) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ExpandMore1.toImageVector(),
                                contentDescription = if (expanded) "收起" else "展开",
                                tint = MiuixTheme.colorScheme.onBackgroundVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (group !in collapsedGroups) {
                        items(rows, key = { it.id }) { entry ->
                            AppCard(Modifier.nextCard()) {
                                Column(Modifier.background(if (highlighted == entry.id)
                                    MiuixTheme.colorScheme.primary.copy(alpha = .14f)
                                    else androidx.compose.ui.graphics.Color.Transparent)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(entry.icon, contentDescription = null,
                                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions.copy(alpha = if (entry.enabled) 1f else .4f),
                                            modifier = Modifier.padding(start = 16.dp).size(22.dp))
                                        Box(Modifier.weight(1f)) { entry.content(entry.enabled) }
                                    }
                                    if (!entry.enabled && entry.prerequisite != null) Text(entry.prerequisite,
                                        modifier = Modifier.padding(start = 54.dp, end = 16.dp, bottom = 12.dp),
                                        fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                            }
                        }
                    }
                }
            }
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
