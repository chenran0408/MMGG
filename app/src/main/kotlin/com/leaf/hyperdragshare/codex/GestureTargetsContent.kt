package com.leaf.hyperdragshare.codex

import com.hyperglass.ui.theme.LocalHyperTheme
import com.hyperglass.ui.util.PageScaffold
import com.hyperglass.ui.util.AppTabRow
import com.hyperglass.ui.util.AppDialogButton
import com.hyperglass.ui.util.AppDialogButtonRole
import com.hyperglass.ui.util.FoldUnder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import com.hyperglass.ui.util.AppCard
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.platform.LocalContext
import android.content.ComponentName
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import com.leaf.hyperdragshare.gestures.config.HoneycombPositions
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.leaf.hyperdragshare.gestures.config.AppTarget
import com.leaf.hyperdragshare.gestures.config.ConfigContract
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import com.leaf.hyperdragshare.gestures.config.ShortcutIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Search
import com.hyperglass.ui.util.AppDialog
import top.yukonga.miuix.kmp.basic.TooltipAnchorPosition
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.TooltipDefaults
import top.yukonga.miuix.kmp.basic.PlainTooltip
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.Collator
import java.util.Locale
import kotlin.math.roundToInt

internal data class GestureTargetRow(
    val target: AppTarget,
    val label: String,
    val summary: String,
    val icon: Bitmap?,
    val systemApp: Boolean = false,
)

internal fun selectedTargets(rows: List<GestureTargetRow>) = rows.map { it.target }


