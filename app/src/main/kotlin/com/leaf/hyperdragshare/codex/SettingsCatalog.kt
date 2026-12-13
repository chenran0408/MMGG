package com.leaf.hyperdragshare.codex

import androidx.compose.runtime.Composable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.*

internal enum class SettingModule(val title: String, val icon: ImageVector, val aliases: String = "") {
    PORTAL("传送门与大爆炸", MiuixIcons.Symbol.Layers.toImageVector()),
    GESTURES("手势增强", MiuixIcons.Symbol.GesturePassword.toImageVector()),
    FREEFORM("小窗增强", MiuixIcons.Symbol.SmallWindow.toImageVector(), "悬浮窗 窗口"),
    COPY_DIRECT("复制直达", MiuixIcons.Symbol.Copy.toImageVector()),
    GENERAL("通用设置", MiuixIcons.Symbol.Settings.toImageVector());

    val groups: List<String> get() = when (this) {
        PORTAL -> listOf("触发与识别", "拖拽分享", "中转站与分词", "菜单外观", "应用避让")
        GESTURES -> listOf("总开关与通用", "底角触发", "动作与目标", "蜂巢布局", "外观与布局")
        FREEFORM -> listOf("总开关", "启动行为", "窗体布局", "窗外操作")
        COPY_DIRECT -> listOf("启用与触发", "目标应用")
        GENERAL -> listOf("运行与权限", "主题与显示", "工具与诊断", "关于")
    }
}

/** User-facing categories for the long gesture settings list. Membership is UI-only. */
internal data class SettingGroupCategory(
    val id: String,
    val title: String,
    val summary: String,
    val groups: Set<String> = emptySet(),
    val entryIds: Set<String> = emptySet(),
)

internal val GESTURE_SETTING_CATEGORIES = listOf(
    SettingGroupCategory(
        id = "general", title = "通用设置", summary = "总开关、反馈和图标显示",
        groups = setOf("总开关与通用"),
    ),
    SettingGroupCategory(
        id = "bottom", title = "底角斜滑", summary = "屏幕底角触发、上滑和扇形动作",
        groups = setOf("底角触发"), entryIds = setOf("bottom_targets"),
    ),
    SettingGroupCategory(
        id = "honeycomb", title = "蜂巢布局", summary = "二段蜂巢、滑选方式和应用排列",
        groups = setOf("蜂巢布局"), entryIds = setOf("honeycomb_targets"),
    ),
    SettingGroupCategory(
        id = "launch", title = "启动方式", summary = "全屏或小窗启动及关联目标",
        groups = setOf("动作与目标"),
    ),
    SettingGroupCategory(
        id = "appearance", title = "外观与布局", summary = "图标尺寸、扇形排布和动画",
        groups = setOf("外观与布局"),
    ),
)

internal fun gestureCategoryFor(entry: SettingEntry): SettingGroupCategory? =
    GESTURE_SETTING_CATEGORIES.firstOrNull { category ->
        entry.id in category.entryIds || entry.group in category.groups
    }

internal fun entriesForGestureCategory(
    entries: List<SettingEntry>,
    category: SettingGroupCategory,
): List<SettingEntry> = entries.filter { gestureCategoryFor(it)?.id == category.id }
    .sortedBy { it.id !in category.entryIds }

internal fun visibleGestureEntries(entries: List<SettingEntry>, focusId: String?): List<SettingEntry> {
    val hasEnabled = entries.any { it.enabled }
    return entries.filter {
        it.enabled || it.prerequisite == null || it.id == focusId ||
            (hasEnabled && secondStageRequirements(it.id).isNotEmpty())
    }
}

internal fun gestureFocusCategoryId(
    entries: List<SettingEntry>,
    focusId: String?,
): String? = focusId?.let { id ->
    entries.firstOrNull { it.id == id }?.let(::gestureCategoryFor)?.id
}

/** Keys in the order emitted by a grouped settings LazyColumn. */
internal fun settingEntryListKeys(entries: List<SettingEntry>): List<String> =
    entries.groupBy { it.group }.flatMap { (group, rows) ->
        listOf("group:$group") + rows.map { it.id }
    }

internal fun settingEntryListKeys(entries: List<SettingEntry>, collapsedGroups: Set<String>): List<String> =
    entries.groupBy { it.group }.flatMap { (group, rows) ->
        listOf("group:$group") + if (group in collapsedGroups) emptyList() else rows.map { it.id }
    }

/** LazyColumn index including one group header before each contiguous group. */
internal fun settingEntryListIndex(entries: List<SettingEntry>, entryId: String): Int? {
    return settingEntryListKeys(entries).indexOf(entryId).takeIf { it >= 0 }
}

internal fun settingEntryListIndex(
    entries: List<SettingEntry>,
    entryId: String,
    collapsedGroups: Set<String>,
): Int? = settingEntryListKeys(entries, collapsedGroups).indexOf(entryId).takeIf { it >= 0 }

internal data class SettingsFocusTarget(val id: String?, val index: Int?)

internal fun settingsFocusTarget(rowKeys: List<String>, focusId: String?): SettingsFocusTarget =
    SettingsFocusTarget(focusId, focusId?.let(rowKeys::indexOf)?.takeIf { it >= 0 })

internal fun settingsModuleListKey(module: SettingModule): String = "module:${module.name}"

internal const val GESTURE_CATEGORIES_LIST_KEY = "module:GESTURES:categories"

internal fun gestureCategoryListKey(categoryId: String): String =
    "module:GESTURES:category:$categoryId"

internal data class SettingsListPosition(val index: Int, val offset: Int)

