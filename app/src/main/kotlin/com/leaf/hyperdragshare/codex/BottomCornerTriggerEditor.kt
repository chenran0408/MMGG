package com.leaf.hyperdragshare.codex

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.leaf.hyperdragshare.gestures.config.ConfigContract as C
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperglass.ui.util.AppTabRow
import com.leaf.hyperdragshare.gestures.xposed.GestureGeometry
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class BottomCornerTriggerDraft(
    val width: Int,
    val height: Int,
    val gap: Int,
    val distance: Int,
    val left: Boolean,
    val right: Boolean,
)

internal fun bottomCornerHotZoneBounds(
    width: Int,
    height: Int,
    topInset: Int,
    widthPercent: Int,
    heightPercent: Int,
    gapDp: Int,
    density: Float,
    right: Boolean,
): GestureGeometry.HotZoneBounds = GestureGeometry.hotZoneBounds(
    width, height, 0, 0, topInset, widthPercent, heightPercent, (gapDp * density).roundToInt(), right,
)

internal val zoneSaver = Saver<BottomCornerTriggerDraft, IntArray>(
    save = { intArrayOf(it.width, it.height, it.gap, it.distance, if (it.left) 1 else 0, if (it.right) 1 else 0) },
    restore = { BottomCornerTriggerDraft(it[0], it[1], it[2], it[3], it[4] != 0, it[5] != 0) },
)

