package com.leaf.hyperdragshare.gestures.xposed

import android.content.SharedPreferences
import android.util.DisplayMetrics
import androidx.compose.ui.geometry.Offset
import com.leaf.hyperdragshare.gestures.config.ConfigContract as Keys
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import com.leaf.hyperdragshare.gestures.config.FanRowAllocation

internal fun pickerFanCenters(
    prefs: SharedPreferences, count: Int, metrics: DisplayMetrics, right: Boolean,
): List<Offset> {
    if (count == 0) return emptyList()
    val rows = FanRowAllocation.normalize(count,
        prefs.getInt(Keys.KEY_FAN_CUSTOM_INNER_COUNT, Keys.DEFAULT_FAN_CUSTOM_INNER_COUNT),
        prefs.getInt(Keys.KEY_FAN_CUSTOM_MIDDLE_COUNT, Keys.DEFAULT_FAN_CUSTOM_MIDDLE_COUNT))
    val mode = ConfigStore.fanLayoutMode(prefs)
    val percent = prefs.getInt(Keys.KEY_SELECTION_RADIUS_PERCENT, Keys.DEFAULT_SELECTION_RADIUS_PERCENT)
    val icon = prefs.getInt(Keys.KEY_ICON_SIZE_DP, Keys.DEFAULT_ICON_SIZE_DP) * metrics.density
    val radius = GestureGeometry.effectiveRadius(count,
        minOf(metrics.widthPixels, metrics.heightPixels) * percent / 100f,
        icon, 6f * metrics.density, mode, rows[2], rows[1], rows[0])
    val corner = if (right) GestureGeometry.Corner.RIGHT else GestureGeometry.Corner.LEFT
    val layout = GestureGeometry.fanLayout(corner, count, metrics.widthPixels, metrics.heightPixels,
        radius, mode, rows[2], rows[1], rows[0])
    val origin = Offset(if (right) metrics.widthPixels.toFloat() else 0f, metrics.heightPixels.toFloat())
    return List(count) { Offset(layout.centerX[it], layout.centerY[it]) - origin }
}