/** Remembers UI scroll coordinates independently of dynamic settings content and route instances. */
internal class SettingsScrollPositionStore(
    private val positions: MutableMap<String, SettingsListPosition> = mutableMapOf(),
) {
    fun get(key: String): SettingsListPosition = positions[key] ?: SettingsListPosition(0, 0)

    fun createListState(key: String): LazyListState = get(key).let { LazyListState(it.index, it.offset) }

    fun save(key: String, index: Int, offset: Int) {
        positions[key] = SettingsListPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun save(key: String, state: LazyListState) {
        save(key, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
    }

    fun snapshot(): Map<String, SettingsListPosition> = positions.toMap()

    companion object {
        val Saver = androidx.compose.runtime.saveable.mapSaver<SettingsScrollPositionStore>(
            save = { store -> store.snapshot().mapValues { (_, position) -> listOf(position.index, position.offset) } },
            restore = { saved ->
                SettingsScrollPositionStore(saved.mapValues { (_, value) ->
                    val pair = value as List<*>
                    SettingsListPosition((pair.getOrNull(0) as Number).toInt(), (pair.getOrNull(1) as Number).toInt())
                }.toMutableMap())
            },
        )
    }
}

internal fun settingGroupIcon(module: SettingModule, group: String): ImageVector = when {
    group == "总开关与通用" || group == "通用设置" -> MiuixIcons.Symbol.Tune.toImageVector()
    group == "蜂巢布局" -> MiuixIcons.Symbol.GridView.toImageVector()
    group == "窗体布局" -> MiuixIcons.Symbol.MultiScreen.toImageVector()
    group.startsWith("启动") || group == "动作与目标" -> MiuixIcons.Symbol.Rocket.toImageVector()
    group.contains("中转站") -> MiuixIcons.Symbol.Folder.toImageVector()
    group.contains("识别") || group.contains("取词") -> MiuixIcons.Symbol.Scan.toImageVector()
    group.contains("避让") -> MiuixIcons.Symbol.Blocklist.toImageVector()
    group.contains("分词") -> MiuixIcons.Symbol.Cut.toImageVector()
    group.contains("外观") || group.contains("布局") || group.contains("动效") -> MiuixIcons.Symbol.Background.toImageVector()
    group.contains("分享") -> MiuixIcons.Symbol.Share.toImageVector()
    group.contains("滚动") || group.contains("窗外") -> MiuixIcons.Symbol.Tune.toImageVector()
    group.contains("目标") -> MiuixIcons.Symbol.GridView.toImageVector()
    group.contains("主题") -> MiuixIcons.Symbol.Theme.toImageVector()
    group.contains("权限") -> MiuixIcons.Symbol.Lock.toImageVector()
    group.contains("日志") || group.contains("诊断") -> MiuixIcons.Symbol.Activity.toImageVector()
    group.contains("关于") -> MiuixIcons.Symbol.Info.toImageVector()
    group.contains("底角") -> MiuixIcons.Symbol.GesturePassword.toImageVector()
    else -> module.icon
}

/** Low-frequency tuning groups start closed on the long settings pages. */
internal fun defaultCollapsedSettingGroups(module: SettingModule): Set<String> = when (module) {
    SettingModule.PORTAL -> setOf("菜单外观")
    SettingModule.FREEFORM -> setOf("窗体布局", "窗外操作")
    SettingModule.GENERAL -> setOf("工具与诊断", "关于")
    else -> emptySet()
}

/** A row is declared once: its metadata drives navigation/search and its body renders the control. */
internal data class SettingEntry(
    val id: String,
    val title: String,
    val module: SettingModule,
    val group: String,
    val summary: String = "",
    val keywords: String = "",
    val icon: ImageVector = settingGroupIcon(module, group),
    val enabled: Boolean = true,
    val prerequisite: String? = null,
    val open: (() -> Unit)? = null,
    val content: @Composable (enabled: Boolean) -> Unit,
) {
    val location: String get() = "${module.title} › $group"
    val path: String get() = "$location › $title"
    fun matches(query: String): Boolean {
        val category = if (module == SettingModule.GESTURES) gestureCategoryFor(this)?.title.orEmpty() else ""
        val haystack = "$path $category ${module.aliases} $summary $keywords"
        return matchesSettingsQuery(haystack, query)
    }
}

internal fun matchesSettingsQuery(haystack: String, query: String): Boolean =
    query.trim().split(Regex("\\s+")).all { haystack.contains(it, ignoreCase = true) }

internal fun matchesRuntimeDiagnostics(query: String): Boolean = matchesSettingsQuery(
    "首页 运行状态 运行诊断 作用域 重启 热重载 传送门 AI 引擎 ${RuntimeAction.ReloadApps.title} ${RuntimeAction.Android.title}",
    query,
)

/** Existing searchable IDs that now lead to the single feedback and diagnostics page. */
internal val UNIFIED_DIAGNOSTICS_ENTRY_IDS = setOf(
    "problem.diagnostics",
    "log.export",
    "gesture_compatibility_report",
    "gesture_feedback",
)

internal fun isUnifiedDiagnosticsEntryId(id: String): Boolean =
    id in UNIFIED_DIAGNOSTICS_ENTRY_IDS

internal fun unifiedDiagnosticsEntry(onOpen: () -> Unit): SettingEntry {
    val title = "问题反馈与诊断"
    return SettingEntry(
        id = "problem.diagnostics",
        title = title,
        module = SettingModule.GENERAL,
        group = "工具与诊断",
        keywords = "日志 报告 反馈 导出 ZIP export diagnostic compatibility",
        icon = MiuixIcons.Symbol.Feedback1.toImageVector(),
        open = onOpen,
        content = { enabled ->
            top.yukonga.miuix.kmp.preference.ArrowPreference(
                title = title,
                enabled = enabled,
                onClick = onOpen,
            )
        },
    )
}