private enum class TargetPickerTab { Apps, Shortcuts }
private enum class AppCategory { All, User, System, Dual }
private val sessionSaver = Saver<TargetSession, String>(
    save = { it.snapshot() }, restore = { TargetSession.restore(it) },
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun GestureTargetsContent(
    context: Context,
    group: String,
    onBack: () -> Unit,
    onEditHoneycombLayout: (() -> Unit)? = null,
) {
    val store = remember(context) { ConfigStore(context.applicationContext) }
    TargetEditor(store, group, onBack)
}

@Composable
internal fun TargetEditor(store: ConfigStore, group: String, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val honeycomb = group == "honeycomb"
    val maximum = remember(store, group) { maximumFor(store, group) }
    val session = rememberSaveable(group, saver = sessionSaver) {
        val items = readTargets(store, group)
        val positions = if (honeycomb) HoneycombPositions.read(
            store.preferences().getString(ConfigContract.KEY_HONEYCOMB_POSITIONS, ""),
            items.map { it.positionIdentity() }, maximum,
        ) else null
        TargetSession(TargetDraft(items, positions))
    }
    val draft = session.draft
    val pending = LocalGesturesRestartPending.current
    val focus = LocalFocusManager.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var vacancy by rememberSaveable { mutableStateOf<Int?>(null) }
    var placement by rememberSaveable { mutableStateOf(Placement.Append) }
    var reset by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var right by rememberSaveable { mutableStateOf(false) }
    val viewport = rememberSaveable(saver = HoneycombViewport.saver) { HoneycombViewport() }
    var tab by rememberSaveable { mutableStateOf(TargetPickerTab.Apps) }
    var category by rememberSaveable { mutableStateOf(AppCategory.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var loadState by remember { mutableStateOf(TargetPickerLoadState()) }
    val saved = remember(session) { draft.targets }
    val catalogChanges = remember(context, store) { Channel<Unit>(Channel.CONFLATED) }

    DisposableEffect(context, catalogChanges) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                catalogChanges.trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            ConfigContract.CATALOG_URI,
            false,
            observer,
        )
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
            catalogChanges.close()
        }
    }
    LaunchedEffect(context, store, catalogChanges) {
        suspend fun reloadCatalog() {
            loadState = loadState.beginRefresh()
            try {
                val loadedRows = withContext(Dispatchers.IO) { loadPickerRows(context, store, saved) }
                loadState = loadState.loaded(loadedRows)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                DragShareLog.w("Gesture/Targets", "Target catalog refresh failed", error)
                loadState = loadState.failed()
            }
        }
        reloadCatalog()
        for (unusedEvent in catalogChanges) reloadCatalog()
    }
    val pickerRows = loadState.rows
    val rows = remember(pickerRows) { pickerRows.associateBy { targetKey(it.target) } }
    val owners = remember(draft) { draft.targets.map { targetKey(it) } }
    val visible = remember(draft, rows, maximum) {
        draft.visible(maximum, owners.filterNot { it in rows }.toSet())
    }
    val shown = visible.map { targetKey(it) }
    val limit = if (honeycomb) ConfigContract.MAX_HONEYCOMB_MAX_TARGETS else ConfigContract.MAX_FAN_MAX_TARGETS
    val full = visible.size >= maximum || owners.size >= limit
    val active = selected?.takeIf { it in shown }
    val grid = remember(draft, maximum) {
        draft.positions?.withEmptySlots(maxOf(maximum, owners.size + 6))
    }
    fun highlight(id: String? = null) {
        selected = id
        vacancy = null
        placement = Placement.Append
    }
    fun choose(id: String?, slot: Int?) {
        focus.clearFocus()
        if (placement == Placement.Move && active != null && grid != null && slot != null) {
            session.edit(draft.moveCell(grid.slots.indexOfFirst { it.owner == active }, slot))
            highlight(active)
        } else {
            highlight(id)
            vacancy = slot?.takeIf { id == null && !full }
            if (id != null) placement = if (honeycomb || full) Placement.Replace else Placement.Insert
        }
    }
    fun add(target: AppTarget) {
        focus.clearFocus()
        val id = targetKey(target)
        if (id in owners) {
            highlight(id)
        } else {
            val replace = active?.takeIf { placement == Placement.Replace }
            val before = active?.takeIf { placement == Placement.Insert }
            val next = draft.place(target, before = before, replace = replace, slot = vacancy)
            session.edit(next)
            highlight(id)
        }
        viewport.reset()
    }
    val filteredRows = remember(pickerRows, tab, category, query, owners) {
        val needle = query.trim()
        pickerRows.filter { row ->
            val matches = when (tab) {
                TargetPickerTab.Shortcuts -> row.target.isShortcut
                TargetPickerTab.Apps -> !row.target.isShortcut && when (category) {
                    AppCategory.All -> true
                    AppCategory.User -> row.target.userId == 0 && !row.systemApp
                    AppCategory.System -> row.target.userId == 0 && row.systemApp
                    AppCategory.Dual -> row.target.userId != 0
                }
            }
            matches && (row.label.contains(needle, true) || row.summary.contains(needle, true))
        }.sortedBy { targetKey(it.target) !in owners }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(query, tab, category) { listState.scrollToItem(0) }
    PageScaffold(
        title = if (honeycomb) "蜂巢目标" else "底部扇形",
        isBlurEnabled = LocalHyperTheme.current.isBlurEnabled,
        onBack = onBack,
        actions = {
            EditorAction("取消", onClick = onBack)
            EditorAction("撤销", session.canUndo) {
                session.undo()
                highlight()
                viewport.reset()
            }
            EditorAction("保存", session.dirty) {
                session.draft.save(store)
                showGestureConfigSaved(context, pending)
                onBack()
            }
        },
        dialogs = {
            AppDialog(show = showHelp, title = "布局操作说明",
                summary = if (honeycomb) "点空位后从目录添加，双指缩放。长按拖动，或选中图标后点「移动」，再点空位移入或点另一图标交换。"
                    else "长按图标拖动排序。点选图标后，选择「前插」或「替换」，再从目录选择目标。",
                onDismissRequest = { showHelp = false }) {
                AppDialogButton("知道了", onClick = { showHelp = false }, modifier = Modifier.fillMaxWidth(),
                    role = AppDialogButtonRole.Primary)
            }
            AppDialog(show = reset, title = "恢复预设目标", summary = "将替换本组目标和布局，保存后无法恢复。",
                onDismissRequest = { reset = false }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppDialogButton("取消", onClick = { reset = false }, modifier = Modifier.weight(1f))
                    AppDialogButton("恢复预设", onClick = {
                        val preset = TargetDraft(store.presetTargets(honeycomb))
                        session.edit(if (honeycomb) preset.compact() else preset)
                        highlight()
                        viewport.reset()
                        reset = false
                    }, modifier = Modifier.weight(1f), role = AppDialogButtonRole.Destructive)
                }
            }
        },
        listModifier = Modifier.imePadding(),
    ) {
        item(key = group) {
            val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            val preview: @Composable (Modifier) -> Unit = { modifier ->
                AppCard(modifier = modifier, insideMargin = PaddingValues(0.dp)) {
                    val mode = when (placement) {
                        Placement.Move -> "移动"
                        Placement.Insert -> "前插"
                        Placement.Replace -> "替换"
                        Placement.Append -> if (vacancy != null) "空位" else ""
                    }
                    val hidden = owners.size - shown.size
                    val count = "${shown.size}/$maximum" + if (hidden > 0) " · 隐藏 $hidden" else ""
                    val accent = MiuixTheme.colorScheme.primary
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(count, Modifier.background(accent.copy(alpha = .1f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 12.sp, color = accent)
                        val label = listOfNotNull(mode.takeIf { it.isNotEmpty() }, active?.let { rows.getValue(it).label })
                            .joinToString(" · ")
                        Text(label, Modifier.weight(1f).padding(start = 8.dp), fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TargetIconAction("布局操作说明", MiuixIcons.Symbol.Info.toImageVector(), onClick = { showHelp = true })
                    }
                    TargetCanvas(Modifier.fillMaxWidth().weight(1f), store, grid, shown, rows,
                        active, vacancy, !full || placement == Placement.Move, right, viewport, ::choose) { from, to ->
                        if (grid != null) {
                            session.edit(draft.moveCell(from, to))
                            highlight(grid.slots[from].owner)
                        } else {
                            session.edit(draft.moveFan(visible, from, to))
                            highlight(shown[from])
                        }
                    }
                    val editing = active != null || vacancy != null
                    AnimatedVisibility(visible = editing,
                        enter = expandVertically(spring(.9f)) + fadeIn(spring(.9f)),
                        exit = shrinkVertically(spring(.9f)) + fadeOut(spring(.9f))) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            if (active != null) {
                                if (!honeycomb && !full) EditorAction("前插", chosen = placement == Placement.Insert) {
                                    placement = Placement.Insert
                                }
                                EditorAction("替换", chosen = placement == Placement.Replace) { placement = Placement.Replace }
                                if (honeycomb) EditorAction("移动", chosen = placement == Placement.Move) { placement = Placement.Move }
                                EditorAction("删除", destructive = true) {
                                    session.edit(draft.remove(active))
                                    highlight()
                                }
                            }
                            EditorAction("取消") { highlight() }
                        }
                    }
                    FoldUnder(visible = !editing) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (honeycomb) {
                                EditorAction("−") { viewport.zoomBy(0.8f) }
                                EditorAction("＋") { viewport.zoomBy(1.25f) }
                                EditorAction("复位") { viewport.reset() }
                                EditorAction("紧凑排列") {
                                    session.edit(draft.compact())
                                    viewport.reset()
                                    highlight()
                                }
                            } else {
                                AppTabRow(listOf("左下角", "右下角"), if (right) 1 else 0, { right = it == 1 },
                                    modifier = Modifier.width(with(LocalDensity.current) { 168.sp.toDp() }), contour = true)
                            }
                            EditorAction("恢复预设") { reset = true }
                        }
                    }
                }
            }
            val search: @Composable () -> Unit = {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    label = if (tab == TargetPickerTab.Apps) "搜索应用" else "搜索快捷方式",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    leadingIcon = {
                        Icon(MiuixIcons.Symbol.Search.toImageVector(), contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = 12.dp, end = 8.dp).size(20.dp))
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        { TargetIconAction("清除搜索", MiuixIcons.Symbol.Close1.toImageVector(), onClick = { query = "" }) }
                    } else null,
                )
            }
            val catalog: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    search()
                    if (!keyboard) {
                        val density = LocalDensity.current
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            val tabs = listOf("全部", "个人", "系统", "双开", "快捷方式")
                            val selectedTab = if (tab == TargetPickerTab.Shortcuts) 4 else category.ordinal
                            val onSelect: (Int) -> Unit = { index ->
                                tab = if (index == 4) TargetPickerTab.Shortcuts else TargetPickerTab.Apps
                                if (index < 4) category = AppCategory.entries[index]
                                if (index == 4) store.requestShortcutCatalog()
                                if (index == 3) store.requestActivityCatalog()
                            }
                            val minWidth = (290f * density.fontScale).dp
                            if (minWidth > maxWidth) {
                                Box(Modifier.horizontalScroll(rememberScrollState())) {
                                    AppTabRow(tabs, selectedTab, onSelect, modifier = Modifier.width(minWidth), contour = true)
                                }
                            } else {
                                AppTabRow(tabs, selectedTab, onSelect, modifier = Modifier.fillMaxWidth(), contour = true)
                            }
                        }
                    }
                    LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        when {
                            loadState.refreshing -> item { CircularProgressIndicator(Modifier.size(24.dp)) }
                            loadState.error != null -> item {
                                EditorAction("读取失败，点此重试") { catalogChanges.trySend(Unit) }
                            }
                            filteredRows.isEmpty() -> item { Text("没有匹配的目标", Modifier.padding(12.dp)) }
                        }
                        items(filteredRows, key = { targetKey(it.target) }) { row ->
                            val id = targetKey(row.target)
                            val exists = id in owners
                            val replacing = placement == Placement.Replace && active != null
                            val enabled = if (exists) id in shown else replacing || (!full && placement != Placement.Move)
                            val action = when {
                                id == active -> "已选中"
                                id in shown -> "定位"
                                exists -> "已隐藏"
                                replacing -> "替换"
                                full -> "已满"
                                placement == Placement.Insert -> "插入"
                                else -> "添加"
                            }
                            AppCard(insideMargin = PaddingValues(0.dp)) {
                                BasicComponent(modifier = Modifier.fillMaxWidth(), enabled = enabled,
                                    startAction = { TargetIcon(row, Modifier.padding(end = 8.dp)) },
                                    endActions = { Text(action, fontSize = 13.sp) },
                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    onClick = { add(row.target) }) {
                                    Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(row.summary, fontSize = 12.sp, maxLines = 1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillParentMaxSize()) {
                if (maxWidth > maxHeight && maxWidth >= 480.dp) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        preview(Modifier.weight(1f).fillMaxHeight())
                        catalog(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        preview(Modifier.fillMaxWidth().height(this@BoxWithConstraints.maxHeight * if (keyboard) 0.49f else 0.45f))
                        catalog(Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
        }
    }
}

private enum class Placement { Append, Insert, Replace, Move }

@Composable
private fun EditorAction(
    label: String,
    enabled: Boolean = true,
    chosen: Boolean? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tint = when {
        !enabled -> colors.onSurfaceVariantSummary
        destructive -> colors.error
        else -> colors.primary
    }
    val shape = RoundedCornerShape(50)
    val highlight = if (chosen == true) Modifier.background(tint.copy(alpha = .12f), shape) else Modifier
    Text(label, modifier = highlight.clip(shape).semantics { if (chosen != null) selected = chosen }
        .clickable(enabled = enabled, onClick = onClick).padding(10.dp), fontSize = 14.sp, color = tint)
}
@Composable
private fun TargetIconAction(
    description: String,
    imageVector: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(description) } },
        state = rememberTooltipState(),
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(48.dp).semantics { contentDescription = description },
            minWidth = 48.dp,
            minHeight = 48.dp,
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = null,
                tint = if (enabled) MiuixTheme.colorScheme.onSurface
                    else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

private suspend fun loadPickerRows(context: Context, store: ConfigStore, saved: List<AppTarget>): List<GestureTargetRow> {
    val pm = context.packageManager
    val rows = LinkedHashMap<String, GestureTargetRow>()
    val iconSizePx = (44f * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    listOf(AppTarget.moreApps(), AppTarget.regionOcr()).forEach { target ->
        rows[targetKey(target)] = builtInRow(context, target, iconSizePx)
    }
    @Suppress("DEPRECATION")
    val launcherActivities = pm.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
    )
    launcherActivities.forEach { result ->
        val info = result.activityInfo ?: return@forEach
        if (info.packageName == context.packageName) return@forEach
        val component = ComponentName(info.packageName, info.name)
        val target = AppTarget(component.flattenToString())
        val (label, labelIssue) = try {
            result.loadLabel(pm).toString().ifBlank { info.packageName } to null
        } catch (_: Resources.NotFoundException) {
            info.packageName to "名称资源不可用"
        }
        val (icon, iconIssue) = try {
            drawableToBitmap(result.loadIcon(pm), iconSizePx) to null
        } catch (_: Resources.NotFoundException) {
            null to "图标资源不可用"
        }
        rows[targetKey(target)] = GestureTargetRow(
            target = target,
            label = label,
            summary = info.packageName + (labelIssue?.let { " · $it" } ?: "") +
                (iconIssue?.let { " · $it" } ?: ""),
            icon = icon,
            systemApp = isSystemApp(info.applicationInfo),
        )
    }
    store.getActivityCatalog().forEach { activity ->
        val component = ComponentName.unflattenFromString(activity.component) ?: return@forEach
        val target = AppTarget(activity.component, activity.userId)
        if (rows.containsKey(targetKey(target))) return@forEach
        val (icon, iconIssue) = try {
            drawableToBitmap(pm.getActivityInfo(component, 0).loadIcon(pm), iconSizePx) to null
        } catch (_: PackageManager.NameNotFoundException) {
            return@forEach
        } catch (_: SecurityException) {
            null to "系统未开放双开应用图标"
        } catch (_: Resources.NotFoundException) {
            null to "图标资源不可用"
        }
        rows[targetKey(target)] = GestureTargetRow(
            target, activity.label,
            "${component.packageName} · 双开" + (iconIssue?.let { " · $it" } ?: ""), icon,
        )
    }
    appendShortcuts(context, store, rows, iconSizePx)
    for (target in saved) {
        val key = targetKey(target)
        if (key in rows) continue
        try {
            if (target.isShortcut) {
                val icon = ShortcutIconLoader.load(context, target.packageName(), target.shortcutId, target.userId)
                rows[key] = fallbackRow(target).copy(icon = drawableToBitmap(icon, iconSizePx))
            } else {
                val info = pm.getActivityInfo(target.componentName() ?: continue, 0)
                if (info.enabled && info.applicationInfo?.enabled == true) {
                    rows[key] = GestureTargetRow(target, info.loadLabel(pm).toString(), targetSummary(target),
                        drawableToBitmap(info.loadIcon(pm), iconSizePx), isSystemApp(info.applicationInfo))
                }
            }
        } catch (_: PackageManager.NameNotFoundException) {
            continue
        } catch (error: SecurityException) {
            DragShareLog.w("Gesture/Targets", "Saved target inaccessible", error)
        } catch (error: Resources.NotFoundException) {
            DragShareLog.w("Gesture/Targets", "Missing target resources", error)
            rows[key] = fallbackRow(target)
            continue
        }
    }
    return rows.values.sortedWith(compareBy(Collator.getInstance(Locale.CHINA)) { it.label })
}

private fun appendShortcuts(
    context: Context,
    store: ConfigStore,
    rows: MutableMap<String, GestureTargetRow>,
    iconSizePx: Int,
) {
    store.getShortcutCatalog().forEach { shortcut ->
        val target = if (shortcut.launcherShortcut) {
            AppTarget.launcherShortcut(shortcut.packageName, shortcut.shortcutId,
                shortcut.label, shortcut.intentUri, shortcut.userId)
        } else AppTarget.shortcut(
            shortcut.packageName, shortcut.shortcutId, shortcut.label, shortcut.userId,
        )
        val (icon, iconIssue) = try {
            drawableToBitmap(ShortcutIconLoader.load(
                context, shortcut.packageName, shortcut.shortcutId, shortcut.userId,
            ), iconSizePx) to null
        } catch (_: PackageManager.NameNotFoundException) {
            return@forEach
        } catch (_: Resources.NotFoundException) {
            null to "快捷方式图标资源不可用"
        }
        rows[targetKey(target)] = GestureTargetRow(
            target,
            shortcut.label,
            shortcut.packageName +
                (if (shortcut.launcherShortcut) " · 桌面快捷方式" else " · 快捷方式") +
                (iconIssue?.let { " · $it" } ?: ""),
            icon,
        )
    }
}

private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    return Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
    }
}

