package com.leaf.hyperdragshare.codex

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.leaf.hyperdragshare.gestures.config.ConfigContract as C
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leaf.hyperdragshare.gestures.xposed.GestureGeometry
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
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
    Row(Modifier.fillMaxWidth()) {
        TextButton(text = if (landscape) "竖屏" else "✓ 竖屏", modifier = Modifier.weight(1f), onClick = { landscape = false })
        TextButton(text = if (landscape) "✓ 横屏" else "横屏", modifier = Modifier.weight(1f), onClick = { landscape = true })
    }
    Text(if (!active) "当前预览方向未启用" else listOfNotNull(if (!values.left) "左侧关闭" else null,
        if (!values.right) "右侧关闭" else null).joinToString(" · ").ifEmpty { "拖动内侧边调宽，上边调高，区域内调整底距" }, fontSize = 12.sp, color = muted)
    Canvas(Modifier.fillMaxWidth().height(if (landscape) 165.dp else 220.dp).padding(8.dp)
        .pointerInput(w, h, density, safeTop) {
            var start = latest
            var delta = Offset.Zero
            var right = false
            var mode = 0
            val sx = size.width.toFloat() / w
            val sy = size.height.toFloat() / h
            detectDragGestures(onDragStart = { point ->
                start = latest
                delta = Offset.Zero
                right = point.x > size.width / 2f
                val z = zone(start, right)
                val x = (if (right) z.left else z.right) * sx
                val y = z.top * sy
                val margin = 10.dp.toPx()
                val atEdge = kotlin.math.abs(point.x - x) < minOf(margin, (z.right-z.left)*sx*.35f)
                mode = when {
                    point.x !in (z.left*sx-margin)..(z.right*sx+margin) || point.y !in (y-margin)..(z.bottom*sy+margin) -> 0
                    atEdge -> 1
                    point.y < y + minOf(margin, (z.bottom-z.top)*sy*.35f) -> 2
                    else -> 3
                }
            }, onDragCancel = { if (mode != 0) change(start) }) { pointer, amount ->
                delta += amount
                if (mode != 0) {
                    pointer.consume()
                    change(when (mode) {
                        1 -> start.copy(width = (start.width + (if (right) -1 else 1) * delta.x * 100 / size.width).roundToInt().coerceIn(5, 20))
                        2 -> start.copy(height = (start.height - delta.y * 100 / size.height).roundToInt().coerceIn(3, C.MAX_HOT_HEIGHT_PERCENT))
                        else -> start.copy(gap = (start.gap - delta.y / sy / density).roundToInt().coerceIn(C.MIN_HOT_BOTTOM_GAP_DP, C.MAX_HOT_BOTTOM_GAP_DP))
                    })
                }
            }
        }) {
        val sx = size.width / w
        val sy = size.height / h
        drawRect(muted.copy(alpha = .4f), style = Stroke(1.dp.toPx()))
        for (right in listOf(false, true)) {
            val z = zone(values, right)
            val origin = Offset(z.left*sx, z.top*sy)
            val area = Size((z.right-z.left)*sx, (z.bottom-z.top)*sy)
            val enabled = active && if (right) values.right else values.left
            val color = if (enabled) accent else muted
            drawRect(color.copy(alpha = if (enabled) .25f else .08f), origin, area)
            drawRect(color, origin, area, style = Stroke(1.5.dp.toPx(), pathEffect = if (enabled) null else PathEffect.dashPathEffect(floatArrayOf(8f,6f))))
            val from = origin + Offset(area.width/2, area.height/2)
            drawCircle(color, 3.dp.toPx(), Offset(if (right) origin.x else origin.x+area.width, from.y))
            drawCircle(color, 3.dp.toPx(), Offset(from.x, origin.y))
            if (enabled) {
                val distance = short * values.distance / 100f * .7071068f
                val vector = Offset((if (right) -sx else sx)*distance, -sy*distance)
                val end = from + vector
                val side = Offset(-vector.y, vector.x)*.12f
                drawLine(color, from, end, 2.dp.toPx())
                for (sign in listOf(-1f,1f)) drawLine(color, end, end-vector*.24f+side*sign, 2.dp.toPx())
            }
        }
    }
    Text("宽 ${values.width}% · 高 ${values.height}% · 底距 ${values.gap} dp · 斜滑 ${values.distance}%", fontSize = 12.sp, color = muted)
}
