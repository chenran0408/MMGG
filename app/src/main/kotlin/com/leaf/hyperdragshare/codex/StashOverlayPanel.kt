package com.leaf.hyperdragshare.codex

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import com.hyperglass.ui.theme.AppTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowInsets
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.state.ToggleableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Document
import java.io.IOException

@Composable
internal fun TraySelectionCard(selected: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val fill by animateColorAsState(
        if (selected) colors.primary.copy(alpha = .12f) else colors.surfaceContainer, spring(.9f))
    val border by animateColorAsState(colors.primary.copy(alpha = if (selected) .72f else 0f), spring(.9f))
    val scale = animateFloatAsState(if (selected) .985f else 1f, spring(.85f))
    Card(
        modifier = modifier.fillMaxWidth().graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
        }
            .border(1.dp, border, RoundedCornerShape(16.dp)),
        colors = CardDefaults.defaultColors(color = fill),
    ) { content() }
}

internal fun stashShelfSize(width: Int, height: Int, density: Float, fontScale: Float): IntSize {
    val controls = 3 * 48 + 5 * 8
    val card = maxOf(108f, 80f * fontScale) + 20
    return IntSize(
        minOf(width, (width - (24 * density).roundToInt()).coerceIn(minOf(width, (208 * density).roundToInt()), (420 * density).roundToInt())),
        minOf(height, (maxOf(388f, controls + card) * density).roundToInt()),
    )
}

/** Top panel below the status bar; storage and image grants stay under the module UID. */
object StashOverlayPanel {
    private val main = Handler(Looper.getMainLooper())
    private var active: Shelf? = null

