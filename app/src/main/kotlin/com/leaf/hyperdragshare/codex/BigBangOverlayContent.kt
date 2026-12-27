package com.leaf.hyperdragshare.codex

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.compositeOver
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.icon.symbol.Cut
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Merge
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.overlay.OverlayDialog

internal fun selectionToolbarVisibleAfterGesture(
    currentVisible: Boolean,
    hasSelection: Boolean,
    gestureActive: Boolean,
): Boolean = if (gestureActive) currentVisible else hasSelection

private fun contrastRatio(first: Color, second: Color): Float {
    val a = first.luminance() + 0.05f
    val b = second.luminance() + 0.05f
    return maxOf(a, b) / minOf(a, b)
}

internal fun chipSelectionColor(primary: Color, surface: Color, surfaceContrast: Float = 3f): Color {
    val lightSurface = surface.luminance() > 0.18f
    val edge = if (lightSurface) Color.Black else Color.White
    val foreground = if (lightSurface) Color.White else Color.Black
    val opaque = primary.copy(alpha = 1f)
    // Keep the accent as close to its theme color as both contrast targets allow.
    for (step in 0..10) {
        val fill = edge.copy(alpha = step / 10f).compositeOver(opaque)
        if (contrastRatio(fill, foreground) >= 4.5f && contrastRatio(fill, surface) >= surfaceContrast) return fill
    }
    return edge
}

internal fun toolbarSlotCount(width: Int, minimum: Int, target: Int): Int {
    val slot = maxOf(minimum, target)
    return when {
        width / 5 >= slot -> 5
        width / 4 >= slot -> 4
        else -> 3
    }
}

internal fun naturalPanelHeight(body: Int, header: Int, footer: Int, spacing: Int, limit: Int) =
    minOf(body + header + footer + spacing, limit)

internal fun bigBangHeaderCount(total: Int, selected: Int, hasSelection: Boolean): String =
    if (hasSelection) "已选 $selected / $total" else "$total 字"

// Each side of the inline header needs two 48 dp buttons plus their gap.
internal fun bigBangHeaderNeedsStack(panelWidth: Dp, horizontalInsets: Dp, fontScale: Float): Boolean {
    val columnWidth = (panelWidth - horizontalInsets - 28.dp) / 3
    return columnWidth < maxOf(104.dp, (80f * fontScale).dp)
}

internal enum class BigBangMoreAction {
    Dictionary,
    Direct,
    Split,
    Merge,
    Share,
    Translate,
    UndoEdit,
    TextSize,
    PanelHeight,
    PanelOpacity,
    PanelAdjustment,
}