private fun isSystemApp(info: ApplicationInfo?): Boolean = info != null &&
    (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0

private fun readTargets(store: ConfigStore, group: String): List<AppTarget> = when (group) {
    "honeycomb" -> store.honeycombTargets
    else -> store.targets
}

private fun maximumFor(store: ConfigStore, group: String): Int {
    val prefs = store.preferences()
    return when (group) {
        "honeycomb" -> prefs.getInt(ConfigContract.KEY_HONEYCOMB_MAX_TARGETS,
            ConfigContract.DEFAULT_HONEYCOMB_MAX_TARGETS)
        else -> prefs.getInt(ConfigContract.KEY_FAN_MAX_TARGETS,
            ConfigContract.DEFAULT_FAN_MAX_TARGETS)
    }
}

private fun builtInRow(context: Context, target: AppTarget, iconSizePx: Int): GestureTargetRow {
    val icon = target.builtInIconResource()
    return fallbackRow(target).copy(icon = drawableToBitmap(context.getDrawable(icon)!!, iconSizePx))
}

private fun fallbackRow(target: AppTarget) = GestureTargetRow(
    target,
    target.shortcutLabel.ifBlank { target.packageName() },
    when {
        target.isMoreApps -> "打开可搜索的完整应用目录"
        target.isRegionOcr -> "识别当前屏幕上的文字"
        else -> targetSummary(target)
    },
    null,
)

private fun targetSummary(target: AppTarget): String = when {
    target.isShortcut -> target.packageName() + if (target.isLauncherShortcut) " · 桌面快捷方式" else " · 快捷方式"
    target.userId != 0 -> target.packageName() + " · 双开"
    else -> target.packageName()
}

private fun targetKey(target: AppTarget): String = target.positionIdentity()

@Composable
internal fun TargetIcon(row: GestureTargetRow, modifier: Modifier = Modifier) {
    val bitmap = row.icon
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = null,
            modifier = modifier.size(44.dp))
    } else {
        Box(modifier = modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Text(row.label.firstOrNull()?.toString() ?: "?", color = MiuixTheme.colorScheme.primary)
        }
    }
}
