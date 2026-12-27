package com.leaf.hyperdragshare.codex

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.drawable.Drawable
import android.util.Log
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.leaf.hyperdragshare.gestures.config.AppTarget
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import com.leaf.hyperdragshare.gestures.config.HoneycombPositions
import com.leaf.hyperdragshare.gestures.config.ShortcutIconLoader
import com.leaf.hyperdragshare.gestures.xposed.pickerFanCenters
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun GestureHoneycombLayout(configStore: ConfigStore, onBack: () -> Unit) {
    TargetEditor(configStore, "honeycomb", onBack)
}

internal class HoneycombViewport(scale: Float = 1f, offset: Offset = Offset.Zero) {
    var zoom by mutableStateOf(scale)
        private set
    var pan by mutableStateOf(offset)
        private set

    fun zoomBy(factor: Float, pivot: Offset = Offset.Zero, delta: Offset = Offset.Zero) {
        val next = (zoom * factor).coerceIn(0.75f, 5f)
        pan = pivot + (pan - pivot) * (next / zoom) + delta
        zoom = next
    }

    fun reset() {
        zoom = 1f
        pan = Offset.Zero
    }

    companion object {
        val saver = listSaver<HoneycombViewport, Float>(
            save = { listOf(it.zoom, it.pan.x, it.pan.y) },
            restore = { HoneycombViewport(it[0], Offset(it[1], it[2])) },
        )
    }
}

private data class FanDrag(val from: Int, val to: Int, val pointer: Offset)

@Composable
internal fun TargetCanvas(
    modifier: Modifier,
    store: ConfigStore,
    grid: HoneycombPositions?,
    shown: List<String>,
    rows: Map<String, GestureTargetRow>,
    active: String?,
    vacancy: Int?,
    showVacancies: Boolean,
    right: Boolean,
    viewport: HoneycombViewport,
    choose: (String?, Int?) -> Unit,
    move: (Int, Int) -> Unit,
) {
    val metrics = LocalContext.current.resources.displayMetrics
    val points = remember(grid, shown.size, right, metrics.widthPixels, metrics.heightPixels) {
        grid?.slots?.map { Offset(it.x, it.y) }
            ?: pickerFanCenters(store.preferences(), shown.size, metrics, right)
    }
    val commit by rememberUpdatedState(move)
    val primary = MiuixTheme.colorScheme.primary
    val neutral = MiuixTheme.colorScheme.onSurfaceVariantSummary
    BoxWithConstraints(modifier.clipToBounds()) {
        if (points.isEmpty()) {
            Text("从目录添加目标", Modifier.align(Alignment.Center), color = neutral)
            return@BoxWithConstraints
        }
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val center = Offset(width / 2, height / 2)
        val density = LocalDensity.current
        val maxSize = with(density) { 50.dp.toPx() }
        val extentX = points.maxOf { abs(it.x) }.coerceAtLeast(0.5f)
        val extentY = points.maxOf { abs(it.y) }.coerceAtLeast(0.5f)
        val centers: List<Offset>
        val diameter: Float
        if (grid != null) {
            val pitch = minOf(width / (2 * extentX + 1), height / (2 * extentY + 1)) * viewport.zoom
            centers = points.map { center + viewport.pan + it * pitch }
            diameter = pitch * 0.92f
        } else {
            val spacing = remember(points) {
                points.indices.minOf { i ->
                    points.indices.minOf { j ->
                        if (i == j) Float.MAX_VALUE else (points[i] - points[j]).getDistance()
                    }
                }
            }
            val padding = minOf(maxSize, height * 0.4f, width * 0.4f)
            val scale = minOf((width - padding) / extentX, (height - padding) / extentY)
            val origin = Offset((width + (if (right) 1 else -1) * extentX * scale) / 2,
                (height + extentY * scale) / 2)
            centers = points.map { origin + it * scale }
            diameter = minOf(padding, spacing * scale * 0.95f)
        }
        var drag by remember(shown, grid, right, width, height) { mutableStateOf<FanDrag?>(null) }
        val input = if (grid != null) Modifier.pointerInput(viewport, center) {
            detectTransformGestures { pivot, pan, zoom, _ ->
                viewport.zoomBy(zoom, pivot - center, pan)
            }
        } else Modifier
        val dragInput = Modifier.pointerInput(centers, shown, grid) {
            fun nearest(point: Offset) = centers.indices.minBy { (centers[it] - point).getDistanceSquared() }
            detectDragGesturesAfterLongPress(
                onDragStart = { point ->
                    val index = nearest(point)
                    if ((grid == null || grid.slots[index].owner in shown) && (centers[index] - point).getDistance() <= diameter * 0.7f) {
                        drag = FanDrag(index, index, point)
                    }
                },
                onDrag = { change, _ ->
                    drag = drag?.copy(to = nearest(change.position), pointer = change.position)
                },
                onDragCancel = { drag = null },
                onDragEnd = {
                    drag?.let { if (it.from != it.to && (grid == null || grid.slots[it.to].owner.isEmpty() || grid.slots[it.to].owner in shown)) commit(it.from, it.to) }
                    drag = null
                },
            )
        }
        val moving = drag
        val lift = animateFloatAsState(if (moving == null) 1f else 1.1f, spring(.85f))
        val order = if (moving == null || grid != null) shown else shown.toMutableList().apply {
            add(moving.to, removeAt(moving.from))
        }
        val size = with(density) { diameter.toDp() }
        Box(Modifier.fillMaxSize().then(input).then(dragInput)) {
            centers.forEachIndexed { index, point ->
                val owner = grid?.slots?.get(index)?.owner ?: order[index]
                val hovered = moving?.to == index
                if (owner.isEmpty() && !showVacancies && !hovered) return@forEachIndexed
                if (owner.isNotEmpty() && owner !in shown) return@forEachIndexed
                key(index) {
                    val row = rows[owner]
                    val chosen = owner == active || index == vacancy
                    val highlighted = if (moving != null) hovered else chosen
                    val scale = animateFloatAsState(when {
                        hovered -> 1.08f
                        highlighted -> 1.05f
                        else -> 1f
                    }, spring(.85f))
                    val ring by animateColorAsState(if (highlighted) primary else neutral.copy(alpha = .35f), spring(.9f))
                    val fill by animateColorAsState(when {
                        hovered -> primary.copy(alpha = .28f)
                        highlighted -> primary.copy(alpha = .18f)
                        else -> neutral.copy(alpha = .06f)
                    }, spring(.9f))
                    Box(Modifier.absoluteOffset { (point - Offset(diameter / 2, diameter / 2)).rounded() }
                        .size(size).graphicsLayer {
                            val s = scale.value
                            scaleX = s
                            scaleY = s
                        }
                        .background(fill, CircleShape).border(1.5.dp, ring, CircleShape)
                        .semantics {
                            selected = chosen
                            contentDescription = "位置 ${index + 1}，${row?.label ?: "空位"}"
                        }
                        .clickable { choose(owner.takeIf { it.isNotEmpty() }, index) },
                        contentAlignment = Alignment.Center) {
                        if (row == null) Text("+", color = neutral)
                        else TargetIcon(row, Modifier.fillMaxSize().padding(size * 0.1f))
                    }
                }
            }
            if (moving != null) {
                val movingOwner = grid?.slots?.getOrNull(moving.from)?.owner ?: shown.getOrNull(moving.from)
                val movingRow = movingOwner?.let(rows::get)
                if (movingRow != null) {
                    TargetIcon(movingRow, Modifier.absoluteOffset {
                        (moving.pointer - Offset(diameter / 2, diameter * 1.5f)).rounded()
                    }.size(size).graphicsLayer {
                        val s = lift.value
                        scaleX = s
                        scaleY = s
                    })
                }
            }
        }
    }
}

