package com.leaf.hyperdragshare.codex

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.basic.Scaffold
import java.io.IOException
import java.io.Serializable

/** A module-UID panel session shared by Activity and interactive overlay hosts. */
internal class BigBangPanelSession(private val context: Context, private val actions: Actions) {
    interface Actions {
        fun dismiss()
        fun collapse()
        fun searchDirect(text: String)
        fun search(text: String, type: Int)
        fun dragText(source: View, text: String): Boolean
        fun openExternal(intent: android.content.Intent)
    }
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private val callbackOwner = BigBangCallbackOwner()
    private var selectionSummaryToken: BigBangCallbackOwner.Token? = null
    private val clearCopyFeedback = Runnable {
        if (!closed) copyFeedback = null
    }
    private var selectionSummaryFrameScheduled = false
    private val selectionSummaryFrameCallback = Choreographer.FrameCallback {
        selectionSummaryFrameScheduled = false
        if (selectionSummaryToken?.let(callbackOwner::owns) == true) updateSelectionSummary()
    }
    private var boomChipPage: BoomChipPage? = null
    private lateinit var legacyContentView: View
    private var launchTouchX by mutableIntStateOf(-1)
    private var launchTouchY by mutableIntStateOf(-1)
    private var textSizeSp by mutableFloatStateOf(BigBangSettings.DEFAULT_TEXT_SIZE_SP)
    private var panelHeightFraction by mutableFloatStateOf(BigBangSettings.DEFAULT_PANEL_HEIGHT_FRACTION)
    private var panelOpacity by mutableFloatStateOf(BigBangSettings.DEFAULT_PANEL_OPACITY)
    private var panelAdjustmentEnabled by mutableStateOf(false)
    private var panelOffsetXdp by mutableFloatStateOf(0f)
    private var panelOffsetYdp by mutableFloatStateOf(0f)
    private var legacyBackgroundColor = AndroidColor.WHITE
    private var legacyTextColor = AndroidColor.DKGRAY
    private var legacyUrlColor = AndroidColor.BLUE
    private var legacySurfaceColor = AndroidColor.LTGRAY
    private var legacySelectionColor = 0x223F7CFF
    private var legacyActionColor = AndroidColor.DKGRAY
    private var animatedDismissRequester: (() -> Unit)? = null
    private val requests = LatestRequest()
    private var totalCharacterCount by mutableIntStateOf(0)
    private var currentOriginalText by mutableStateOf<String?>(null)
    private var selectedCharacterCount by mutableIntStateOf(0)
    private var hasTextSelection by mutableStateOf(false)
    private var dragPreviewEnabled by mutableStateOf(false)
    private var selectedDragText by mutableStateOf("")
    private var selectionToolbarVisible by mutableStateOf(false)
    private var isSegmenting by mutableStateOf(true)
    private var isRecognizing by mutableStateOf(false)
    private var copying by mutableStateOf(false)
    private var stashing by mutableStateOf(false)
    private var copyFeedback by mutableStateOf<String?>(null)
    private var undoEditState by mutableStateOf<Bundle?>(null)
    private var beforeText: String? = null
    private var afterText: String? = null
    private var actionText by mutableStateOf("")
    private var segmentationModeState by mutableStateOf(BigBangSegmentationMode.Word)
    private var appliedSegmentationMode = BigBangSegmentationMode.Word
    val segmentationMode: BigBangSegmentationMode
        get() = segmentationModeState
    val showSegmentationModeSwitch by derivedStateOf {
        segmentationMode == BigBangSegmentationMode.Sentence || SentenceSegmenter.hasMultipleSentences(currentOriginalText)
    }
    val smartHint by derivedStateOf { extractSmartTextHint(actionText) }
    private var selectionChanging by mutableStateOf(false)
    private var inlineEdit by mutableStateOf<BigBangMoreAction?>(null)
    val directAction by derivedStateOf { directTextDestination(actionText, wholeTextOnly = true) }
    private var directText by mutableStateOf<String?>(null)

