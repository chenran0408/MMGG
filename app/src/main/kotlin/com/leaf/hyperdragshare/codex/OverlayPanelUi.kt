package com.leaf.hyperdragshare.codex

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.view.WindowInsetsControllerCompat
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import kotlin.math.ceil

private val OverlayBottomBarContentOffset = (-2).dp

@Composable
internal fun OverlayScene(
    scrimColor: Color,
    onDismiss: (() -> Unit)?,
    scrimOpacity: () -> Float = { 1f },
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        val dismissModifier = if (onDismiss != null) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
        } else {
            Modifier
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(scrimColor.copy(alpha = scrimColor.alpha * scrimOpacity())) }
                .then(dismissModifier),
        )
        content()
    }
}

@Composable
internal fun FloatingPanel(
    width: Dp,
    height: Dp,
    fillMax: Boolean = false,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    backgroundColor: Color,
    borderColor: Color = Color.Transparent,
    shadowColor: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = if (fillMax) {
            modifier.fillMaxSize()
        } else {
            modifier
                .requiredWidth(width)
                .requiredHeight(height)
        },
        contentAlignment = Alignment.Center,
    ) {
        if (shadowColor != null) {
            PanelShadow(
                shape = shape,
                shadowColor = shadowColor,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(backgroundColor)
                .border(1.dp, borderColor, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Box(modifier = Modifier.fillMaxSize(), content = content)
        }
    }
}

internal data class OverlayPanelMetrics(
    val width: Dp,
    val height: Dp,
    val safeHeight: Dp,
    val offsetY: Dp,
    val cornerRadius: Dp,
    val multiWindow: Boolean,
    val fullScreen: Boolean,
    val topSystemInset: Dp,
    val bottomSystemInset: Dp,
    val leftSystemInset: Dp,
    val rightSystemInset: Dp,
)

@Composable
internal fun rememberOverlayPanelMetrics(
    forceFullscreen: Boolean = false,
    panelHeightFraction: Float = BigBangSettings.DEFAULT_PANEL_HEIGHT_FRACTION,
): OverlayPanelMetrics {
    val configuration = LocalConfiguration.current
    val activity = LocalActivity.current
    val density = LocalDensity.current
    val size = LocalWindowInfo.current.containerSize
    val screenWidth = with(density) { size.width.toDp() }
    val screenHeight = with(density) { size.height.toDp() }
    val inMultiWindow = activity?.isInMultiWindowMode == true
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fullScreen = forceFullscreen || inMultiWindow || landscape
    val insets = WindowInsets.safeDrawing.union(WindowInsets.mandatorySystemGestures)
    val direction = LocalLayoutDirection.current
    val topSystemInset = with(density) { insets.getTop(this).toDp() }
    val bottomSystemInset = with(density) { insets.getBottom(this).toDp() }
    val leftSystemInset = with(density) { insets.getLeft(this, direction).toDp() }
    val rightSystemInset = with(density) { insets.getRight(this, direction).toDp() }
    val safeHeight = (screenHeight - topSystemInset - bottomSystemInset).coerceAtLeast(0.dp)
    return OverlayPanelMetrics(
        width = screenWidth,
        height = if (fullScreen) {
            screenHeight
        } else {
            minOf(screenHeight * panelHeightFraction, safeHeight)
        },
        safeHeight = safeHeight,
        offsetY = if (fullScreen) 0.dp else 10.dp,
        cornerRadius = if (fullScreen) 0.dp else 30.dp,
        multiWindow = inMultiWindow,
        fullScreen = fullScreen,
        topSystemInset = if (fullScreen) topSystemInset else 0.dp,
        bottomSystemInset = if (fullScreen) bottomSystemInset else 0.dp,
        leftSystemInset = if (fullScreen) leftSystemInset else 0.dp,
        rightSystemInset = if (fullScreen) rightSystemInset else 0.dp,
    )
}

@Composable
internal fun ApplyOverlaySystemBars(
    statusBarColor: Color,
    navigationBarColor: Color,
    darkIcons: Boolean,
) {
    val activity = LocalActivity.current
    val view = LocalView.current
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        window.statusBarColor = statusBarColor.toArgb()
        window.navigationBarColor = navigationBarColor.toArgb()
        val controller = WindowInsetsControllerCompat(window, view)
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
    }
}

internal fun BoxScope.overlayPanelPlacement(
    metrics: OverlayPanelMetrics,
    offsetX: Dp = 0.dp,
    offsetY: Dp = 0.dp,
): Modifier {
    return Modifier
        .align(Alignment.Center)
        .offset(x = offsetX, y = metrics.offsetY + offsetY)
}