    @JvmStatic @JvmOverloads fun show(context: Context, confirmClear: Boolean = false) {
        val app = context.applicationContext
        main.post {
            if (app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return@post
            StashSavedNotice.dismiss()
            if (!Settings.canDrawOverlays(app)) {
                Toast.makeText(app, "请先在“模块设置→悬浮窗权限”中授权，再打开顶部中转站", Toast.LENGTH_LONG).show()
                return@post
            }
            val shelf = active ?: Shelf(app).also { active = it }
            shelf.expand(confirmClear)
        }
    }

    /** Saving should leave the source application usable, without opening a tray over it. */
    @JvmStatic @JvmOverloads fun contentAdded(context: Context, count: Int = 1) {
        val app = context.applicationContext
        main.post {
            val island = StashFocusIslandNotifier.contentAdded()
            if (app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return@post
            val shelf = active
            when {
                shelf != null -> shelf.refresh()
                island -> StashSavedNotice.dismiss()
                Settings.canDrawOverlays(app) -> StashSavedNotice.show(app, count)
                else -> Toast.makeText(app, "已存入中转站", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @JvmStatic fun dismiss() {
        main.post {
            StashSavedNotice.dismiss()
            active?.let { shelf ->
                shelf.overlay.dismiss()
            }
        }
    }

    private class Shelf(private val app: Context) {
        private var imeBottomInset = 0
        private val displayManager = app.getSystemService(DisplayManager::class.java)
        private val display = requireNotNull(displayManager.getDisplay(Display.DEFAULT_DISPLAY))
        private val context = app.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var entries by mutableStateOf<List<StashStore.Entry>>(emptyList())
        private val batches by derivedStateOf { stashBatches(entries) }
        private val groupedEntryIds by derivedStateOf { stashGroupedEntryIds(batches) }
        private val listState = LazyListState()
        private var loading by mutableStateOf(false)
        private var reloadRequested = false
        private var message by mutableStateOf<String?>(null)
        private var draggingContent by mutableStateOf(false)
        private var selectionMode by mutableStateOf(false)
        private var selectedIds by mutableStateOf<Set<String>>(emptySet())
        private var filter by mutableStateOf(TrayFilter.All)
        private var confirmDelete by mutableStateOf(false)
        private var updating by mutableStateOf(false)
        private var preview by mutableStateOf<StashStore.Entry?>(null)
        private var openedBatchId by mutableStateOf<String?>(null)
        private val tray by derivedStateOf { TrayContent(batches, openedBatchId, filter) }
        private val screenOffReceiver: BroadcastReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                overlay.dismiss()
            }
        }
        private val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == display.displayId && active === this@Shelf) resize()
            }
        }
        val overlay: InteractiveOverlayWindow = InteractiveOverlayWindow(context, OverlayWindowPolicy.application(),
            onDismissed = {
                app.unregisterReceiver(screenOffReceiver)
                displayManager.unregisterDisplayListener(displayListener)
                reloadRequested = false
                scope.cancel()
                if (active === this) active = null
            },
            onFailure = { report("中转站窗口无法显示", it) },
        ) { Content() }

        init {
            overlay.window.decorView.setOnApplyWindowInsetsListener { _, insets ->
                // Decor insets are relative to this small window. Placement uses display coordinates.
                val displayInsets = context.getSystemService(WindowManager::class.java)
                    .currentWindowMetrics.windowInsets
                val imeType = WindowInsets.Type.ime()
                val nextImeBottom = if (displayInsets.isVisible(imeType)) {
                    displayInsets.getInsets(imeType).bottom
                } else {
                    0
                }
                if (imeBottomInset != nextImeBottom) {
                    imeBottomInset = nextImeBottom
                    resize()
                }
                insets
            }
            app.registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
                Context.RECEIVER_NOT_EXPORTED)
            displayManager.registerDisplayListener(displayListener, main)
        }

        fun refresh() {
            if (overlay.show()) reload()
        }

        private var clearRequested = false

        fun expand(confirmClear: Boolean = false) {
            if (overlay.isDragHandoffActive) return
            resize()
            if (overlay.show()) {
                StashFocusIslandNotifier.refresh(opened = true)
                clearRequested = confirmClear
                reload()
            }
        }

        fun collapse() {
            if (overlay.isDragHandoffActive) return
            overlay.dismiss()
        }

        private fun startContentDrag(source: View, clip: ClipData,
            shadow: View.DragShadowBuilder, flags: Int): Boolean {
            val operation = OperationTrace.read(clip)
            val stashSession = StashDragContract.session(clip.description) ?: return false
            var started = false
            overlay.observeDragHandoff({ active === this@Shelf },
                onDropped = ::collapse,
                onStarted = {
                    OperationTrace.event(operation, "source_drag_start", "observed")
                    draggingContent = true
                },
                onFinished = {
                    OperationTrace.event(operation, "source_drag_finish_callback",
                        if (it) "drop_accepted" else "not_accepted_or_observation_cancelled")
                    draggingContent = false
                    if (!it && active === this@Shelf) resize()
                },
                stashSession = stashSession,
            )
            try {
                started = source.startDragAndDrop(clip, shadow, null, flags)
                OperationTrace.event(operation, "source_drag_dispatch",
                    if (started) "native_start_returned_true" else "native_start_returned_false")
                return started
            } finally {
                // Failed startup has no ENDED event; leave the original content and selection visible.
                if (!started) overlay.cancelTextDragObservation()
            }
        }

        private fun back() {
            when {
                confirmDelete -> confirmDelete = false
                preview != null -> preview = null
                openedBatchId != null -> { openedBatchId = null; listState.requestScrollToItem(0) }
                else -> collapse()
            }
        }

        private fun resize() {
            if (overlay.isDragHandoffActive) return
            val windowMetrics = context.getSystemService(WindowManager::class.java).currentWindowMetrics
            val metrics = windowMetrics.bounds
            val insets = windowMetrics.windowInsets.getInsets(WindowInsets.Type.systemBars() or
                WindowInsets.Type.displayCutout() or WindowInsets.Type.mandatorySystemGestures())
            val bottomInset = maxOf(insets.bottom, imeBottomInset)
            val density = context.resources.displayMetrics.density
            val size = stashShelfSize(metrics.width() - insets.left - insets.right,
                (metrics.height() - insets.top - bottomInset).coerceAtLeast(1), density,
                context.resources.configuration.fontScale)
            overlay.window.attributes = overlay.window.attributes.apply {
                width = size.width
                height = size.height
                gravity = Gravity.TOP or Gravity.LEFT
                x = insets.left + (metrics.width() - insets.left - insets.right - width).coerceAtLeast(0) / 2
                y = insets.top + minOf((8 * density).roundToInt(), (metrics.height() - bottomInset - insets.top - height).coerceAtLeast(0))
                flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
        }

        @Composable private fun PanelTitle() {
            Column(
                Modifier.fillMaxWidth().height(48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(when {
                    confirmDelete -> "确认移除"
                    preview != null -> if (preview?.nodeThumbnail == true) "缩略图" else "图片预览"
                    selectionMode -> "已选 ${selectedIds.size} 项"
                    openedBatchId != null -> "分组 · ${tray.ids.size}"
                    else -> "中转站 · ${tray.ids.size}"
                }, color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        private fun changeFilter(next: TrayFilter) {
            if (next == filter) return
            filter = next
            selectedIds = tray.visibleSelection(selectedIds)
            listState.requestScrollToItem(0)
        }

        private fun reload() {
            if (loading || updating) {
                reloadRequested = true
                return
            }
            scope.launch {
                loading = true
                message = null
                try {
                    val updated = withContext(Dispatchers.IO) { StashStore(app).use { it.listEntries() } }
                    entries = updated
                    if (openedBatchId != null && entries.none { it.batchId == openedBatchId }) openedBatchId = null
                    preview = preview?.let { image -> entries.firstOrNull { it.id == image.id } }
                    val ids = entries.map { it.id }.toSet()
                    selectedIds = selectedIds.intersect(ids)
                    if (clearRequested && ids.isNotEmpty()) {
                        preview = null
                        openedBatchId = null
                        filter = TrayFilter.All
                        selectionMode = true
                        selectedIds = ids
                        confirmDelete = true
                    }
                } catch (error: IOException) {
                    report("读取中转站失败", error)
                } catch (error: SecurityException) {
                    report("系统拒绝读取中转站", error)
                } finally {
                    clearRequested = false
                    loading = false
                    drainReload()
                }
            }
        }

        private fun drainReload() {
            if (!reloadRequested) return
            reloadRequested = false
            reload()
        }

        private fun deleteSelected() {
            if (updating) return
            val targets = tray.visibleSelection(selectedIds)
            confirmDelete = false
            updating = true
            scope.launch {
                try {
                    for (id in targets) {
                        withContext(Dispatchers.IO) { StashStore(app).use { it.delete(id) } }
                        entries = entries.filterNot { it.id == id }
                        selectedIds = selectedIds - id
                    }
                    cancelSelection()
                    if (openedBatchId != null && entries.none { it.batchId == openedBatchId }) openedBatchId = null
                } catch (error: IOException) {
                    report("删除未完成，剩余内容已保留", error)
                } catch (error: SecurityException) {
                    report("系统拒绝删除，剩余内容已保留", error)
                } finally {
                    updating = false
                    drainReload()
                    StashFocusIslandNotifier.refresh()
                }
            }
        }

        private fun regroup(selected: List<StashStore.Entry>, split: Boolean) {
            if (updating) return
            updating = true
            message = null
            scope.launch {
                try {
                    val (batchId, refreshed) = withContext(Dispatchers.IO) {
                        StashStore(app).use { store ->
                            val ids = selected.map { it.id }
                            val batch = if (split) { store.ungroupEntries(ids); null }
                                else store.groupEntries(ids)
                            batch to store.listEntries()
                        }
                    }
                    entries = refreshed
                    openedBatchId = batchId
                    cancelSelection()
                    listState.requestScrollToItem(0)
                } catch (error: IOException) {
                    report(if (split) "无法拆开分组" else "无法合并分组", error)
                } catch (error: SecurityException) {
                    report("系统拒绝修改分组", error)
                } finally {
                    updating = false
                    drainReload()
                }
            }
        }

        private fun cancelSelection() {
            selectedIds = emptySet()
            selectionMode = false
        }

        private fun selectedEntries() = if (selectedIds.isEmpty()) emptyList()
            else batches.asSequence().flatten().filter { it.id in selectedIds }.toList()

        private fun canUngroupSelection() = selectedIds.any(groupedEntryIds::contains)

        private fun openText(entry: StashStore.Entry) {
            if (BigBangOverlayLauncher.showText(app, entry.text.orEmpty(), -1, -1)) collapse()
        }

        private fun recognizePreview(image: StashStore.Entry) {
            ImageOcrOverlay.startWithResult(app, StashImageProvider.uriForEntry(image.id)) { text ->
                if (text != null && active === this && preview?.id == image.id &&
                    !app.getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
                    BigBangOverlayLauncher.showText(app, text, -1, -1)
                ) collapse()
            }
        }

        fun report(label: String, error: Exception) {
            DragShareLog.w("DragShare/StashWindow", label, error)
            message = "$label：${error.message.orEmpty()}"
            Toast.makeText(app, message, Toast.LENGTH_LONG).show()
        }

        @Composable private fun ShelfItem(entry: StashStore.Entry, dragSelection: List<StashStore.Entry>) {
            val selected = entry.id in selectedIds
            val open = {
                if (selectionMode) {
                    selectedIds = if (selected) selectedIds - entry.id else selectedIds + entry.id
                } else if (entry.kind == StashStore.KIND_TEXT) openText(entry)
                else preview = entry
            }
            TraySelectionCard(selected) {
                StashDraggableContent(if (selectionMode) dragSelection else listOf(entry),
                    Modifier.fillMaxWidth(), enabled = !updating, draggable = !selectionMode || selected,
                    startDrag = ::startContentDrag, onClick = open) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (entry.kind == StashStore.KIND_IMAGE) {
                            StashImage(entry, 480, Modifier.weight(1f).height(108.dp), ContentScale.Fit)
                        } else {
                            Text(entry.text.orEmpty(), Modifier.weight(1f).heightIn(min = 48.dp),
                                fontSize = 14.sp, lineHeight = 20.sp, maxLines = 4,
                                overflow = TextOverflow.Ellipsis, color = MiuixTheme.colorScheme.onSurface)
                        }
                        if (selectionMode) Checkbox(
                            state = if (selected) ToggleableState.On else ToggleableState.Off,
                            modifier = Modifier.size(48.dp).semantics {
                                contentDescription = if (selected) "取消选择这条内容" else "选择这条内容"
                            },
                            enabled = !updating, onClick = open,
                        )
                    }
                }
            }
        }

        @Composable private fun ShelfBatch(batch: List<StashStore.Entry>, dragSelection: List<StashStore.Entry>) {
            if (batch.size == 1) {
                ShelfItem(batch.first(), dragSelection)
                return
            }
            val ids = batch.map { it.id }.toSet()
            val selectedCount = ids.count { it in selectedIds }
            StashBatchCard(batch, imageHeight = 80.dp,
                enabled = !updating, selectionMode = selectionMode, selectedCount = selectedCount,
                dragEntries = if (selectionMode) dragSelection else batch,
                startDrag = ::startContentDrag, onClick = {
                    if (selectionMode) {
                        selectedIds = if (selectedCount == batch.size) selectedIds - ids else selectedIds + ids
                    } else {
                        openedBatchId = batch.first().batchId
                        listState.requestScrollToItem(0)
                    }
                })
        }

        @Composable private fun EmptyHint() {
            val preferences = remember { app.getSharedPreferences(DragShareSettings.PREFS_NAME, Context.MODE_PRIVATE) }
            var enabled by remember { mutableStateOf(DragShareSettings.readLocal(app).stashIslandEnabled) }
            DisposableEffect(preferences) {
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == DragShareSettings.KEY_STASH_ISLAND) enabled = DragShareSettings.readLocal(app).stashIslandEnabled
                }
                preferences.registerOnSharedPreferenceChangeListener(listener)
                onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(MiuixIcons.Symbol.Document.toImageVector(), contentDescription = null,
                    modifier = Modifier.size(28.dp), tint = MiuixTheme.colorScheme.primary.copy(alpha = .55f))
                Text(if (enabled) "拖到顶部或分享存入" else "从分享菜单存入", fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }

        @Composable private fun Content() {
            val dark = DragShareSettings.readLocal(app).isDarkThemeInComposition()
            val content = tray
            val selected = selectedEntries()
            val visibleSelection = content.visibleSelection(selectedIds)
            val detail = preview != null || confirmDelete
            AppTheme(themeMode = if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light,
                useOs4Ui = false, cardGlass = false, dynamicBackground = false) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val width = maxWidth
                    val gap = if (width >= 208.dp) 8.dp else 4.dp
                    Column(
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (draggingContent) 0f else 1f }
                            .clip(RoundedCornerShape(24.dp))
                            .background(MiuixTheme.colorScheme.surface.copy(alpha = .94f))
                            .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(
                                alpha = if (dark) .28f else .16f), RoundedCornerShape(24.dp))
                            .padding(gap),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (detail || (openedBatchId != null && !selectionMode)) {
                                OverlayIconAction(MiuixIcons.Symbol.Back.toImageVector(),
                                    MiuixTheme.colorScheme.onSurfaceVariantActions, onClick = ::back,
                                    contentDescription = "返回", touchSize = 48.dp)
                            } else {
                                TrayAction(if (selectionMode) "完成" else "多选",
                                    enabled = !updating && (selectionMode || content.ids.isNotEmpty())) {
                                    if (selectionMode) cancelSelection() else selectionMode = true
                                }
                            }
                            Box(Modifier.weight(1f)) { PanelTitle() }
                            if (!detail && openedBatchId != null && !selectionMode) {
                                TrayAction("多选", enabled = !updating && content.ids.isNotEmpty()) {
                                    selectionMode = true
                                }
                            }
                            OverlayIconAction(StashCollapseIcon, MiuixTheme.colorScheme.onSurfaceVariantActions,
                                onClick = ::collapse, contentDescription = "收起中转站", touchSize = 48.dp)
                        }
                        if (!detail) TrayFilters(filter, enabled = !updating, onChange = ::changeFilter)
                        message?.let { error ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
                            ) {
                                Text(error, Modifier.padding(horizontal = 8.dp, vertical = 5.dp), fontSize = 11.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }
                        val image = preview
                        when {
                            confirmDelete -> Card(
                                Modifier.weight(1f).fillMaxWidth(),
                                insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
                            ) {
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                                    val scopeLabel = when {
                                        visibleSelection.size == entries.size -> "全部"
                                        filter != TrayFilter.All -> "所选${filter.label}"
                                        else -> "所选"
                                    }
                                    Text("移除$scopeLabel ${visibleSelection.size} 项？", fontSize = 15.sp,
                                        color = MiuixTheme.colorScheme.onSurface)
                                    Text("从中转站移除后无法恢复", fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                        TrayAction("取消") { confirmDelete = false }
                                        TrayAction("移除", enabled = !loading && visibleSelection.isNotEmpty(),
                                            destructive = true, onClick = ::deleteSelected)
                                    }
                                }
                            }
                            image != null -> Card(
                                Modifier.weight(1f).fillMaxWidth(),
                                insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
                            ) {
                                Column(Modifier.fillMaxSize().padding(4.dp)) {
                                    StashDraggableContent(if (selectionMode && image.id in selectedIds) selected else listOf(image),
                                        Modifier.fillMaxWidth().weight(1f), enabled = !updating,
                                        startDrag = ::startContentDrag, onClick = {}) {
                                        StashImage(image, 1200, Modifier.fillMaxSize(), ContentScale.Fit)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                        TrayAction("识别文字") { recognizePreview(image) }
                                    }
                                }
                            }
                            content.ids.isEmpty() -> Card(
                                Modifier.weight(1f).fillMaxWidth(),
                                insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
                            ) {
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (loading) CircularProgressIndicator()
                                    Text(when {
                                        loading -> "正在读取中转站"
                                        entries.isEmpty() -> "中转站为空"
                                        else -> "暂无${filter.label}"
                                    }, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                                    if (!loading) {
                                        if (entries.isEmpty()) EmptyHint()
                                        else TrayAction("查看全部") { changeFilter(TrayFilter.All) }
                                    }
                                }
                            }
                            else -> LazyColumn(Modifier.weight(1f), state = listState,
                                verticalArrangement = Arrangement.spacedBy(gap)) {
                                items(content.rows, key = {
                                    if (openedBatchId == null) it.first().batchId else it.first().id
                                }) { ShelfBatch(it, selected) }
                            }
                        }
                        if (updating) {
                            Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center) {
                                CircularProgressIndicator()
                                Text("正在处理", Modifier.padding(start = 8.dp), fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        } else {
                            AnimatedVisibility(visible = selectionMode && !detail) {
                                val actionsEnabled = !updating && !detail
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly) {
                                    val allSelected = content.ids.isNotEmpty() && selectedIds.containsAll(content.ids)
                                    TrayAction(if (allSelected) "取消全选" else "全选",
                                        enabled = actionsEnabled && content.ids.isNotEmpty()) {
                                        selectedIds = content.toggleAll(selectedIds)
                                    }
                                    if (selected.isNotEmpty()) {
                                        if (canGroupStashEntries(selected)) TrayAction("分组",
                                            enabled = actionsEnabled && !loading) {
                                            regroup(selected, false)
                                        }
                                        if (canUngroupSelection()) TrayAction("拆开",
                                            enabled = actionsEnabled && !loading) {
                                            regroup(selected, true)
                                        }
                                        TrayAction("移除", enabled = actionsEnabled && visibleSelection.isNotEmpty(),
                                            destructive = true) {
                                            confirmDelete = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val StashCollapseIcon = ImageVector.Builder(
    name = "CollapseShelf", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).apply {
    path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
        moveTo(6f, 9f)
        lineTo(12f, 15f)
        lineTo(18f, 9f)
    }
}.build()