private fun Offset.rounded() = IntOffset(x.roundToInt(), y.roundToInt())
internal fun resolveHoneycombCell(context: Context, target: AppTarget): Pair<String, Bitmap?> {
    if (target.isBuiltIn) {
        return target.shortcutLabel to drawableToHoneycombBitmap(
            checkNotNull(context.getDrawable(target.builtInIconResource())),
        )
    }
    val manager = context.packageManager
    return if (target.isShortcut) {
        val label = target.shortcutLabel.ifBlank { target.packageName() }
        val icon = try {
            drawableToHoneycombBitmap(ShortcutIconLoader.load(
                context, target.packageName(), target.shortcutId, target.userId,
            ))
        } catch (error: PackageManager.NameNotFoundException) {
            Log.w(TAG, "Shortcut icon package not found: ${target.packageName()}", error)
            null
        } catch (error: SecurityException) {
            Log.w(TAG, "Shortcut icon access denied: ${target.packageName()}", error)
            null
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "Invalid shortcut icon request: ${target.packageName()}", error)
            null
        }
        label to icon
    } else {
        val component = target.componentName()
        if (component == null) return target.packageName() to null
        try {
            val info = manager.getActivityInfo(component, 0)
            val label = info.loadLabel(manager).toString().ifBlank { target.packageName() }
            label to drawableToHoneycombBitmap(info.loadIcon(manager))
        } catch (error: PackageManager.NameNotFoundException) {
            Log.w(TAG, "Activity icon target not found: ${target.packageName()}", error)
            target.packageName() to null
        } catch (error: SecurityException) {
            Log.w(TAG, "Activity icon access denied: ${target.packageName()}", error)
            target.packageName() to null
        }
    }
}

private fun drawableToHoneycombBitmap(drawable: Drawable): Bitmap {
    val width = drawable.intrinsicWidth.coerceIn(1, 192)
    val height = drawable.intrinsicHeight.coerceIn(1, 192)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    drawable.setBounds(0, 0, width, height)
    drawable.draw(canvas)
    return bitmap
}

private const val TAG = "HoneycombLayout"