    private fun updateSelectionSummary() {
        val page = boomChipPage ?: return
        val original = page.originalText
        if (currentOriginalText != original) {
            currentOriginalText = original
            totalCharacterCount = original?.codePointCount(0, original.length) ?: 0
        }
        val gestureActive = page.isSelectionGestureActive()
        val selected = page.hasSelection()
        selectionToolbarVisible = selectionToolbarVisibleAfterGesture(
            selectionToolbarVisible,
            selected,
            gestureActive,
        )
        hasTextSelection = selected
        selectedCharacterCount = page.selectedCharacterCount()
        if (gestureActive) return
        selectionChanging = false
        actionText = if (selected) page.selectedTextOrOriginal().orEmpty() else original.orEmpty()
        selectedDragText = if (selected) actionText else ""
        inlineEdit = if (!selected) null else {
            val ids = page.mBoomActionHandler.mSelectedId
            when {
                ids.size == 1 && page.mLayout.canSplitSelectedWords(ids) -> BigBangMoreAction.Split
                page.mLayout.canMergeAsOne(ids) -> BigBangMoreAction.Merge
                else -> null
            }
        }
    }

    private fun scheduleSelectionSummary() {
        if (boomChipPage?.isSelectionGestureActive() == true) selectionChanging = true
        if (closed || selectionSummaryFrameScheduled) return
        selectionSummaryFrameScheduled = true
        selectionSummaryToken = callbackOwner.token()
        Choreographer.getInstance().postFrameCallback(selectionSummaryFrameCallback)
    }


    init {
        legacyContentView = LayoutInflater.from(context).inflate(R.layout.boom_activity_layout, null, false)
        boomChipPage = BoomChipPage(context, legacyContentView, false, object : BoomChipPage.Actions {
            override fun dismiss() = requestAnimatedDismissFromLegacy()
            override fun copy(text: String) = copyText(text)
            override fun search(text: String, type: Int) = openSearch(text, type)
            override fun dragText(source: View, text: String) = actions.dragText(source, text)
        }).also { page ->
            page.setOnChipsChangedListener(::refreshLegacyTheme)
            page.setOnSelectionChangedListener(::scheduleSelectionSummary)
            page.setOnAdjacentRequestListener(object : BoomChipPage.OnAdjacentRequestListener {
                override fun peekAdjacentText(direction: String): String? =
                    if (direction == "before") beforeText else afterText
                override fun onAdjacentRequest(direction: String) = expandAdjacent(direction)
            })
        }
        textSizeSp = BigBangSettings.getTextSizeSp(context)
        panelHeightFraction = BigBangSettings.getPanelHeightFraction(context)
        panelOpacity = BigBangSettings.getPanelOpacity(context)
        panelAdjustmentEnabled = BigBangSettings.isPanelAdjustmentEnabled(context)
        panelOffsetXdp = BigBangSettings.getPanelOffsetXDp(context)
        panelOffsetYdp = BigBangSettings.getPanelOffsetYDp(context)
        boomChipPage?.setTextSizeSp(textSizeSp)

    }