@Composable
internal fun BottomCornerTriggerEditor(
    values: BottomCornerTriggerDraft,
    portraitEnabled: Boolean,
    landscapeEnabled: Boolean,
    update: (BottomCornerTriggerDraft) -> Unit,
) {
    val orientation = LocalConfiguration.current.orientation
    var landscape by rememberSaveable(orientation) { mutableStateOf(orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) }
    val active = if (landscape) landscapeEnabled else portraitEnabled
    val wm = LocalContext.current.getSystemService(android.view.WindowManager::class.java)
    val metrics = remember(wm, orientation) { wm.maximumWindowMetrics }
    val short = minOf(metrics.bounds.width(), metrics.bounds.height())
    val long = maxOf(metrics.bounds.width(), metrics.bounds.height())
    val w = if (landscape) long else short
    val h = if (landscape) short else long
    val safeTop = metrics.windowInsets.getInsetsIgnoringVisibility(
        android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()).top
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val accent = MiuixTheme.colorScheme.primary
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val latest by rememberUpdatedState(values)
    val change by rememberUpdatedState(update)
    fun zone(v: BottomCornerTriggerDraft, right: Boolean) = bottomCornerHotZoneBounds(
        w, h, safeTop, v.width, v.height, v.gap, density, right)
    AppTabRow(
        tabs = listOf("竖屏", "横屏"),
        selectedTabIndex = if (landscape) 1 else 0,
        onTabSelected = { landscape = it == 1 },
        contour = true,
    )
    val status = when {
        !active -> "当前方向未启用"
        !values.left && !values.right -> "两侧关闭"
        !values.left -> "左侧关闭"
        !values.right -> "右侧关闭"
        else -> null
    }
    if (status != null) {
        Text(status, Modifier.padding(top = 8.dp).background(muted.copy(alpha = .1f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 12.sp, color = muted)
    }
    var draggingRight by remember(w, h) { mutableStateOf<Boolean?>(null) }
    val leftColor by animateColorAsState(if (active && values.left) accent else muted, spring(.9f))
    val rightColor by animateColorAsState(if (active && values.right) accent else muted, spring(.9f))
    val leftAlpha by animateFloatAsState(if (active && values.left) 1f else 0f, spring(.9f))
    val rightAlpha by animateFloatAsState(if (active && values.right) 1f else 0f, spring(.9f))
    val leftPress by animateFloatAsState(if (draggingRight == false) 1f else 0f, spring(.9f))
    val rightPress by animateFloatAsState(if (draggingRight == true) 1f else 0f, spring(.9f))
    Canvas(Modifier.fillMaxWidth().height(if (landscape) 165.dp else 220.dp).padding(8.dp)
        .pointerInput(w, h, density, safeTop) {
            var start = latest
            var delta = Offset.Zero
            var right = false
            var mode = 0
            detectDragGestures(onDragStart = { point ->
                val rim = 3.dp.toPx()
                val screenW = (size.width - 2 * rim).coerceAtLeast(1f)
                val screenH = (size.height - 2 * rim).coerceAtLeast(1f)
                val sx = screenW / w
                val sy = screenH / h
                start = latest
                delta = Offset.Zero
                val localX = point.x - rim
                val localY = point.y - rim
                right = localX > screenW / 2f
                val z = zone(start, right)
                val x = (if (right) z.left else z.right) * sx
                val y = z.top * sy
                val margin = 10.dp.toPx()
                val atEdge = kotlin.math.abs(localX - x) < minOf(margin, (z.right-z.left)*sx*.35f)
                mode = when {
                    localX !in (z.left*sx-margin)..(z.right*sx+margin) || localY !in (y-margin)..(z.bottom*sy+margin) -> 0
                    atEdge -> 1
                    localY < y + minOf(margin, (z.bottom-z.top)*sy*.35f) -> 2
                    else -> 3
                }
                if (mode != 0) draggingRight = right
            }, onDragEnd = { draggingRight = null }, onDragCancel = {
                draggingRight = null
                if (mode != 0) change(start)
            }) { pointer, amount ->
                delta += amount
                if (mode != 0) {
                    val rim = 3.dp.toPx()
                    val screenW = (size.width - 2 * rim).coerceAtLeast(1f)
                    val screenH = (size.height - 2 * rim).coerceAtLeast(1f)
                    val sy = screenH / h
                    pointer.consume()
                    change(when (mode) {
                        1 -> start.copy(width = (start.width + (if (right) -1 else 1) * delta.x * 100 / screenW).roundToInt().coerceIn(5, 20))
                        2 -> start.copy(height = (start.height - delta.y * 100 / screenH).roundToInt().coerceIn(3, C.MAX_HOT_HEIGHT_PERCENT))
                        else -> start.copy(gap = (start.gap - delta.y / sy / density).roundToInt().coerceIn(C.MIN_HOT_BOTTOM_GAP_DP, C.MAX_HOT_BOTTOM_GAP_DP))
                    })
                }
            }
        }) {
        val rim = 3.dp.toPx()
        val screen = Size(size.width - 2 * rim, size.height - 2 * rim)
        val sx = screen.width / w
        val sy = screen.height / h
        val radius = CornerRadius(13.dp.toPx())
        drawRoundRect(muted.copy(alpha = .05f), Offset.Zero, size, radius)
        drawRoundRect(muted.copy(alpha = .35f), Offset.Zero, size, radius, style = Stroke(1.5.dp.toPx()))
        val cutout = Size(28.dp.toPx(), 5.dp.toPx())
        drawRoundRect(muted.copy(alpha = .5f), Offset(center.x - cutout.width / 2, rim + 3.dp.toPx()), cutout, radius)
        for (right in listOf(false, true)) {
            val z = zone(values, right)
            val origin = Offset(rim + z.left * sx, rim + z.top * sy)
            val area = Size((z.right - z.left) * sx, (z.bottom - z.top) * sy)
            val color = if (right) rightColor else leftColor
            val enabled = if (right) rightAlpha else leftAlpha
            val press = if (right) rightPress else leftPress
            val corner = CornerRadius(8.dp.toPx())
            drawRoundRect(color, origin, area, corner, alpha = .07f + .12f * enabled + .1f * press)
            drawRoundRect(color, origin, area, corner, alpha = .4f + .3f * press, style = Stroke(1.dp.toPx()))
            val from = origin + Offset(area.width / 2, area.height / 2)
            val grip = (3 + press).dp.toPx()
            val edge = Offset(if (right) origin.x else origin.x + area.width, from.y)
            val top = Offset(from.x, origin.y)
            val vertical = Offset(0f, minOf(9.dp.toPx(), area.height * .26f))
            val horizontal = Offset(minOf(9.dp.toPx(), area.width * .26f), 0f)
            drawLine(color, edge - vertical, edge + vertical, grip, StrokeCap.Round)
            drawLine(color, top - horizontal, top + horizontal, grip, StrokeCap.Round)
            val distance = short * values.distance / 100f * .7071068f
            val vector = Offset((if (right) -sx else sx) * distance, -sy * distance)
            val end = from + vector
            val side = Offset(-vector.y, vector.x) * .12f
            val arrow = color.copy(alpha = enabled.coerceIn(0f, 1f))
            drawLine(arrow, from, end, 2.dp.toPx(), StrokeCap.Round)
            for (sign in listOf(-1f, 1f)) drawLine(arrow, end, end - vector * .24f + side * sign, 2.dp.toPx())
        }
    }
}