@Composable
internal fun BigBangOverlayContent(
    contentView: View,
    touchX: Int,
    touchY: Int,
    textSizeSp: Float,
    panelHeightFraction: Float,
    panelOpacity: Float,
    panelAdjustmentEnabled: Boolean,
    panelOffsetXdp: Float,
    panelOffsetYdp: Float,
    onLegacyThemeChanged: (Int, Int, Int, Int, Int, Int) -> Unit,
    onDismissRequesterChanged: ((() -> Unit)?) -> Unit,
    onDismissFinished: () -> Unit,
    onCollapseFinished: () -> Unit,
    originalText: () -> String,
    onEditText: (String) -> Unit,
    canUndoEdit: Boolean,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onSearch: () -> Unit,
    onStash: () -> Unit,
    directAction: DirectEntityDestination?,
    onOpenDirect: (DirectEntityDestination) -> Unit,
    copying: Boolean,
    stashing: Boolean,
    canSplit: Boolean,
    canMerge: Boolean,
    inlineEdit: BigBangMoreAction?,
    selectionChanging: Boolean,
    totalCharacterCount: Int,
    selectedCharacterCount: Int,
    hasTextSelection: Boolean,
    dragPreviewEnabled: Boolean,
    selectedDragText: String,
    onDragSelectedText: (String) -> Boolean,
    selectionToolbarVisible: Boolean,
    allTextSelected: Boolean,
    isSegmenting: Boolean,
    isRecognizing: Boolean,
    copyFeedback: String?,
    onMoreAction: (BigBangMoreAction) -> Unit,
    onPanelPositionChanged: (Float, Float) -> Unit,
    onDismissDirect: () -> Unit = {},
    directVisible: Boolean = false,
    directContent: @Composable () -> Unit = {},
    segmentationMode: BigBangSegmentationMode = BigBangSegmentationMode.Word,
    onSegmentationModeChanged: (BigBangSegmentationMode) -> Unit = {},
    smartHint: SmartTextHint? = null,
    onCopySmartHint: (String) -> Unit = {},
    showSegmentationModeSwitch: Boolean = true,
) {
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val maximumMetrics = rememberOverlayPanelMetrics(panelHeightFraction = panelHeightFraction)
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val words = remember(contentView) { contentView.findViewById<View>(R.id.boom_content) }
    val table = remember(contentView) { contentView.findViewById<View>(R.id.boom_table) }
    val scroller = remember(contentView) { contentView.findViewById<View>(R.id.boom_scroller) }
    fun naturalBodyHeight() = (words.height - words.paddingBottom).coerceAtLeast(0) +
        table.paddingTop + table.paddingBottom +
        scroller.paddingTop + scroller.paddingBottom
    var bodyHeightPx by remember(contentView) { mutableIntStateOf(naturalBodyHeight()) }
    DisposableEffect(contentView) {
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            bodyHeightPx = naturalBodyHeight()
        }
        words.addOnLayoutChangeListener(listener)
        onDispose { words.removeOnLayoutChangeListener(listener) }
    }
    val actionReady = !isSegmenting && !selectionChanging && totalCharacterCount > 0
    val showDragHandle = dragPreviewEnabled || selectionToolbarVisible
    var headerPx by remember { mutableIntStateOf(0) }
    var footerPx by remember { mutableIntStateOf(0) }
    val feedback = if (isSegmenting) "正在分词…" else copyFeedback
    val measurer = rememberTextMeasurer()
    var dragOffsetXdp by remember(panelOffsetXdp) { mutableFloatStateOf(panelOffsetXdp) }
    var dragOffsetYdp by remember(panelOffsetYdp) { mutableFloatStateOf(panelOffsetYdp) }
    val panelBackground = MiuixTheme.colorScheme.background
    val panelBorder = MiuixTheme.colorScheme.onSurfaceVariantActions.copy(alpha = 0.22f * panelOpacity)
    val topBarColor = MiuixTheme.colorScheme.surfaceContainer
    val bottomBarColor = MiuixTheme.colorScheme.surfaceContainer
    val legacyBackgroundColor = MiuixTheme.colorScheme.background.copy(alpha = panelOpacity).toArgb()
    val legacyTextColor = MiuixTheme.colorScheme.onSurface.toArgb()
    val legacySurfaceColor = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 1f).toArgb()
    val primary = MiuixTheme.colorScheme.primary
    val legacyUrlColor = remember(primary, legacySurfaceColor) {
        chipSelectionColor(primary, Color(legacySurfaceColor), surfaceContrast = 4.5f).toArgb()
    }
    val legacySelectionColor = remember(primary, legacySurfaceColor) {
        chipSelectionColor(primary, Color(legacySurfaceColor)).toArgb()
    }
    val selectionRegionTint = remember(primary) {
        android.content.res.ColorStateList.valueOf(primary.copy(alpha = 0.16f).toArgb())
    }
    val legacyActionColor = MiuixTheme.colorScheme.onSurfaceVariantActions.toArgb()
    val scrimColor = Color.Black.copy(alpha = if (dark) 0.62f else 0.48f)
    val shadowColor = Color.Black.copy(alpha = 0.5f)
    val panelShape = RoundedCornerShape(maximumMetrics.cornerRadius)
    var panelVisible by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    var textDragStarted by remember { mutableStateOf(false) }
    val hapticFeedback = LocalHapticFeedback.current
    var showActions by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var editorText by remember { mutableStateOf("") }
    val editorFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var dismissing by remember { mutableStateOf(false) }
    var collapsing by remember { mutableStateOf(false) }
    var panelBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val enterProgress by animateFloatAsState(
        targetValue = if (panelVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "bigbang_panel_enter",
        finishedListener = {
            if (dismissing && it == 0f) {
                if (collapsing) onCollapseFinished() else onDismissFinished()
            }
        },
    )
    val scrimProgress by animateFloatAsState(
        targetValue = if (panelVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "bigbang_scrim_enter",
    )
    val transformOrigin = remember(panelBounds, touchX, touchY) {
        val bounds = panelBounds
        if (bounds == null || touchX < 0 || touchY < 0) {
            TransformOrigin.Center
        } else {
            TransformOrigin(
                pivotFractionX = ((touchX - bounds.left) / bounds.width).coerceIn(0f, 1f),
                pivotFractionY = ((touchY - bounds.top) / bounds.height).coerceIn(0f, 1f),
            )
        }
    }
    val closePanel: () -> Unit = {
        if (!dismissing) {
            dismissing = true
            panelVisible = false
        }
    }
    val requestDismiss: () -> Unit = {
        when {
            showEditor -> {
                focusManager.clearFocus()
                keyboard?.hide()
                showEditor = false
            }
            directVisible -> onDismissDirect()
            showAppearance -> showAppearance = false
            showActions -> showActions = false
            !dismissing -> { collapsing = true; closePanel() }
        }
    }

    DisposableEffect(requestDismiss) {
        onDismissRequesterChanged(requestDismiss)
        onDispose { onDismissRequesterChanged(null) }
    }
    LaunchedEffect(Unit) { panelVisible = true }
    DisposableEffect(legacyBackgroundColor, legacyTextColor, legacyUrlColor,
        legacySurfaceColor, legacySelectionColor, legacyActionColor) {
        onLegacyThemeChanged(
            legacyBackgroundColor,
            legacyTextColor,
            legacyUrlColor,
            legacySurfaceColor,
            legacySelectionColor,
            legacyActionColor,
        )
        onDispose { }
    }
    DisposableEffect(contentView, selectionRegionTint) {
        contentView.findViewById<View>(R.id.boom_selection_region)?.backgroundTintList = selectionRegionTint
        onDispose { }
    }

    BackHandler(onBack = requestDismiss)
    ApplyOverlaySystemBars(
        statusBarColor = if (maximumMetrics.fullScreen) topBarColor else Color.Transparent,
        navigationBarColor = if (maximumMetrics.fullScreen) bottomBarColor else Color.Transparent,
        darkIcons = !dark,
    )
    val safeInsets = WindowInsets.safeDrawing.union(WindowInsets.mandatorySystemGestures)
    val floatingInsets = if (maximumMetrics.fullScreen) Modifier else Modifier.windowInsetsPadding(safeInsets)
    OverlayScene(
        scrimColor = scrimColor,
        scrimOpacity = { scrimProgress },
        onDismiss = requestDismiss,
    ) {
      BoxWithConstraints(Modifier.fillMaxSize().then(floatingInsets)) {
        val availableWidth = maxWidth
        val availableHeight = maxHeight
        val sideMargin = if (maximumMetrics.fullScreen) 0.dp else 12.dp
        val panelWidth = (availableWidth - sideMargin * 2).coerceAtLeast(0.dp)
        val usableWidth = panelWidth - maximumMetrics.leftSystemInset - maximumMetrics.rightSystemInset
        val usableHeight = availableHeight - maximumMetrics.topSystemInset - maximumMetrics.bottomSystemInset
        val compactHeight = usableHeight < 300.dp
        val counterStyle = TextStyle(fontSize = 11.sp, fontFeatureSettings = "tnum")
        val countWidth = measurer.measure("已选 $totalCharacterCount / $totalCharacterCount", counterStyle).size.width
        val stackedTitle = bigBangHeaderNeedsStack(usableWidth, 0.dp, configuration.fontScale) ||
            with(LocalDensity.current) { countWidth > ((usableWidth - 28.dp) / 3).roundToPx() }
        val panelHeight = with(LocalDensity.current) {
            val limit = minOf(availableHeight, maximumMetrics.height).roundToPx()
            if (maximumMetrics.fullScreen) availableHeight
            else if (headerPx == 0 || footerPx == 0 || bodyHeightPx == 0) limit.toDp()
            else naturalPanelHeight(bodyHeightPx, headerPx, footerPx, 8.dp.roundToPx(), limit).toDp()
        }
        val placedMetrics = maximumMetrics.copy(width = panelWidth, height = panelHeight, offsetY = 0.dp)
        val labelStyle = TextStyle(fontSize = 11.sp)
        val rowWidth = usableWidth - 16.dp
        val slots = with(LocalDensity.current) {
            val padding = 12.dp.roundToPx()
            val minimum = maxOf(48.dp.roundToPx(), measurer.measure("搜索", labelStyle).size.width + padding)
            val target = maxOf(measurer.measure("打开链接", labelStyle).size.width,
                measurer.measure("写邮件", labelStyle).size.width,
                measurer.measure(directAction?.label ?: "词典", labelStyle).size.width) + padding
            toolbarSlotCount(rowWidth.roundToPx(), minimum, target)
        }
        DisposableEffect(scroller, compactHeight, density) {
            val top = scroller.paddingTop
            val bottom = scroller.paddingBottom
            if (compactHeight) scroller.setPadding(scroller.paddingLeft,
                (8 * density).toInt(), scroller.paddingRight, (8 * density).toInt())
            bodyHeightPx = naturalBodyHeight()
            onDispose {
                if (compactHeight) scroller.setPadding(scroller.paddingLeft, top,
                    scroller.paddingRight, bottom)
            }
        }
        val maxOffsetX = ((availableWidth - placedMetrics.width) / 2 - sideMargin).coerceAtLeast(0.dp)
        val maxOffsetY = ((availableHeight - placedMetrics.height) / 2).coerceAtLeast(0.dp)
        val placedOffsetX = dragOffsetXdp.dp.coerceIn(-maxOffsetX, maxOffsetX)
        val placedOffsetY = dragOffsetYdp.dp.coerceIn(-maxOffsetY, maxOffsetY)
        FloatingPanel(
            width = placedMetrics.width,
            height = placedMetrics.height,
            fillMax = placedMetrics.fullScreen,
            modifier = overlayPanelPlacement(placedMetrics, placedOffsetX, placedOffsetY)
                .onGloballyPositioned { coordinates -> panelBounds = coordinates.boundsInWindow() }
                .graphicsLayer {
                    alpha = enterProgress
                    scaleX = 0.84f + (0.16f * enterProgress)
                    scaleY = scaleX
                    this.transformOrigin = transformOrigin
                },
            shape = panelShape,
            backgroundColor = panelBackground.copy(alpha = panelOpacity),
            borderColor = panelBorder,
            shadowColor = if (maximumMetrics.multiWindow) null else shadowColor,
        ) {
            OverlayPanelScaffold(
                modifier = Modifier.windowInsetsPadding(if (maximumMetrics.fullScreen) safeInsets else WindowInsets(0)),
                minimumHeight = with(LocalDensity.current) { (headerPx + footerPx).toDp() + 56.dp },
                topBar = {
                    Column(Modifier.onSizeChanged { headerPx = it.height }) {
                        OverlayHeaderBar(
                            backgroundColor = topBarColor.copy(alpha = panelOpacity),
                            modifier = Modifier.pointerInput(panelAdjustmentEnabled, density, maxOffsetX, maxOffsetY) {
                                if (!panelAdjustmentEnabled) return@pointerInput
                                detectDragGestures(
                                    onDragEnd = { onPanelPositionChanged(dragOffsetXdp, dragOffsetYdp) },
                                ) { change, dragAmount ->
                                    change.consume()
                                    dragOffsetXdp = (dragOffsetXdp + dragAmount.x / density)
                                        .coerceIn(-maxOffsetX.value, maxOffsetX.value)
                                    dragOffsetYdp = (dragOffsetYdp + dragAmount.y / density)
                                        .coerceIn(-maxOffsetY.value, maxOffsetY.value)
                                }
                            },
                            stackedTitle = false,
                            leading = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BigBangIconAction(
                                        icon = MiuixIcons.Symbol.Edit.toImageVector(),
                                        label = "编辑原文",
                                        enabled = actionReady,
                                        onClick = { editorText = originalText(); showEditor = true },
                                    )
                                    BigBangIconAction(
                                        icon = MiuixIcons.Symbol.Tasks.toImageVector(),
                                        label = if (allTextSelected) "取消全选" else "全选",
                                        enabled = actionReady,
                                        onClick = onSelectAll,
                                        toggled = allTextSelected,
                                    )
                                }
                            },
                            center = {
                                Text(
                                    text = bigBangHeaderCount(
                                        totalCharacterCount, selectedCharacterCount, hasTextSelection,
                                    ),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = counterStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BigBangIconAction(
                                        icon = MiuixIcons.Symbol.Undo.toImageVector(),
                                        label = "撤销上次拆分、合并或编辑",
                                        enabled = actionReady && canUndoEdit,
                                        onClick = { onMoreAction(BigBangMoreAction.UndoEdit) },
                                    )
                                    BigBangIconAction(
                                        icon = MiuixIcons.Symbol.Tune.toImageVector(),
                                        label = "窗口外观",
                                        enabled = !isSegmenting,
                                        onClick = { showAppearance = true },
                                    )
                                }
                            },
                        )
                        AnimatedVisibility(
                            visible = !isRecognizing && totalCharacterCount > 0 && showSegmentationModeSwitch,
                            enter = androidx.compose.animation.fadeIn(spring()) + androidx.compose.animation.expandVertically(spring()),
                            exit = androidx.compose.animation.fadeOut(spring()) + androidx.compose.animation.shrinkVertically(spring()),
                        ) {
                            SegmentationModeSwitch(
                                mode = segmentationMode,
                                enabled = !isSegmenting && !dismissing && !selectionChanging,
                                onModeChanged = onSegmentationModeChanged,
                            )
                        }
                        if (feedback != null) {
                            Text(feedback, Modifier.fillMaxWidth().heightIn(max = 64.dp)
                                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                                color = MiuixTheme.colorScheme.onSurface, fontSize = 13.sp)
                        }
                    }
                },
                bottomBar = {
                    Column(
                        modifier = Modifier.fillMaxWidth().onSizeChanged { footerPx = it.height }
                            .background(bottomBarColor.copy(alpha = panelOpacity))
                            .padding(horizontal = 8.dp, vertical = if (compactHeight) 0.dp else 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val lastSmartHint = remember { mutableStateOf<SmartTextHint?>(null) }
                        if (smartHint != null) lastSmartHint.value = smartHint
                        AnimatedVisibility(
                            visible = smartHint != null && !isRecognizing && !isSegmenting,
                            enter = androidx.compose.animation.fadeIn(spring()) + androidx.compose.animation.expandVertically(spring()),
                            exit = androidx.compose.animation.fadeOut(spring()) + androidx.compose.animation.shrinkVertically(spring()),
                        ) {
                            lastSmartHint.value?.let { hint ->
                                val shape = RoundedCornerShape(10.dp)
                                val hintEnabled = smartHint != null && !dismissing && !selectionChanging && !copying
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 40.dp)
                                        .clip(shape)
                                        .background(panelBackground.copy(alpha = panelOpacity), shape)
                                        .border(0.5.dp, panelBorder, shape)
                                        .clickable(enabled = hintEnabled, role = Role.Button) {
                                            onCopySmartHint(hint.copyValue)
                                        }
                                        .semantics { contentDescription = "复制" + hint.badge + "：" + hint.copyValue }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(hint.badge, color = MiuixTheme.colorScheme.primary,
                                        modifier = Modifier.background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                                        fontSize = 12.sp, maxLines = 1)
                                    Text(hint.displayValue, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        color = MiuixTheme.colorScheme.onSurface, fontSize = 13.sp)
                                    Icon(MiuixIcons.Symbol.Copy.toImageVector(), contentDescription = null,
                                        tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (showDragHandle) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .background(MiuixTheme.colorScheme.surfaceContainer,
                                        RoundedCornerShape(10.dp))
                                    .graphicsLayer {
                                        val lift = if (textDragStarted) 3.dp.toPx() else 0f
                                        translationY = -lift
                                        scaleX = if (textDragStarted) 1.025f else 1f
                                        scaleY = if (textDragStarted) 1.025f else 1f
                                        shadowElevation = lift
                                    }
                                    .then(if (hasTextSelection && !selectionChanging) Modifier.pointerInput(
                                        selectedDragText, hasTextSelection) {
                                        detectDragGestures(
                                            onDragStart = {
                                                if (selectedDragText.isNotBlank()) {
                                                textDragStarted = onDragSelectedText(selectedDragText)
                                                if (textDragStarted) hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.LongPress)
                                                }
                                            },
                                            onDragEnd = { textDragStarted = false },
                                            onDragCancel = { textDragStarted = false },
                                            onDrag = { change, _ -> change.consume() },
                                        )
                                    } else Modifier)
                                    .semantics {
                                        contentDescription = if (hasTextSelection) {
                                            "按住并移动以拖出所选文字"
                                        } else "先选择词语后拖出"
                                    }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (hasTextSelection) {
                                    Spacer(Modifier.size(4.dp, 18.dp).background(
                                        MiuixTheme.colorScheme.onSurfaceVariantSummary, RoundedCornerShape(2.dp)))
                                    Spacer(Modifier.size(8.dp))
                                }
                                Text(
                                    text = if (hasTextSelection) selectedDragText else "先选择词语后拖出",
                                    modifier = Modifier.weight(1f),
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (hasTextSelection) {
                                    Text(
                                        text = "按住拖动",
                                        color = MiuixTheme.colorScheme.primary,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                        val coreWidth = if (slots == 3) rowWidth / 3 else maxOf(48.dp, rowWidth / 5)
                        val target = if (hasTextSelection) "选中内容" else "全文"
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            BigBangToolbarAction(Modifier.width(coreWidth), MiuixIcons.Symbol.Copy.toImageVector(), "复制",
                                if (copying) "正在复制" else "复制$target", onCopy, actionReady && !copying, primary = true)
                            BigBangToolbarAction(Modifier.width(coreWidth), MiuixIcons.Symbol.Search.toImageVector(), "搜索",
                                "搜索$target", onSearch, actionReady)
                            if (slots >= 4 && directAction == null) {
                                BigBangToolbarAction(Modifier.weight(1f), DictionaryIcon, "词典",
                                    "用词典查询$target", { onMoreAction(BigBangMoreAction.Dictionary) }, actionReady)
                            } else if (slots >= 4 && directAction != null) {
                                BigBangToolbarAction(Modifier.weight(1f), directAction.icon, directAction.label,
                                    directAction.label, { onOpenDirect(directAction) }, actionReady)
                            }
                            if (slots == 5 && inlineEdit != null) {
                                val split = inlineEdit == BigBangMoreAction.Split
                                BigBangToolbarAction(Modifier.weight(1f),
                                    if (split) MiuixIcons.Symbol.Cut.toImageVector() else MiuixIcons.Symbol.Merge.toImageVector(),
                                    if (split) "拆分" else "合并", if (split) "拆分选中词语" else "合并选中词语",
                                    { onMoreAction(inlineEdit) }, actionReady)
                            }
                            BigBangToolbarAction(Modifier.width(coreWidth), MiuixIcons.Symbol.More.toImageVector(), "更多",
                                "更多操作", { showActions = true }, actionReady)
                        }
                    }
                },
            ) { bodyModifier ->
                Column(modifier = bodyModifier.fillMaxSize()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    if (isRecognizing) {
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("正在识别文字…", color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp)
                        }
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp),
                            factory = { contentView },
                        )
                    }
                }
            }
        }
      }
    }

    OverlayDialog(
        show = directVisible,
        title = "直达",
        onDismissRequest = onDismissDirect,
    ) {
        directContent()
    }

    OverlayDialog(
        show = showEditor,
        title = stringResource(R.string.bigbang_action_edit),
        onDismissRequest = {
            focusManager.clearFocus()
            keyboard?.hide()
            showEditor = false
        },
    ) {
        Column(
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicTextField(
                value = editorText,
                onValueChange = { editorText = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(editorFocus)
                    .heightIn(min = 100.dp, max = 240.dp)
                    .background(MiuixTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                textStyle = TextStyle(color = MiuixTheme.colorScheme.onSurface, fontSize = 16.sp),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            )
            LaunchedEffect(Unit) {
                editorFocus.requestFocus()
                keyboard?.show()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = stringResource(android.R.string.cancel),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        showEditor = false
                    },
                )
                TextButton(
                    text = stringResource(R.string.bigbang_edit_apply),
                    modifier = Modifier.weight(1f),
                    enabled = editorText.isNotBlank() && editorText != originalText(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        showEditor = false
                        onEditText(editorText)
                    },
                )
            }
        }
    }

    OverlayDialog(
        show = showAppearance,
        title = "窗口外观",
        onDismissRequest = { showAppearance = false },
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = (configuration.screenHeightDp * 0.55f).dp)
                .verticalScroll(rememberScrollState()),
        ) {
            val ready = !isSegmenting && totalCharacterCount > 0
            Card {
                Column {
                    BigBangMoreRow(
                        icon = MiuixIcons.Symbol.Tune.toImageVector(),
                        title = stringResource(R.string.bigbang_more_text_size, textSizeSp),
                        enabled = ready,
                        onClick = { onMoreAction(BigBangMoreAction.TextSize) },
                    )
                    BigBangMoreRow(
                        icon = MiuixIcons.Symbol.Tune.toImageVector(),
                        title = stringResource(
                            R.string.bigbang_more_panel_height,
                            (panelHeightFraction * 100).toInt(),
                        ),
                        enabled = ready,
                        onClick = { onMoreAction(BigBangMoreAction.PanelHeight) },
                    )
                    BigBangMoreRow(
                        icon = MiuixIcons.Symbol.Tune.toImageVector(),
                        title = stringResource(
                            R.string.bigbang_more_panel_opacity,
                            (panelOpacity * 100).toInt(),
                        ),
                        enabled = ready,
                        onClick = { onMoreAction(BigBangMoreAction.PanelOpacity) },
                    )
                    BigBangMoreRow(
                        icon = MiuixIcons.Symbol.Tune.toImageVector(),
                        title = stringResource(
                            if (panelAdjustmentEnabled) R.string.bigbang_more_panel_adjustment_on
                            else R.string.bigbang_more_panel_adjustment_off,
                        ),
                        enabled = ready,
                        onClick = { onMoreAction(BigBangMoreAction.PanelAdjustment) },
                    )
                }
            }
        }
    }

    OverlayDialog(
        show = showActions,
        title = "更多操作",
        onDismissRequest = { showActions = false },
    ) {
        fun runAction(action: BigBangMoreAction) {
            showActions = false
            onMoreAction(action)
        }
        Column(
            modifier = Modifier
                .heightIn(max = (configuration.screenHeightDp * 0.55f).dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Card {
                Column {
                    BigBangMoreRow(MiuixIcons.Symbol.Translate.toImageVector(), "翻译", actionReady) { runAction(BigBangMoreAction.Translate) }
                    BigBangMoreRow(MiuixIcons.Symbol.Share.toImageVector(), "分享", actionReady) { runAction(BigBangMoreAction.Share) }
                    BigBangMoreRow(MiuixIcons.Symbol.Folder.toImageVector(),
                        if (stashing) "正在加入中转站" else "加入中转站", actionReady && !stashing) {
                        showActions = false
                        onStash()
                    }
                    BigBangMoreRow(DictionaryIcon, "查词", actionReady) { runAction(BigBangMoreAction.Dictionary) }
                    if (directAction != null) {
                        BigBangMoreRow(directAction.icon, directAction.label, actionReady) {
                            showActions = false
                            onOpenDirect(directAction)
                        }
                    } else {
                        BigBangMoreRow(MiuixIcons.Symbol.Link.toImageVector(), "识别链接、邮箱和电话", actionReady) {
                            runAction(BigBangMoreAction.Direct)
                        }
                    }
                    if (hasTextSelection) {
                        BigBangMoreRow(MiuixIcons.Symbol.Cut.toImageVector(), "拆分选中词语", canSplit) { runAction(BigBangMoreAction.Split) }
                        BigBangMoreRow(MiuixIcons.Symbol.Merge.toImageVector(), "合并选中词语", canMerge) { runAction(BigBangMoreAction.Merge) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentationModeSwitch(
    mode: BigBangSegmentationMode,
    enabled: Boolean,
    onModeChanged: (BigBangSegmentationMode) -> Unit,
) {
    val fontScale = LocalConfiguration.current.fontScale
    val pillShape = RoundedCornerShape(50)
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        val segmentWidth = maxOf(136.dp, (124f * fontScale).dp).coerceAtMost((maxWidth - 24.dp).coerceAtLeast(112.dp))
        val optionWidth = segmentWidth / 2
        val slide = animateDpAsState(
            targetValue = if (mode == BigBangSegmentationMode.Sentence) optionWidth else 0.dp,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 520f),
            label = "segmentation_mode_slide",
        )
        Box(Modifier.width(segmentWidth)
            .clip(pillShape)
            .background(MiuixTheme.colorScheme.surfaceContainer, pillShape)
            .semantics { selectableGroup() }) {
            Box(Modifier.matchParentSize()) {
                Box(Modifier.offset { IntOffset(slide.value.roundToPx(), 0) }
                    .width(optionWidth).fillMaxHeight()
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f), pillShape))
            }
            Row(Modifier.fillMaxWidth()) {
                listOf(BigBangSegmentationMode.Word to "按词", BigBangSegmentationMode.Sentence to "按句").forEach { (item, label) ->
                    val tint by animateColorAsState(
                        if (mode == item) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        spring(0.9f),
                    )
                    Box(Modifier.weight(1f).heightIn(min = 36.dp)
                        .clip(pillShape)
                        .selectable(selected = mode == item, enabled = enabled, role = Role.Tab,
                            onClick = { onModeChanged(item) })
                        .semantics { contentDescription = label }
                        .padding(horizontal = 8.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(label, fontSize = 12.sp, maxLines = 1, color = tint)
                    }
                }
            }
        }
    }
}

@Composable
private fun BigBangToolbarAction(
    modifier: Modifier,
    icon: ImageVector,
    shortLabel: String,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    primary: Boolean = false,
) {
    Box(modifier = modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        TooltipBox(text = label, enabled = enabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .background(
                        color = if (enabled && primary) {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.13f)
                        } else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button,
                        onClick = onClick)
                    .semantics { contentDescription = label },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = (if (primary) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurface)
                        .copy(alpha = if (enabled) 1f else 0.38f),
                )
                Text(
                    text = shortLabel,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MiuixTheme.colorScheme.onSurface
                        .copy(alpha = if (enabled) 1f else 0.38f),
                )
            }
        }
    }
}

@Composable
private fun BigBangMoreRow(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        enabled = enabled,
        startAction = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MiuixTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.38f),
            )
        },
        onClick = onClick,
    )
}