    @Composable
    fun Content() {
        val dark = DragShareSettings.readLocal(context).isDarkThemeInComposition()

        MiuixTheme(
            controller = remember(dark) { ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light) },
        ) {
            Scaffold(containerColor = Color.Transparent) {
                BigBangOverlayContent(
                    contentView = legacyContentView,
                    touchX = launchTouchX,
                    touchY = launchTouchY,
                    textSizeSp = textSizeSp,
                    panelHeightFraction = panelHeightFraction,
                    panelOpacity = panelOpacity,
                    panelAdjustmentEnabled = panelAdjustmentEnabled,
                    panelOffsetXdp = panelOffsetXdp,
                    panelOffsetYdp = panelOffsetYdp,
                    onLegacyThemeChanged = ::updateLegacyTheme,
                    onDismissRequesterChanged = { animatedDismissRequester = it },
                    onDismissFinished = { actions.dismiss() },
                    onCollapseFinished = { actions.collapse() },
                    originalText = { boomChipPage?.originalText.orEmpty() },
                    onEditText = { text ->
                        if (text != boomChipPage?.originalText) {
                            directText = null
                            val previous = editSnapshot()
                            boomChipPage?.prepareForReinit()
                            segmentLocally(text, previous)
                        }
                    },
                    canUndoEdit = undoEditState != null,
                    onSelectAll = { selectAll() },
                    onCopy = { if (!selectionChanging) copyText(actionText) },
                    onSearch = { if (!selectionChanging) openSearch(actionText, BoomActionHandler.SEARCH_WEB) },
                    onStash = { if (!selectionChanging) stashText(actionText) },
                    directAction = directAction,
                    onOpenDirect = { destination ->
                        if (!selectionChanging && destination === directAction) actions.openExternal(destination.intent)
                    },
                    inlineEdit = inlineEdit,
                    selectionChanging = selectionChanging,
                    copying = copying,
                    stashing = stashing,
                    canSplit = hasTextSelection && boomChipPage?.let {
                        it.mLayout.canSplitSelectedWords(it.mBoomActionHandler.mSelectedId) } == true,
                    canMerge = hasTextSelection && boomChipPage?.let {
                        it.mLayout.canMergeSelectedWords(it.mBoomActionHandler.mSelectedId) } == true,
                    totalCharacterCount = totalCharacterCount,
                    selectedCharacterCount = selectedCharacterCount,
                    hasTextSelection = hasTextSelection,
                    dragPreviewEnabled = dragPreviewEnabled,
                    selectedDragText = selectedDragText,
                    onDragSelectedText = ::dragSelection,
                    selectionToolbarVisible = selectionToolbarVisible,
                    allTextSelected = boomChipPage?.mBoomActionHandler?.isAllSelected() == true,
                    isSegmenting = isSegmenting,
                    isRecognizing = isRecognizing,
                    copyFeedback = copyFeedback,
                    onMoreAction = ::handleMoreAction,
                    onPanelPositionChanged = ::savePanelPosition,
                    segmentationMode = segmentationMode,
                    showSegmentationModeSwitch = showSegmentationModeSwitch,
                    onSegmentationModeChanged = ::setSegmentationMode,
                    smartHint = smartHint,
                    onCopySmartHint = ::copyText,
                    onDismissDirect = { directText = null },
                    directVisible = directText != null,
                    directContent = {
                        directText?.let { text ->
                            CopyDirectSuggestions(context, text,
                                onOpenExternal = actions::openExternal,
                                onSearch = actions::searchDirect,
                                onDismiss = { directText = null },
                                onCopyText = ::copyText)
                        }
                    },
                    )
            }
        }

    }

    fun open(text: String, touchX: Int, touchY: Int, savedState: Bundle? = null,
        before: String? = null, after: String? = null, dragPreview: Boolean = false) {
        check(!closed) { "Create a new panel session after close" }
        isRecognizing = false
        val restoredMode = savedState?.getString(SAVED_SEGMENTATION_MODE)
            ?.let { runCatching { BigBangSegmentationMode.valueOf(it) }.getOrNull() }
            ?: BigBangSegmentationMode.Word
        segmentationModeState = restoredMode
        appliedSegmentationMode = restoredMode
        dragPreviewEnabled = dragPreview
        directText = null
        requests.invalidate()
        actionText = ""
        selectionChanging = false
        main.removeCallbacks(clearCopyFeedback)
        copyFeedback = null
        undoEditState = savedState?.getBundle(UNDO_EDIT)
        beforeText = (if (savedState != null) savedState.getString("before_text") else before)?.takeIf { it.isNotBlank() }
        afterText = (if (savedState != null) savedState.getString("after_text") else after)?.takeIf { it.isNotBlank() }
        launchTouchX = touchX
        launchTouchY = touchY
        boomChipPage?.prepareForReinit()
        boomChipPage?.restoreSelectedState(savedState?.getSerializable(SELECTED_STATE))
        val savedText = savedState?.getString(SAVED_TEXT)
        val savedSegments = savedState?.getIntArray(SAVED_SEGMENT)
        if (savedText != null && savedSegments != null) handleSegmentResult(savedText, savedSegments)
        else {
            currentOriginalText = null
            totalCharacterCount = 0
            segmentLocally(text)
        }
        boomChipPage?.finishAdjacentPull()
    }

    private fun expandAdjacent(direction: String) {
        val page = boomChipPage ?: return
        val prepend = direction == "before"
        val adjacent = (if (prepend) beforeText else afterText) ?: return
        val original = page.originalText.orEmpty()
        val prefix = if (prepend) "$adjacent\n" else ""
        val combined = if (prepend) prefix + original else "$original\n$adjacent"
        val existingSegments = page.currentSegments
        val mode = appliedSegmentationMode
        val request = requests.begin()
        Thread({
            try {
                val neighborSegments = segmentText(adjacent, mode)
                val segments = if (prepend) BoomWordsLayout.concatenateSegments(
                    neighborSegments, existingSegments, prefix.length)
                else BoomWordsLayout.concatenateSegments(existingSegments, neighborSegments, original.length + 1)
                main.post {
                    if (!closed && requests.accepts(request)) {
                        if (page.replaceWords(segments, combined, 0, prefix.length)) {
                            if (prepend) beforeText = null else afterText = null
                            scheduleSelectionSummary()
                        } else {
                            Toast.makeText(context, "无法展开附近文字，请重试", Toast.LENGTH_SHORT).show()
                        }
                        page.finishAdjacentPull()
                    }
                }
            } catch (error: IllegalStateException) {
                adjacentFailed(request, error)
            } catch (error: UnsatisfiedLinkError) {
                adjacentFailed(request, error)
            } catch (error: SecurityException) {
                adjacentFailed(request, error)
            }
        }, "bigbang-adjacent").start()
    }

    private fun adjacentFailed(request: Long, error: Throwable) {
        DragShareLog.w(TAG, "adjacent text segmentation failed", error)
        main.post {
            if (!closed && requests.accepts(request)) {
                boomChipPage?.finishAdjacentPull()
                Toast.makeText(context, "扩展文字失败：${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun showDirectActions(text: String) {
        directText = text
    }

    fun close() {
        if (closed) return
        closed = true
        callbackOwner.close()
        boomChipPage?.close()
        main.removeCallbacks(clearCopyFeedback)
        if (selectionSummaryFrameScheduled) {
            Choreographer.getInstance().removeFrameCallback(selectionSummaryFrameCallback)
            selectionSummaryFrameScheduled = false
        }
        requests.invalidate()
        animatedDismissRequester = null
    }

    private fun segmentLocally(text: String, previous: Bundle? = null) {
        isSegmenting = true
        val mode = segmentationModeState
        val request = requests.begin()
        Thread({
            try {
                val started = SystemClock.elapsedRealtime()
                val result = segmentText(text, mode)
                DragShareLog.i(TAG, "text segmentation elapsed_ms=${SystemClock.elapsedRealtime() - started}")
                main.post {
                    if (closed || !requests.accepts(request)) return@post
                    val applied = handleSegmentResult(text, result, mode)
                    if (applied && previous != null) recordEdit(previous, "已编辑")
                }
            } catch (error: IllegalStateException) {
                segmentationFailed(request, error)
            } catch (error: UnsatisfiedLinkError) {
                segmentationFailed(request, error)
            } catch (error: SecurityException) {
                segmentationFailed(request, error)
            }
        }, "drag-share-segmenter").start()
    }

    private fun segmentText(text: String, mode: BigBangSegmentationMode): IntArray = when (mode) {
        BigBangSegmentationMode.Word -> TextSegmenter.get(context).segment(text)
        BigBangSegmentationMode.Sentence -> SentenceSegmenter.segment(text)
    } ?: intArrayOf(-1)

    fun setSegmentationMode(mode: BigBangSegmentationMode) {
        if (closed || isSegmenting || mode == segmentationModeState) return
        segmentationModeState = mode
        val original = boomChipPage?.originalText.orEmpty()
        if (original.isNotEmpty()) {
            directText = null
            boomChipPage?.finishAdjacentPull()
            segmentLocally(original)
        } else {
            appliedSegmentationMode = mode
        }
    }

    private fun segmentationFailed(request: Long, error: Throwable) {
        DragShareLog.w(TAG, "local text segmentation failed", error)
        main.post {
            if (!closed && requests.accepts(request)) {
                Toast.makeText(context, "分词失败：${error.message ?: "无法处理这段文字"}", Toast.LENGTH_LONG).show()
                actions.dismiss()
            }
        }
    }

    private fun openSearch(text: String, type: Int) {
        if (text.isNotBlank()) actions.search(text.trim(), type)
    }

    private fun selectAll() { boomChipPage?.selectAll() }
    internal fun dragSelection(text: String): Boolean = !closed && !selectionChanging &&
        hasTextSelection && text.isNotBlank() && text == selectedDragText && actions.dragText(legacyContentView, text)

    private fun editSnapshot() = Bundle().also {
        saveState(it)
        it.remove(UNDO_EDIT)
    }

    private fun recordEdit(previous: Bundle, message: String) {
        undoEditState = previous
        main.removeCallbacks(clearCopyFeedback)
        copyFeedback = message
        main.postDelayed(clearCopyFeedback, 1_500L)
    }
    fun requestAnimatedDismissFromLegacy() {
        animatedDismissRequester?.invoke() ?: actions.dismiss()
    }

    fun closeAfterCopyIfEnabled() {
        if (BigBangSettings.isExitAfterCopyEnabled(context)) {
            actions.dismiss()
        }
    }

    private fun copyText(text: String) {
        if (closed || copying) return
        main.removeCallbacks(clearCopyFeedback)
        copying = true
        copyFeedback = "正在复制…"
        ClipboardWriter.copy(context, text) { error ->
            if (!closed) {
                copying = false
                copyFeedback = if (error == null) "已复制" else "复制失败：${error.message}"
                if (error == null) main.postDelayed(clearCopyFeedback, 1_500L)
                if (error == null) closeAfterCopyIfEnabled()
            }
        }
    }

    private fun stashText(text: String) {
        if (closed || stashing || text.isBlank()) return
        val content = CapturedContent.text(text, null, null) ?: return
        main.removeCallbacks(clearCopyFeedback)
        stashing = true
        copyFeedback = "正在加入中转站…"
        Thread({
            try {
                StashClient.put(context, content, null)
                main.post {
                    if (!closed) {
                        stashing = false
                        copyFeedback = "已加入中转站"
                        main.postDelayed(clearCopyFeedback, 1_500L)
                    }
                }
            } catch (error: IOException) {
                DragShareLog.w(TAG, "unable to add segmented text to stash", error)
                main.post {
                    if (!closed) {
                        stashing = false
                        copyFeedback = "加入中转站失败：${error.message ?: "无法存入"}"
                    }
                }
            } catch (error: RuntimeException) {
                DragShareLog.w(TAG, "unable to add segmented text to stash", error)
                main.post {
                    if (!closed) {
                        stashing = false
                        copyFeedback = "加入中转站失败：${error.message ?: "无法存入"}"
                    }
                }
            }
        }, "bigbang-stash-text").start()
    }

    private fun handleSegmentResult(
        text: String,
        result: IntArray?,
        mode: BigBangSegmentationMode = segmentationModeState,
    ): Boolean {
        isRecognizing = false
        isSegmenting = false
        if (result == null || result.isEmpty()) {
            Toast.makeText(context, R.string.a_msg_no_words, Toast.LENGTH_SHORT).show()
            actions.dismiss()
            return false
        }
        val started = SystemClock.elapsedRealtime()
        val page = boomChipPage ?: return false
        val switching = appliedSegmentationMode != mode
        val preservedSelection = if (switching) page.captureSelectedState() else null
        if (switching) page.prepareForReinit()
        if (!page.initWords(result, text, -1, launchTouchX, launchTouchY, !switching)) {
            Toast.makeText(context, R.string.a_msg_no_words, Toast.LENGTH_SHORT).show()
            actions.dismiss()
            return false
        }
        if (switching) page.restoreSelectionFromSaved(preservedSelection)
        appliedSegmentationMode = mode
        DragShareLog.i(TAG, "word layout elapsed_ms=${SystemClock.elapsedRealtime() - started}"
            + " words=${page.mLayout.wordCount} rows=${page.mLayout.rowCount}")
        updateSelectionSummary()
        return true
    }

    private fun updateLegacyTheme(
        backgroundColor: Int,
        textColor: Int,
        urlColor: Int,
        surfaceColor: Int,
        selectionColor: Int,
        actionColor: Int,
    ) {
        legacyBackgroundColor = backgroundColor
        legacyTextColor = textColor
        legacyUrlColor = urlColor
        legacySurfaceColor = surfaceColor
        legacySelectionColor = selectionColor
        legacyActionColor = actionColor
        refreshLegacyTheme()
    }

    private fun refreshLegacyTheme() {
        applyLegacySegmentationTheme(
            legacyContentView,
            legacyBackgroundColor,
            legacyTextColor,
            legacyUrlColor,
            legacySurfaceColor,
            legacySelectionColor,
            legacyActionColor,
        )
    }

    private fun handleMoreAction(action: BigBangMoreAction) {
        if (selectionChanging) return
        when (action) {
            BigBangMoreAction.Direct -> showDirectActions(actionText)
            BigBangMoreAction.Dictionary -> openSearch(actionText, BoomActionHandler.SEARCH_DICTIONARY)
            BigBangMoreAction.Share -> {
                val text = actionText
                if (text.isNotBlank()) {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    }
                    actions.openExternal(android.content.Intent.createChooser(send, null))
                }
            }
            BigBangMoreAction.Split, BigBangMoreAction.Merge -> {
                val page = boomChipPage ?: return
                val previous = editSnapshot()
                val changed = if (action == BigBangMoreAction.Split) page.splitSelectedWordsToChars()
                    else page.mergeSelectedWords()
                if (changed) recordEdit(previous, if (action == BigBangMoreAction.Split) "已拆分" else "已合并")
            }
            BigBangMoreAction.UndoEdit -> {
                val state = undoEditState ?: return
                open(state.getString(SAVED_TEXT).orEmpty(), launchTouchX, launchTouchY, state,
                    dragPreview = dragPreviewEnabled)
            }
            BigBangMoreAction.TextSize -> {
                textSizeSp = BigBangSettings.nextTextSizeSp(textSizeSp)
                BigBangSettings.setTextSizeSp(context, textSizeSp)
                boomChipPage?.setTextSizeSp(textSizeSp)
                return
            }
            BigBangMoreAction.PanelHeight -> {
                panelHeightFraction = BigBangSettings.nextPanelHeightFraction(panelHeightFraction)
                BigBangSettings.setPanelHeightFraction(context, panelHeightFraction)
                return
            }
            BigBangMoreAction.PanelOpacity -> {
                panelOpacity = BigBangSettings.nextPanelOpacity(panelOpacity)
                BigBangSettings.setPanelOpacity(context, panelOpacity)
                return
            }
            BigBangMoreAction.PanelAdjustment -> {
                panelAdjustmentEnabled = !panelAdjustmentEnabled
                BigBangSettings.setPanelAdjustmentEnabled(context, panelAdjustmentEnabled)
            }
            BigBangMoreAction.Translate -> openSearch(actionText, BoomActionHandler.SEARCH_TRANSLATE)
        }
    }

    private fun savePanelPosition(xDp: Float, yDp: Float) {
        panelOffsetXdp = xDp
        panelOffsetYdp = yDp
        BigBangSettings.setPanelPositionDp(context, xDp, yDp)
    }

    fun saveState(outState: Bundle) {
        outState.putString(SAVED_SEGMENTATION_MODE, segmentationModeState.name)
        outState.putString("before_text", beforeText)
        outState.putString("after_text", afterText)
        undoEditState?.let { outState.putBundle(UNDO_EDIT, it) }
        boomChipPage?.captureSelectedState()?.let { outState.putSerializable(SELECTED_STATE, it) }
        boomChipPage?.let { page ->
            page.originalText?.let { text ->
                outState.putString(SAVED_TEXT, text)
                if (!isSegmenting && appliedSegmentationMode == segmentationModeState) {
                    outState.putIntArray(SAVED_SEGMENT, page.currentSegments)
                }
            }
        }
    }
    companion object {
        const val UNDO_EDIT = "undo_edit"
        private const val TAG = "DragShare/BigBang"
        private const val SELECTED_STATE = "selected_state"
        private const val SAVED_TEXT = "saved_text"
        private const val SAVED_SEGMENT = "saved_segment"
        private const val SAVED_SEGMENTATION_MODE = "saved_segmentation_mode"
    }
}

private fun applyLegacySegmentationTheme(
    contentView: View,
    backgroundColor: Int,
    textColor: Int,
    urlColor: Int,
    surfaceColor: Int,
    selectionColor: Int,
    actionColor: Int,
) {
    val states = arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf())
    val selectedText = if (AndroidColor.luminance(surfaceColor) <= 0.18f) AndroidColor.BLACK else AndroidColor.WHITE
    val chipText = ColorStateList(states, intArrayOf(selectedText, textColor))
    val urlText = ColorStateList(states, intArrayOf(selectedText, urlColor))
    val chipColors = ColorStateList(states, intArrayOf(selectionColor, surfaceColor))
    val stroke = ColorStateList(states, intArrayOf(selectedText, AndroidColor.TRANSPARENT))
    contentView.setBackgroundColor(backgroundColor)
    contentView.findViewById<ViewGroup>(R.id.boom_content)?.let { content ->
        fun tintText(view: View) {
            if (view is android.widget.TextView) {
                val isUrl = view.text.startsWith("http", ignoreCase = true) &&
                    DeobfuscatedUrlExtractor.findWholeHttpUrl(view.text.toString()) != null
                view.setTextColor(if (isUrl) urlText else chipText)
                val background = view.background.mutate() as android.graphics.drawable.GradientDrawable
                background.color = chipColors
                background.setStroke(view.resources.displayMetrics.density.toInt().coerceAtLeast(1), stroke)
            } else if (view is android.widget.ImageView) {
                view.imageTintList = ColorStateList.valueOf(actionColor)
            } else if (view is ViewGroup) {
                for (index in 0 until view.childCount) tintText(view.getChildAt(index))
            }
        }
        tintText(content)
    }
}
