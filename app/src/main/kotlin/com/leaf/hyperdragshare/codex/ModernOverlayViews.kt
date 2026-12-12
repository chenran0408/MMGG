package com.leaf.hyperdragshare.codex

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import java.util.function.Consumer
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import kotlin.math.max

private const val MODERN_MENU_ICON_SIZE_DP = 40
private const val MODERN_MENU_SELECTION_FRAME_SIZE_DP = 46
private const val MODERN_MENU_ITEM_WIDTH_DP = LinearMenuGeometry.ITEM_WIDTH_DP
private const val MODERN_MENU_ITEM_HEIGHT_DP = LinearMenuGeometry.ITEM_HEIGHT_DP
private const val MODERN_MENU_ITEM_STAGGER_MS = 38L
private const val MODERN_MENU_ITEM_MAX_STAGGER_INDEX = 4
private const val MODERN_CARD_CORNER_RADIUS_DP = 16f
private const val MODERN_OVERLAY_ENTER_DURATION_MS = 220L
private const val MODERN_OVERLAY_EXIT_DURATION_MS = 150L
private val ModernOverlayEnterInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
private val ModernOverlayExitInterpolator = PathInterpolator(0.4f, 0f, 1f, 1f)

/**
 * Compose needs a lifecycle owner even when the content is hosted in a passive
 * WindowManager overlay rather than an Activity view tree.
 */
private class ModernOverlayLifecycleOwner :
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this).apply {
        currentState = Lifecycle.State.INITIALIZED
    }
    private val savedStateController = SavedStateRegistryController.create(this)
    private val overlayViewModelStore = ViewModelStore()

    init {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override val lifecycle: Lifecycle
        get() = registry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = overlayViewModelStore

    fun resume() {
        if (registry.currentState != Lifecycle.State.DESTROYED) {
            registry.currentState = Lifecycle.State.RESUMED
        }
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        overlayViewModelStore.clear()
    }
}

internal abstract class ModernOverlayComposeView(
    context: Context,
    private val settings: DragShareSettings,
    private val nativeGlassBackdrop: NativeGlassBackdrop = NativeGlassBackdrop(context),
) : FrameLayout(context) {
    protected var contentVisible by mutableStateOf(false)
    protected var nativeBackdropBlurEnabled by mutableStateOf(false)
    protected var nativeGlassMaterialEnabled by mutableStateOf(false)
    private val lifecycleOwner = ModernOverlayLifecycleOwner()
    private val composeView = ComposeView(context)
    private var animationGeneration = 0
    private var nativeGlassRequested = false
    private var requestedBlurRadiusPx = 0
    private var overlayDisposed = false
    private var nativeGlassStateListener: Consumer<Boolean>? = null

    init {
        setViewTreeLifecycleOwner(lifecycleOwner)
        setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        setViewTreeViewModelStoreOwner(lifecycleOwner)
        composeView.setViewTreeLifecycleOwner(lifecycleOwner)
        composeView.setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        composeView.setViewTreeViewModelStoreOwner(lifecycleOwner)
        addView(
            nativeGlassBackdrop,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        nativeGlassBackdrop.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                applyRequestedNativeGlass()
            }

            override fun onViewDetachedFromWindow(view: View) {
                updateNativeGlassState(false)
            }
        })
        addView(
            composeView,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setForceDarkAllowed(false)
        }
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        outlineProvider = ModernRoundedOutlineProvider(context)
        clipToOutline = true
        isClickable = false
        isFocusable = false
    }

    protected fun setOverlayContent(content: @Composable () -> Unit) {
        composeView.setContent(content)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lifecycleOwner.resume()
    }

    override fun onDetachedFromWindow() {
        lifecycleOwner.destroy()
        super.onDetachedFromWindow()
    }

    fun showAnimated() {
        post {
            animationGeneration++
            animate().cancel()
            if (!contentVisible) {
                alpha = 0f
                scaleX = 0.9f
                scaleY = 0.9f
                contentVisible = true
            }
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(MODERN_OVERLAY_ENTER_DURATION_MS)
                .setInterpolator(ModernOverlayEnterInterpolator)
                .start()
        }
    }

    fun hideAnimated() {
        hideAnimated(true)
    }

    fun hideAnimated(acceptedTarget: Boolean) {
        val generation = ++animationGeneration
        val exitScale = if (acceptedTarget) 0.96f else 0.985f
        animate().cancel()
        animate()
            .alpha(0f)
            .scaleX(exitScale)
            .scaleY(exitScale)
            .setDuration(if (acceptedTarget) MODERN_OVERLAY_EXIT_DURATION_MS else 190L)
            .setInterpolator(ModernOverlayExitInterpolator)
            .withEndAction {
                if (animationGeneration == generation) {
                    contentVisible = false
                }
            }
            .start()
    }

    fun updateNativeBackdropBlurAvailability(enabled: Boolean, blurRadiusPx: Int): Boolean {
        nativeBackdropBlurEnabled = enabled
        nativeGlassRequested = enabled && settings.modernNativeGlassEnabled
        requestedBlurRadiusPx = blurRadiusPx
        return applyRequestedNativeGlass()
    }

    fun setNativeGlassStateListener(listener: Consumer<Boolean>?) {
        nativeGlassStateListener = listener
        listener?.accept(nativeGlassMaterialEnabled)
    }

    fun isNativeGlassMaterialEnabled(): Boolean = nativeGlassMaterialEnabled

    private fun applyRequestedNativeGlass(): Boolean {
        val canEnable = !overlayDisposed
            && nativeGlassRequested
            && nativeGlassBackdrop.isAttachedToWindow
        val enabled = canEnable && (nativeGlassBackdrop.isActive() || nativeGlassBackdrop.configure(
            requestedBlurRadiusPx,
            settings.modernGlassOpacityPercent,
            settings.isDarkTheme(context),
        ))
        if (!enabled) {
            nativeGlassBackdrop.disable()
        }
        updateNativeGlassState(enabled)
        return enabled
    }

    private fun updateNativeGlassState(enabled: Boolean) {
        if (nativeGlassMaterialEnabled == enabled) return
        nativeGlassMaterialEnabled = enabled
        nativeGlassStateListener?.accept(enabled)
    }

    fun setContentVisibleForWindowAnimation(visible: Boolean) {
        animationGeneration++
        animate().cancel()
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        contentVisible = visible
    }

    fun disposeOverlay() {
        animationGeneration++
        animate().cancel()
        overlayDisposed = true
        nativeGlassRequested = false
        nativeGlassBackdrop.disable()
        nativeBackdropBlurEnabled = false
        updateNativeGlassState(false)
        contentVisible = false
        composeView.disposeComposition()
    }
}