@Composable
internal fun OverlayPanelScaffold(
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    minimumHeight: Dp = 0.dp,
    content: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Very short IME/split-screen hosts must still expose both action rows.
        val scroll = if (maxHeight < minimumHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxWidth().then(scroll).height(maxOf(maxHeight, minimumHeight))) {
            topBar()
            content(Modifier.weight(1f).fillMaxWidth())
            bottomBar()
        }
    }
}

@Composable
internal fun OverlayHeaderBar(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    leftInset: Dp = 0.dp,
    rightInset: Dp = 0.dp,
    stackedTitle: Boolean = false,
    leading: @Composable RowScope.() -> Unit,
    center: @Composable BoxScope.() -> Unit,
    trailing: @Composable RowScope.() -> Unit,
) {
    val header = modifier.fillMaxWidth().background(backgroundColor)
    val leftPadding = 14.dp + leftInset
    val rightPadding = 14.dp + rightInset
    if (stackedTitle) {
        Column(
            modifier = header.absolutePadding(left = leftPadding, top = topInset, right = rightPadding),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center,
                content = center)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = leading)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
            }
        }
        return
    }
    Row(
        modifier = header
            .heightIn(min = 52.dp + topInset)
            .absolutePadding(
                left = leftPadding,
                top = topInset,
                right = rightPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = leading,
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
            content = center,
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing,
        )
    }
}

@Composable
internal fun OverlayBottomBar(
    backgroundColor: Color,
    bottomInset: Dp = 0.dp,
    leftInset: Dp = 0.dp,
    rightInset: Dp = 0.dp,
    leading: @Composable BoxScope.() -> Unit = {},
    center: @Composable BoxScope.() -> Unit = {},
    trailing: @Composable BoxScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp + bottomInset)
            .background(backgroundColor)
            .absolutePadding(
                left = 14.dp + leftInset,
                right = 14.dp + rightInset,
                bottom = bottomInset,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .requiredWidth(72.dp)
                .offset(y = OverlayBottomBarContentOffset),
            contentAlignment = Alignment.CenterStart,
            content = leading,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .offset(y = OverlayBottomBarContentOffset),
            contentAlignment = Alignment.Center,
            content = center,
        )
        Box(
            modifier = Modifier
                .requiredWidth(72.dp)
                .offset(y = OverlayBottomBarContentOffset),
            contentAlignment = Alignment.CenterEnd,
            content = trailing,
        )
    }
}

@Composable
internal fun OverlayIconAction(
    imageVector: ImageVector,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
    contentDescription: String,
    touchSize: Dp = 44.dp,
) {
    TooltipBox(text = contentDescription, enabled = enabled) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(touchSize),
            minWidth = touchSize,
            minHeight = touchSize,
            cornerRadius = 12.dp,
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                modifier = Modifier.size(22.dp),
                tint = if (enabled) tint else tint.copy(alpha = tint.alpha * 0.38f),
            )
        }
    }
}

@Composable
private fun PanelShadow(
    shape: Shape,
    shadowColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.drawWithCache {
            val blurPx = 16.dp.toPx()
            val offsetYPx = 5.dp.toPx()
            val padding = ceil(blurPx * 2f + offsetYPx).toInt()
            val bitmapWidth = ceil(size.width + padding * 2f).toInt().coerceAtLeast(1)
            val bitmapHeight = ceil(size.height + padding * 2f).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val shadowPath = shape.createOutlinePath(Size(size.width, size.height), layoutDirection, this)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = shadowColor.toArgb()
                style = Paint.Style.FILL
                setShadowLayer(blurPx, 0f, offsetYPx, shadowColor.toArgb())
            }
            val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }

            canvas.save()
            canvas.translate(padding.toFloat(), padding.toFloat())
            canvas.drawPath(shadowPath.asAndroidPath(), shadowPaint)
            canvas.drawPath(shadowPath.asAndroidPath(), clearPaint)
            canvas.restore()

            onDrawWithContent {
                drawIntoCanvas { target ->
                    target.nativeCanvas.drawBitmap(bitmap, -padding.toFloat(), -padding.toFloat(), null)
                }
                drawContent()
            }
        },
    )
}

private fun Shape.createOutlinePath(
    size: Size,
    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
    density: androidx.compose.ui.unit.Density,
): Path {
    return when (val outline = createOutline(size, layoutDirection, density)) {
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Generic -> outline.path
    }
}