// Miuix 0.9.3 has no dictionary icon. An outlined book with an A distinguishes lookup from translation.
private val DictionaryIcon = ImageVector.Builder(
    name = "Dictionary", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).apply {
    path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
        moveTo(6f, 3f)
        lineTo(18f, 3f)
        quadTo(20f, 3f, 20f, 5f)
        lineTo(20f, 20.5f)
        lineTo(6f, 20.5f)
        quadTo(3.5f, 20.5f, 3.5f, 18f)
        lineTo(3.5f, 5.5f)
        quadTo(3.5f, 3f, 6f, 3f)
        close()
        moveTo(3.5f, 18f)
        quadTo(3.5f, 16f, 6f, 16f)
        lineTo(20f, 16f)
        moveTo(6.5f, 3f)
        lineTo(6.5f, 16f)
        moveTo(10f, 12.5f)
        lineTo(13f, 6.5f)
        lineTo(16f, 12.5f)
        moveTo(11f, 10.5f)
        lineTo(15f, 10.5f)
    }
}.build()

@Composable
private fun BigBangIconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    primary: Boolean = false,
    toggled: Boolean = false,
    modifier: Modifier = Modifier,
) {
    TooltipBox(text = label, enabled = enabled) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier
                .size(48.dp)
                .background(
                    color = if (enabled && (primary || toggled)) {
                        MiuixTheme.colorScheme.primary.copy(alpha = 0.13f)
                    } else Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
                ),
            minWidth = 48.dp,
            minHeight = 48.dp,
            cornerRadius = 12.dp,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(22.dp),
                tint = (if (primary || toggled) MiuixTheme.colorScheme.primary
                    else MiuixTheme.colorScheme.onSurface)
                    .copy(alpha = if (enabled) 1f else 0.38f),
            )
        }
    }
}