internal class ModernPreviewOverlayView @JvmOverloads constructor(
    context: Context,
    payload: CapturedContent,
    private val settings: DragShareSettings,
    nativeGlassBackdrop: NativeGlassBackdrop = NativeGlassBackdrop(context),
) : ModernOverlayComposeView(context, settings, nativeGlassBackdrop) {
    private val previewText = payload.text.orEmpty()
    private var isThumbnail by mutableStateOf(payload.imageOrigin == CapturedContent.ImageOrigin.NODE_THUMBNAIL)
    private val previewImage = if (payload.isImage()) ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setImageBitmap(payload.bitmap)
    } else null

    fun setPreviewContent(content: CapturedContent) {
        previewImage?.setImageBitmap(content.bitmap)
        isThumbnail = content.imageOrigin == CapturedContent.ImageOrigin.NODE_THUMBNAIL
    }

    init {
        setOverlayContent {
            ModernOverlayTheme(settings) {
                ModernFrostedSurface(
                    settings = settings,
                    visible = contentVisible,
                    nativeBackdropBlur = nativeBackdropBlurEnabled,
                    nativeGlassMaterial = nativeGlassMaterialEnabled,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewImage != null) {
                            AndroidView(
                                factory = { previewImage },
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (isThumbnail) {
                                Text(
                                    text = "缩略图",
                                    modifier = Modifier.align(Alignment.BottomStart)
                                        .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                )
                            }
                        } else {
                            Text(
                                text = previewText,
                                color = MiuixTheme.colorScheme.onSurfaceContainer,
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal class ModernMenuOverlayView @JvmOverloads constructor(
    context: Context,
    private val targets: List<ShareTarget>,
    private val icons: Map<ShareTarget, Drawable>,
    private val settings: DragShareSettings,
    private val vertical: Boolean,
    nativeGlassBackdrop: NativeGlassBackdrop = NativeGlassBackdrop(context),
) : ModernOverlayComposeView(context, settings, nativeGlassBackdrop) {
    private val itemBounds = LinkedHashMap<ShareTarget, androidx.compose.ui.geometry.Rect>()
    private var viewportBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private var selectedTargetState by mutableStateOf<ShareTarget?>(null)
    private var scrollState: LazyListState? = null

    init {
        setOverlayContent {
            ModernOverlayTheme(settings) {
                val state = rememberLazyListState()
                SideEffect { scrollState = state }
                DisposableEffect(Unit) {
                    onDispose {
                        scrollState = null
                        itemBounds.clear()
                        viewportBounds = null
                    }
                }
                ModernFrostedSurface(
                    settings = settings,
                    visible = contentVisible,
                    nativeBackdropBlur = nativeBackdropBlurEnabled,
                    nativeGlassMaterial = nativeGlassMaterialEnabled,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (targets.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "没有可用的分享应用",
                                color = MiuixTheme.colorScheme.onSurfaceContainer,
                                fontSize = 13.sp,
                            )
                        }
                    } else if (vertical) {
                        LazyColumn(
                            state = state,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 4.dp)
                                .onGloballyPositioned { viewportBounds = it.boundsInRoot() },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            itemsIndexed(
                                items = targets,
                                key = { _, target -> target.key() },
                            ) { index, target ->
                                ModernShareTarget(
                                    target = target,
                                    icon = icons[target],
                                    selected = target === selectedTargetState,
                                    visible = contentVisible,
                                    index = index,
                                    iconOpacity = settings.iconOpacityPercent / 100f,
                                    modifier = Modifier.size(
                                        MODERN_MENU_ITEM_WIDTH_DP.dp,
                                        MODERN_MENU_ITEM_HEIGHT_DP.dp,
                                    ),
                                    onBoundsChanged = { itemBounds[target] = it },
                                    onDisposed = { itemBounds.remove(target) },
                                )
                            }
                        }
                    } else {
                        LazyRow(
                            state = state,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp)
                                .onGloballyPositioned { viewportBounds = it.boundsInRoot() },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemsIndexed(
                                items = targets,
                                key = { _, target -> target.key() },
                            ) { index, target ->
                                ModernShareTarget(
                                    target = target,
                                    icon = icons[target],
                                    selected = target === selectedTargetState,
                                    visible = contentVisible,
                                    index = index,
                                    iconOpacity = settings.iconOpacityPercent / 100f,
                                    modifier = Modifier.size(
                                        MODERN_MENU_ITEM_WIDTH_DP.dp,
                                        MODERN_MENU_ITEM_HEIGHT_DP.dp,
                                    ),
                                    onBoundsChanged = { itemBounds[target] = it },
                                    onDisposed = { itemBounds.remove(target) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun hitTest(screenX: Float, screenY: Float): ShareTarget? {
        val location = IntArray(2)
        getLocationOnScreen(location)
        val localX = screenX - location[0]
        val localY = screenY - location[1]
        val viewport = viewportBounds ?: return null
        return itemBounds.entries.firstOrNull { (_, bounds) ->
            modernTargetContainsPoint(bounds, viewport, localX, localY)
        }?.key
    }

    fun setSelectedTarget(target: ShareTarget?) {
        selectedTargetState = target
    }

    fun scrollByPixels(distance: Int) {
        val state = scrollState ?: return
        state.dispatchRawDelta(distance.toFloat())
    }
}

internal fun modernTargetContainsPoint(
    bounds: androidx.compose.ui.geometry.Rect,
    viewport: androidx.compose.ui.geometry.Rect,
    x: Float,
    y: Float,
): Boolean {
    val left = max(bounds.left, viewport.left)
    val top = max(bounds.top, viewport.top)
    val right = minOf(bounds.right, viewport.right)
    val bottom = minOf(bounds.bottom, viewport.bottom)
    return right > left && bottom > top && x >= left && x < right && y >= top && y < bottom
}

@Composable
private fun ModernOverlayTheme(
    settings: DragShareSettings,
    content: @Composable () -> Unit,
) {
    val dark = settings.isDarkThemeInComposition()
    val themeController = remember(dark) {
        ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
    }
    MiuixTheme(controller = themeController) {
        content()
    }
}

@Composable
private fun ModernFrostedSurface(
    settings: DragShareSettings,
    visible: Boolean,
    nativeBackdropBlur: Boolean,
    nativeGlassMaterial: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier) {
        if (visible) {
            ModernCardSurface(
                settings = settings,
                nativeBackdropBlur = nativeBackdropBlur,
                nativeGlassMaterial = nativeGlassMaterial,
                modifier = Modifier.fillMaxSize(),
                content = content,
            )
        }
    }
}

@Composable
private fun ModernCardSurface(
    settings: DragShareSettings,
    nativeBackdropBlur: Boolean,
    nativeGlassMaterial: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val cardColor = modernOverlayCardColor(
        surfaceColor = MiuixTheme.colorScheme.surfaceContainer,
        opacityPercent = settings.modernGlassOpacityPercent,
        nativeBackdropBlur = nativeBackdropBlur,
        nativeGlassMaterial = nativeGlassMaterial,
    )
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(
            color = cardColor,
            contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

internal fun modernOverlayCardColor(
    surfaceColor: Color,
    opacityPercent: Int,
    nativeBackdropBlur: Boolean,
    nativeGlassMaterial: Boolean,
): Color = when {
    nativeGlassMaterial -> Color.Transparent
    nativeBackdropBlur -> surfaceColor.copy(alpha = opacityPercent.coerceIn(0, 100) / 100f)
    else -> surfaceColor
}

private class ModernRoundedOutlineProvider(context: Context) : ViewOutlineProvider() {
    private val radiusPx = context.resources.displayMetrics.density * MODERN_CARD_CORNER_RADIUS_DP

    override fun getOutline(view: View, outline: Outline) {
        if (view.width <= 0 || view.height <= 0) {
            outline.setEmpty()
            return
        }
        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
    }
}

@Composable
private fun ModernShareTarget(
    target: ShareTarget,
    icon: Drawable?,
    selected: Boolean,
    visible: Boolean,
    index: Int,
    iconOpacity: Float,
    modifier: Modifier = Modifier,
    onBoundsChanged: (androidx.compose.ui.geometry.Rect) -> Unit,
    onDisposed: () -> Unit,
) {
    var itemVisible by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            kotlinx.coroutines.delay(
                minOf(index, MODERN_MENU_ITEM_MAX_STAGGER_INDEX) * MODERN_MENU_ITEM_STAGGER_MS,
            )
            itemVisible = true
        } else {
            itemVisible = false
        }
    }
    DisposableEffect(target) {
        onDispose(onDisposed)
    }
    // The cell itself never enters or leaves layout. Keeping its dimensions stable makes
    // edge scrolling a continuous pixel offset instead of moving targets one at a time.
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = itemVisible,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) + scaleIn(
                initialScale = 0.72f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
            exit = fadeOut(tween(120, easing = FastOutLinearInEasing)) + scaleOut(
                targetScale = 0.86f,
                animationSpec = tween(120, easing = FastOutLinearInEasing),
            ),
            modifier = Modifier.matchParentSize(),
        ) {
            val selectedScale by animateFloatAsState(
                targetValue = if (selected) 1.12f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "modern-target-scale",
            )
            val liftPx = with(LocalDensity.current) { 8.dp.toPx() }
            val selectedLift by animateFloatAsState(
                targetValue = if (selected) -liftPx else 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "modern-target-lift",
            )
            val accent = MiuixTheme.colorScheme.primary
            val iconVisualOpacity = max(iconOpacity, 0.9f)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(MODERN_MENU_SELECTION_FRAME_SIZE_DP.dp)
                        .then(
                            if (selected) {
                                Modifier
                                    .border(3.dp, accent.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                                    .border(2.dp, accent.copy(alpha = 0.36f), RoundedCornerShape(13.dp))
                                    .border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                            } else {
                                Modifier
                            },
                        )
                        // Keep the measured cell and its drag hit bounds stable; only the visual
                        // target lifts and scales, matching the Dock-style selected treatment.
                        .graphicsLayer {
                            scaleX = selectedScale
                            scaleY = selectedScale
                            translationY = selectedLift
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    ModernTargetIcon(
                        target = target,
                        icon = icon,
                        opacity = iconVisualOpacity,
                        modifier = Modifier.size(MODERN_MENU_ICON_SIZE_DP.dp),
                    )
                }
                Text(
                    text = target.label?.toString().orEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                        .alpha(iconOpacity),
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ModernTargetIcon(
    target: ShareTarget,
    icon: Drawable?,
    opacity: Float,
    modifier: Modifier = Modifier,
) {
    val fallbackSizePx = with(LocalDensity.current) {
        MODERN_MENU_ICON_SIZE_DP.dp.roundToPx()
    }
    val bitmap = remember(icon, fallbackSizePx) { drawableToBitmap(icon, fallbackSizePx) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = modifier.alpha(opacity),
        )
    } else {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = target.label?.firstOrNull()?.toString() ?: "?",
                color = MiuixTheme.colorScheme.onSurfaceContainer.copy(alpha = opacity),
                fontSize = 18.sp,
            )
        }
    }
}

private fun drawableToBitmap(drawable: Drawable?, fallbackSizePx: Int): Bitmap? {
    if (drawable == null) return null
    val fallbackSize = max(1, fallbackSizePx)
    val drawableForSnapshot = try {
        drawable.constantState?.newDrawable()?.mutate() ?: drawable.mutate()
    } catch (_: Throwable) {
        drawable
    }
    val width = if (drawableForSnapshot.intrinsicWidth > 1) {
        drawableForSnapshot.intrinsicWidth
    } else {
        fallbackSize
    }
    val height = if (drawableForSnapshot.intrinsicHeight > 1) {
        drawableForSnapshot.intrinsicHeight
    } else {
        fallbackSize
    }
    return try {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            drawableForSnapshot.setBounds(0, 0, width, height)
            drawableForSnapshot.setVisible(true, false)
            drawableForSnapshot.alpha = 255
            drawableForSnapshot.draw(canvas)
        }
    } catch (_: Throwable) {
        null
    }
}
