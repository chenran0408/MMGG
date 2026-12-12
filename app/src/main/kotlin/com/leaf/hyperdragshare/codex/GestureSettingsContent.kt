package com.leaf.hyperdragshare.codex

import android.content.Context
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leaf.hyperdragshare.gestures.config.ConfigContract as C
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.util.Locale

/** Register Hyper gesture/freeform settings for the shared searchable settings catalog. */
@Composable
internal fun gestureSettingEntries(
    context: Context,
    onManageTargets: (String) -> Unit,
    previewPageActive: Boolean = false,
    gesturesEnabled: Boolean = true,
): List<SettingEntry> {
    val store = remember(context) { ConfigStore(context) }
    val prefs = remember(store) { store.preferences() }
    val revision = remember(store) { mutableIntStateOf(0) }
    val localValues = remember(store) { mutableStateMapOf<String, Any>() }
    val sliderPreviewValues = remember(store) { mutableStateMapOf<String, Float>() }
    val previewOverlay = remember(context.applicationContext) {
        BottomCornerPreviewOverlay(context.applicationContext)
    }
    var previewVisible by remember(previewOverlay) { mutableStateOf(false) }
    val stopPreview: () -> Unit = {
        previewOverlay.stop()
        previewVisible = false
    }
    val previewLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(previewOverlay, previewLifecycleOwner, previewPageActive, gesturesEnabled) {
        val dispose = observePreviewStops(previewLifecycleOwner, stopPreview)
        onDispose { dispose() }
    }
    val scheme = MiuixTheme.colorScheme
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val bottomOrientationKey = if (landscape) C.KEY_BOTTOM_LANDSCAPE_ENABLED else C.KEY_BOTTOM_PORTRAIT_ENABLED
    val bottomOrientationDefault = if (landscape) C.DEFAULT_BOTTOM_LANDSCAPE_ENABLED else C.DEFAULT_BOTTOM_PORTRAIT_ENABLED
    fun previewData() = BottomCornerPreviewOverlay.PreviewData(
        hotWidthPercent = (sliderPreviewValues[C.KEY_HOT_WIDTH_PERCENT]
            ?: ((localValues[C.KEY_HOT_WIDTH_PERCENT] as? Int)
                ?: prefs.getInt(C.KEY_HOT_WIDTH_PERCENT, C.DEFAULT_HOT_WIDTH_PERCENT)).toFloat()).toInt(),
        hotHeightPercent = (sliderPreviewValues[C.KEY_HOT_HEIGHT_PERCENT]
            ?: ((localValues[C.KEY_HOT_HEIGHT_PERCENT] as? Int)
                ?: prefs.getInt(C.KEY_HOT_HEIGHT_PERCENT, C.DEFAULT_HOT_HEIGHT_PERCENT)).toFloat()).toInt(),
        bottomGapDp = (sliderPreviewValues[C.KEY_HOT_BOTTOM_GAP_DP]
            ?: ((localValues[C.KEY_HOT_BOTTOM_GAP_DP] as? Int)
                ?: prefs.getInt(C.KEY_HOT_BOTTOM_GAP_DP, C.DEFAULT_HOT_BOTTOM_GAP_DP)).toFloat()).toInt(),
        fanDistancePercent = (sliderPreviewValues[C.KEY_TRIGGER_PERCENT]
            ?: ((localValues[C.KEY_TRIGGER_PERCENT] as? Int)
                ?: prefs.getInt(C.KEY_TRIGGER_PERCENT, C.DEFAULT_TRIGGER_PERCENT)).toFloat()).toInt(),
        leftCornerEnabled = ((localValues[C.KEY_BOTTOM_LEFT_ENABLED] as? Boolean)
            ?: prefs.getBoolean(C.KEY_BOTTOM_LEFT_ENABLED, C.DEFAULT_BOTTOM_LEFT_ENABLED))
            && ((localValues[bottomOrientationKey] as? Boolean)
                ?: prefs.getBoolean(bottomOrientationKey, bottomOrientationDefault)),
        rightCornerEnabled = ((localValues[C.KEY_BOTTOM_RIGHT_ENABLED] as? Boolean)
            ?: prefs.getBoolean(C.KEY_BOTTOM_RIGHT_ENABLED, C.DEFAULT_BOTTOM_RIGHT_ENABLED))
            && ((localValues[bottomOrientationKey] as? Boolean)
                ?: prefs.getBoolean(bottomOrientationKey, bottomOrientationDefault)),
        primaryColor = scheme.primary.toArgb(),
        surfaceColor = scheme.surfaceContainer.toArgb(),
        textColor = scheme.onSurface.toArgb(),
        mutedColor = scheme.onSurfaceVariantSummary.toArgb(),
    )
    if (previewVisible) previewOverlay.update(previewData())
    val startPreview: () -> Unit = {
        if (previewPageActive && previewOverlay.show(previewData())) previewVisible = true
        else Toast.makeText(context, "请先允许 MMGG 显示悬浮窗，再开始屏幕预览。", Toast.LENGTH_LONG).show()
    }
    val hasHoneycombTargets = remember(prefs.getString(C.KEY_HONEYCOMB_COMPONENTS, "[]")) {
        store.getHoneycombTargets().isNotEmpty()
    }
    val entries = mutableListOf<SettingEntry>()
    var currentModule = SettingModule.GESTURES
    var currentGroup = "总开关与通用"

    fun dependencies(key: String): List<String> {
        if (currentModule == SettingModule.GENERAL || key == C.KEY_ENABLED) return emptyList()
        val result = mutableListOf<String>()
        if (currentModule == SettingModule.GESTURES) result += C.KEY_ENABLED
        when {
            key.startsWith("honeycomb_") && key != C.KEY_HONEYCOMB_ENABLED -> result += C.KEY_HONEYCOMB_ENABLED
            else -> result += secondStageRequirements(key)
        }
        if (currentModule == SettingModule.FREEFORM) {
            when (key) {
                C.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED, C.KEY_OUTSIDE_ENABLED -> Unit
                C.KEY_MINI_MEDIA_AUTO_MUTE -> result += C.KEY_MINI_MEDIA_CONTROLS_ENABLED
                C.KEY_CUSTOM_WINDOW_PORTRAIT_ENABLED,
                C.KEY_CUSTOM_WINDOW_LANDSCAPE_ENABLED -> result += C.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED
                C.KEY_PORTRAIT_PROPORTIONAL_SIZE_ENABLED,
                C.KEY_WIDTH_PERCENT, C.KEY_HEIGHT_PERCENT, C.KEY_POSITION_X, C.KEY_POSITION_Y,
                C.KEY_PORTRAIT_NATIVE_SCALE_PERCENT -> {
                    result += C.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED
                    result += C.KEY_CUSTOM_WINDOW_PORTRAIT_ENABLED
                }
                C.KEY_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED,
                C.KEY_LANDSCAPE_WIDTH_PERCENT, C.KEY_LANDSCAPE_HEIGHT_PERCENT,
                C.KEY_LANDSCAPE_POSITION_X, C.KEY_LANDSCAPE_POSITION_Y,
                C.KEY_LANDSCAPE_NATIVE_SCALE_PERCENT -> {
                    result += C.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED
                    result += C.KEY_CUSTOM_WINDOW_LANDSCAPE_ENABLED
                }
                C.KEY_OUTSIDE_PORTRAIT_ENABLED, C.KEY_OUTSIDE_LANDSCAPE_ENABLED,
                C.KEY_OUTSIDE_SINGLE_ACTION, C.KEY_OUTSIDE_DOUBLE_ACTION,
                C.KEY_OUTSIDE_TAP_WINDOW_MS -> result += C.KEY_OUTSIDE_ENABLED
            }
        }
        if (currentGroup == "布局动效") {
            when {
                key.startsWith("bottom_") && key != C.KEY_BOTTOM_TRIGGER_HAPTIC ->
                    result += C.KEY_FAN_ANIMATIONS_ENABLED
                key.startsWith("fan_") && key != C.KEY_FAN_ANIMATIONS_ENABLED && key != C.KEY_FAN_SHADOW ->
                    result += C.KEY_FAN_ANIMATIONS_ENABLED
            }
        }
        return result.distinct()
    }

    fun dependencyDefault(key: String): Boolean = when (key) {
        C.KEY_ENABLED -> C.DEFAULT_ENABLED
        C.KEY_HONEYCOMB_ENABLED -> C.DEFAULT_HONEYCOMB_ENABLED
        C.KEY_HONEYCOMB_LANDSCAPE_ENABLED -> C.DEFAULT_HONEYCOMB_LANDSCAPE_ENABLED
        C.KEY_BOTTOM_PORTRAIT_ENABLED -> C.DEFAULT_BOTTOM_PORTRAIT_ENABLED
        C.KEY_BOTTOM_LANDSCAPE_ENABLED -> C.DEFAULT_BOTTOM_LANDSCAPE_ENABLED
        C.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED -> C.DEFAULT_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED
        C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED -> C.DEFAULT_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED
        C.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED -> C.DEFAULT_CUSTOM_WINDOW_BOUNDS_ENABLED
        C.KEY_CUSTOM_WINDOW_PORTRAIT_ENABLED -> C.DEFAULT_CUSTOM_WINDOW_PORTRAIT_ENABLED
        C.KEY_CUSTOM_WINDOW_LANDSCAPE_ENABLED -> C.DEFAULT_CUSTOM_WINDOW_LANDSCAPE_ENABLED
        C.KEY_OUTSIDE_ENABLED -> C.DEFAULT_OUTSIDE_ENABLED
        C.KEY_FAN_ANIMATIONS_ENABLED -> C.DEFAULT_FAN_ANIMATIONS_ENABLED
        else -> false
    }

    fun dependencySummary(missing: String?): String? = missing?.let { key ->
            when (key) {
                C.KEY_ENABLED -> "通用设置中的手势增强总开关"
                C.KEY_HONEYCOMB_ENABLED -> "蜂巢布局中的「启用蜂巢」"
                C.KEY_HONEYCOMB_LANDSCAPE_ENABLED -> "蜂巢布局中的「横屏蜂巢」"
                C.KEY_BOTTOM_PORTRAIT_ENABLED -> "竖屏底角手势"
                C.KEY_BOTTOM_LANDSCAPE_ENABLED -> "横屏底角手势"
                C.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED -> "竖屏二段蜂巢"
                C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED -> "横屏二段蜂巢"
                C.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED -> "启用自定义窗体尺寸"
                C.KEY_CUSTOM_WINDOW_PORTRAIT_ENABLED -> "启用竖屏自定义尺寸"
                C.KEY_CUSTOM_WINDOW_LANDSCAPE_ENABLED -> "启用横屏自定义尺寸"
                C.KEY_OUTSIDE_ENABLED -> "启用窗外点击"
                C.KEY_MINI_MEDIA_CONTROLS_ENABLED -> "迷你小窗媒体控件"
                C.KEY_FAN_ANIMATIONS_ENABLED -> "启用扇形动效"
                else -> key
            }
        }?.let { "需先启用：$it" }

    fun keywords(group: String, title: String, summary: String): String = buildString {
        append(title).append(' ').append(summary)
        when {
            group.contains("底角") || group.contains("扇形") || group == "高级设置" ||
                title.contains("扇形") || summary.contains("扇形") || title.contains("底角") -> append(" 扇形 底角 上滑 角落")
            group.contains("蜂巢") || title.contains("蜂巢") || summary.contains("蜂巢") -> append(" 蜂巢 蜂窝 网格")
            group.contains("小窗") || group.contains("窗体") -> append(" 悬浮窗 小窗 窗口")
        }
    }

    fun register(
        id: String,
        title: String,
        summary: String,
        icon: ImageVector = settingGroupIcon(currentModule, currentGroup),
        open: (() -> Unit)? = null,
        draw: @Composable (Boolean) -> Unit,
    ) {
        val required = dependencies(id)
        revision.intValue
        val missing = required.firstOrNull {
            if (it == C.KEY_ENABLED) !gesturesEnabled
            else !((localValues[it] as? Boolean) ?: prefs.getBoolean(it, dependencyDefault(it)))
        }
        val prerequisite = dependencySummary(missing) ?: honeycombTargetHint(id, hasHoneycombTargets)
        entries += SettingEntry(
            id = id,
            title = title,
            module = currentModule,
            group = currentGroup,
            summary = summary,
            keywords = keywords(currentGroup, title, summary),
            icon = icon,
            enabled = prerequisite == null,
            prerequisite = prerequisite,
            open = open,
            content = draw,
        )
    }

    fun bool(title: String, summary: String, key: String, default: Boolean) {
        register(key, title, summary) { enabled ->
            GestureBooleanPreference(context, store, prefs, localValues, revision, key, title, summary, default, enabled)
        }
    }

    fun chooser(
        title: String,
        options: List<String>,
        key: String,
        default: Int,
        booleanValue: Boolean = false,
        values: List<Int> = options.indices.toList(),
    ) {
        register(key, title, options.joinToString("、")) { enabled ->
            GestureChooserPreference(context, store, prefs, localValues, key, title, options, default, booleanValue, values, enabled)
        }
    }

    fun slider(title: String, key: String, min: Int, max: Int, suffix: String, speedMultiplier: Boolean = false) {
        register(key, title, if (speedMultiplier) "调整任务拖动速度" else "范围 $min–$max$suffix") { enabled ->
            GestureSliderPreference(context, store, prefs, localValues, sliderPreviewValues,
                revision, key, title, min, max, suffix, speedMultiplier, enabled)
        }
    }

    fun targetAction(id: String, title: String, summary: String, target: String) {
        val open = { onManageTargets(target) }
        register(id, title, summary, MiuixIcons.Symbol.GridView.toImageVector(), open) { enabled ->
            GestureActionPreference(title, summary, enabled, open)
        }
    }

    fun addUtilityEntries() {
    currentModule = SettingModule.GENERAL
    currentGroup = "工具与诊断"
        val resetTitle = "恢复手势与小窗参数"
        val resetSummary = "恢复手势和小窗参数；保留已选应用、排序与快捷方式"
        entries += SettingEntry(
            id = "gesture_reset_tuning", title = resetTitle,
            module = currentModule, group = currentGroup,
            summary = resetSummary,
            keywords = "重置 默认 恢复",
            icon = MiuixIcons.Symbol.Refresh.toImageVector(),
            content = { enabled -> GestureResetPreference(context, store, localValues, revision, resetTitle, resetSummary, enabled) },
        )
    }

    currentModule = SettingModule.GESTURES
    currentGroup = "总开关与通用"
    bool("触发震动", "手势成功触发时反馈", C.KEY_HAPTIC, C.DEFAULT_HAPTIC)
    bool("隐藏最近任务清理按钮", "仅在支持此功能的小米系统桌面或 HyperOS 4 系统界面生效",
        C.KEY_HIDE_SYSTEM_RECENTS_CLEAR, C.DEFAULT_HIDE_SYSTEM_RECENTS_CLEAR)
    bool("显示当前应用名称", "手势选择过程中显示应用名称", C.KEY_SHOW_SELECTED_APP_NAME, C.DEFAULT_SHOW_SELECTED_APP_NAME)
    bool("更多应用增强面板", "使用网格、字母索引和颜色筛选。关闭后使用搜索列表。", C.KEY_MORE_APPS_ENHANCED, C.DEFAULT_MORE_APPS_ENHANCED)
    bool("强制圆形图标", "将目标图标裁切为圆形", C.KEY_FORCE_CIRCULAR_ICONS, C.DEFAULT_FORCE_CIRCULAR_ICONS)
    chooser("图标旋转形变", listOf("关闭", "轻微", "标准", "明显"), C.KEY_SELECTION_TRANSFORM_LEVEL, C.DEFAULT_SELECTION_TRANSFORM_LEVEL)
    currentGroup = "底角触发"
    bool("左底角触发", "启用屏幕左下角的底角手势", C.KEY_BOTTOM_LEFT_ENABLED, C.DEFAULT_BOTTOM_LEFT_ENABLED)
    bool("右底角触发", "启用屏幕右下角的底角手势", C.KEY_BOTTOM_RIGHT_ENABLED, C.DEFAULT_BOTTOM_RIGHT_ENABLED)
    bool("竖屏底角手势", "启用竖屏底部触发", C.KEY_BOTTOM_PORTRAIT_ENABLED, C.DEFAULT_BOTTOM_PORTRAIT_ENABLED)
    bool("横屏底角手势", "启用横屏底部触发", C.KEY_BOTTOM_LANDSCAPE_ENABLED, C.DEFAULT_BOTTOM_LANDSCAPE_ENABLED)
    bool("竖屏二段蜂巢", "底角扇形外继续上滑打开蜂巢", C.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED, C.DEFAULT_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED)
    bool("横屏二段蜂巢", "需在蜂巢布局开启横屏蜂巢，底角扇形外继续上滑打开", C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED, C.DEFAULT_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED)
    currentGroup = "动作与目标"
    bool("竖屏扇形全屏启动", "第一段手势启动应用", C.KEY_BOTTOM_PORTRAIT_FULLSCREEN, C.DEFAULT_BOTTOM_PORTRAIT_FULLSCREEN)
    bool("横屏扇形全屏启动", "第一段手势启动应用", C.KEY_BOTTOM_LANDSCAPE_FULLSCREEN, C.DEFAULT_BOTTOM_LANDSCAPE_FULLSCREEN)
    bool("竖屏蜂巢以小窗启动", "第二段手势启动应用", C.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM, C.DEFAULT_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM)
    bool("横屏蜂巢以小窗启动", "第二段手势启动应用", C.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM, C.DEFAULT_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM)
    currentGroup = "底角触发"
    slider("触发区宽度", C.KEY_HOT_WIDTH_PERCENT, 5, 20, "%")
    slider("触发区高度", C.KEY_HOT_HEIGHT_PERCENT, 3, C.MAX_HOT_HEIGHT_PERCENT, "%")
    slider("触发区距屏幕底边", C.KEY_HOT_BOTTOM_GAP_DP,
        C.MIN_HOT_BOTTOM_GAP_DP, C.MAX_HOT_BOTTOM_GAP_DP, " dp")
    slider("一段扇形距离", C.KEY_TRIGGER_PERCENT, 6, 24, "%")
    register("bottom_corner_preview", "触发范围预览", "实时查看底角触发范围与扇形距离", MiuixIcons.Symbol.Info.toImageVector()) { enabled ->
        BottomCornerTriggerPreview(
            visible = previewVisible,
            enabled = previewPageActive && enabled,
            onStart = startPreview,
            onStop = stopPreview,
        )
    }
    slider("蜂巢停顿时间", C.KEY_BOTTOM_HONEYCOMB_SETTLE_MS, C.MIN_BOTTOM_HONEYCOMB_SETTLE_MS, C.MAX_BOTTOM_HONEYCOMB_SETTLE_MS, " ms")
    slider("图标选择距离", C.KEY_SELECTION_RADIUS_PERCENT, C.MIN_SELECTION_RADIUS_PERCENT, C.MAX_SELECTION_RADIUS_PERCENT, "%")
    currentGroup = "高级设置"
    slider("图标大小", C.KEY_ICON_SIZE_DP, C.MIN_ICON_SIZE_DP, C.MAX_ICON_SIZE_DP, " dp")
    slider("扇形目标上限", C.KEY_FAN_MAX_TARGETS, C.MIN_FAN_MAX_TARGETS, C.MAX_FAN_MAX_TARGETS, " 个")
    chooser("扇形排列", listOf("智能排布", "自定义排数"), C.KEY_FAN_LAYOUT_MODE, C.DEFAULT_FAN_LAYOUT_MODE, values = listOf(C.FAN_LAYOUT_SMART, C.FAN_LAYOUT_CUSTOM))
    slider("内排数量", C.KEY_FAN_CUSTOM_INNER_COUNT, C.MIN_FAN_CUSTOM_ROW_COUNT, C.MAX_FAN_CUSTOM_INNER_COUNT, " 个")
    slider("中排数量", C.KEY_FAN_CUSTOM_MIDDLE_COUNT, C.MIN_FAN_CUSTOM_ROW_COUNT, C.MAX_FAN_CUSTOM_MIDDLE_COUNT, " 个")
    currentGroup = "蜂巢布局"
    bool("启用蜂巢", "底角第二段使用", C.KEY_HONEYCOMB_ENABLED, C.DEFAULT_HONEYCOMB_ENABLED)
    bool("横屏蜂巢", "允许横屏打开蜂巢", C.KEY_HONEYCOMB_LANDSCAPE_ENABLED, C.DEFAULT_HONEYCOMB_LANDSCAPE_ENABLED)
    chooser("操作方式", listOf("浏览模式", "按住滑选"), C.KEY_HONEYCOMB_MODE, C.DEFAULT_HONEYCOMB_MODE)
    bool("空白处点击关闭", "点击蜂巢空白区域时收起", C.KEY_HONEYCOMB_EMPTY_TAP_CLOSE, C.DEFAULT_HONEYCOMB_EMPTY_TAP_CLOSE)
    bool("跟随手指", "蜂巢中心跟随触点", C.KEY_HONEYCOMB_FOLLOW_FINGER, C.DEFAULT_HONEYCOMB_FOLLOW_FINGER)
    slider("固定水平位置", C.KEY_HONEYCOMB_FIXED_X_PERCENT, 0, 100, "%")
    slider("固定垂直位置", C.KEY_HONEYCOMB_FIXED_Y_PERCENT, 0, 100, "%")
    slider("应用数量上限", C.KEY_HONEYCOMB_MAX_TARGETS, C.MIN_HONEYCOMB_MAX_TARGETS, C.MAX_HONEYCOMB_MAX_TARGETS, " 个")
    slider("基础图标大小", C.KEY_HONEYCOMB_ICON_SIZE_DP, C.MIN_HONEYCOMB_ICON_SIZE_DP, C.MAX_HONEYCOMB_ICON_SIZE_DP, " dp")
    slider("蜂巢圆盘大小", C.KEY_HONEYCOMB_DISC_SIZE_PERCENT, C.MIN_HONEYCOMB_DISC_SIZE_PERCENT, C.MAX_HONEYCOMB_DISC_SIZE_PERCENT, "%")
    slider("蜂巢间距", C.KEY_HONEYCOMB_SPACING_DP, C.MIN_HONEYCOMB_SPACING_DP, C.MAX_HONEYCOMB_SPACING_DP, " dp")
    bool("显示当前应用名称", "按住滑选时固定显示在圆盘上方", C.KEY_HONEYCOMB_SHOW_SELECTED_NAME, C.DEFAULT_HONEYCOMB_SHOW_SELECTED_NAME)
    chooser("背景样式", listOf("系统壁纸模糊", "纯黑"), C.KEY_HONEYCOMB_BACKGROUND_STYLE, C.DEFAULT_HONEYCOMB_BACKGROUND_STYLE, values = listOf(C.HONEYCOMB_BACKGROUND_BLUR, C.HONEYCOMB_BACKGROUND_BLACK))
    slider("壁纸模糊强度", C.KEY_HONEYCOMB_BLUR_DP, 0, 60, " dp")
    slider("壁纸压暗", C.KEY_HONEYCOMB_DIM_PERCENT, 0, 60, "%")
    bool("使用当前应用背景色", "独立的纯色背景", C.KEY_HONEYCOMB_APP_BACKGROUND_ENABLED, C.DEFAULT_HONEYCOMB_APP_BACKGROUND_ENABLED)
    bool("实时模糊当前界面", "优先使用实时界面模糊背景", C.KEY_HONEYCOMB_LIVE_BLUR_ENABLED, C.DEFAULT_HONEYCOMB_LIVE_BLUR_ENABLED)
    slider("界面模糊强度", C.KEY_HONEYCOMB_LIVE_BLUR_DP, 0, 60, " dp")
    slider("界面模糊压暗", C.KEY_HONEYCOMB_BACKGROUND_DIM_PERCENT, 0, 60, "%")
    chooser("蜂巢动画速度", listOf("很快", "较快", "标准", "柔和", "慢速"), C.KEY_HONEYCOMB_ANIMATION_SPEED, C.DEFAULT_HONEYCOMB_ANIMATION_SPEED)
    chooser("惯性强度", listOf("低", "中", "高"), C.KEY_HONEYCOMB_INERTIA, C.DEFAULT_HONEYCOMB_INERTIA)
    slider("中心凸起", C.KEY_HONEYCOMB_CENTER_SCALE, C.MIN_HONEYCOMB_CENTER_SCALE, C.MAX_HONEYCOMB_CENTER_SCALE, "%")
    slider("边缘缩小", C.KEY_HONEYCOMB_EDGE_SCALE, C.MIN_HONEYCOMB_EDGE_SCALE, C.MAX_HONEYCOMB_EDGE_SCALE, "%")
    slider("选中放大", C.KEY_HONEYCOMB_SELECTION_SCALE, C.MIN_HONEYCOMB_SELECTION_SCALE, C.MAX_HONEYCOMB_SELECTION_SCALE, "%")
    bool("中心展开系统动画", "展开时从屏幕中心缩放", C.KEY_HONEYCOMB_CENTERED_SYSTEM_ANIMATION, C.DEFAULT_HONEYCOMB_CENTERED_SYSTEM_ANIMATION)
    currentGroup = "布局动效"
    bool("底角扇形动效", "图标呼出、选择放大并回弹", C.KEY_FAN_ANIMATIONS_ENABLED, C.DEFAULT_FAN_ANIMATIONS_ENABLED)
    bool("扇形背景阴影", "呼出时显示扇形区域的渐变暗影", C.KEY_FAN_SHADOW, C.DEFAULT_FAN_SHADOW)
    slider("底角动画速度", C.KEY_BOTTOM_ANIMATION_SPEED, C.MIN_FAN_ANIMATION_SPEED, C.MAX_FAN_ANIMATION_SPEED, "%")
    bool("底角上滑触发震动", "关闭后只取消呼出时震动，选择反馈保留", C.KEY_BOTTOM_TRIGGER_HAPTIC, C.DEFAULT_BOTTOM_TRIGGER_HAPTIC)
    slider("扇形图标呼出幅度", C.KEY_FAN_REVEAL_AMOUNT, C.MIN_FAN_REVEAL_AMOUNT, C.MAX_FAN_REVEAL_AMOUNT, "%")
    slider("扇形图标旋转幅度", C.KEY_FAN_ROTATION_DEGREES, C.MIN_FAN_ROTATION_DEGREES, C.MAX_FAN_ROTATION_DEGREES, "°")
    slider("扇形应用选择放大", C.KEY_FAN_SELECTION_SCALE_PERCENT, C.MIN_FAN_SELECTION_SCALE_PERCENT, C.MAX_FAN_SELECTION_SCALE_PERCENT, "%")
    bool("扇形应用选择蓝色圈", "显示选中应用的圆圈反馈", C.KEY_FAN_SELECTION_RING, C.DEFAULT_FAN_SELECTION_RING)
    currentModule = SettingModule.FREEFORM
    currentGroup = "系统小窗扩展"
    bool("通知栏小窗启动", "将系统已有的通知栏小窗入口按小窗方式启动；默认关闭", C.KEY_NOTIFICATION_FREEFORM_ENABLED, C.DEFAULT_NOTIFICATION_FREEFORM_ENABLED)
    bool("迷你小窗媒体控件", "在迷你小窗旁显示播放控制；默认关闭", C.KEY_MINI_MEDIA_CONTROLS_ENABLED, C.DEFAULT_MINI_MEDIA_CONTROLS_ENABLED)
    bool("迷你小窗自动静音", "需要先启用媒体控件；默认关闭", C.KEY_MINI_MEDIA_AUTO_MUTE, C.DEFAULT_MINI_MEDIA_AUTO_MUTE)
    bool("移除小窗黑名单", "允许系统黑名单中的应用使用小窗；谨慎开启", C.KEY_REMOVE_FREEFORM_BLACKLIST, C.DEFAULT_REMOVE_FREEFORM_BLACKLIST)
    bool("放宽小窗数量限制", "移除系统的小窗数量上限；谨慎开启", C.KEY_REMOVE_FREEFORM_COUNT_LIMIT, C.DEFAULT_REMOVE_FREEFORM_COUNT_LIMIT)
    currentGroup = "启动行为"
    bool("启用自定义窗体尺寸", "控制竖屏与横屏小窗", C.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED, C.DEFAULT_CUSTOM_WINDOW_BOUNDS_ENABLED)
    bool("竖屏自定义尺寸", "使用竖屏单独配置", C.KEY_CUSTOM_WINDOW_PORTRAIT_ENABLED, C.DEFAULT_CUSTOM_WINDOW_PORTRAIT_ENABLED)
    bool("横屏自定义尺寸", "使用横屏单独配置", C.KEY_CUSTOM_WINDOW_LANDSCAPE_ENABLED, C.DEFAULT_CUSTOM_WINDOW_LANDSCAPE_ENABLED)
    currentGroup = "窗体布局"
    bool("竖屏跟随系统原生尺寸", "按系统默认尺寸比例调整", C.KEY_PORTRAIT_PROPORTIONAL_SIZE_ENABLED, C.DEFAULT_PORTRAIT_PROPORTIONAL_SIZE_ENABLED)
    slider("竖屏宽度", C.KEY_WIDTH_PERCENT, 40, 90, "%")
    slider("竖屏高度", C.KEY_HEIGHT_PERCENT, 35, 85, "%")
    slider("竖屏水平位置", C.KEY_POSITION_X, 0, 100, "%")
    slider("竖屏垂直位置", C.KEY_POSITION_Y, 0, 100, "%")
    slider("竖屏原生缩放", C.KEY_PORTRAIT_NATIVE_SCALE_PERCENT, C.MIN_NATIVE_WINDOW_SCALE_PERCENT, C.MAX_NATIVE_WINDOW_SCALE_PERCENT, "%")
    bool("横屏跟随系统原生尺寸", "按系统默认尺寸比例调整", C.KEY_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED, C.DEFAULT_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED)
    slider("横屏宽度", C.KEY_LANDSCAPE_WIDTH_PERCENT, C.MIN_LANDSCAPE_WIDTH_PERCENT, C.MAX_LANDSCAPE_WIDTH_PERCENT, "%")
    slider("横屏高度", C.KEY_LANDSCAPE_HEIGHT_PERCENT, 35, 85, "%")
    slider("横屏水平位置", C.KEY_LANDSCAPE_POSITION_X, 0, 100, "%")
    slider("横屏垂直位置", C.KEY_LANDSCAPE_POSITION_Y, 0, 100, "%")
    slider("横屏原生缩放", C.KEY_LANDSCAPE_NATIVE_SCALE_PERCENT, C.MIN_NATIVE_WINDOW_SCALE_PERCENT, C.MAX_NATIVE_WINDOW_SCALE_PERCENT, "%")
    currentGroup = "窗外操作"
    bool("启用窗外点击", "开启后可用窗外单击、双击或长按控制小窗", C.KEY_OUTSIDE_ENABLED, C.DEFAULT_OUTSIDE_ENABLED)
    bool("竖屏窗外点击", "竖屏时生效", C.KEY_OUTSIDE_PORTRAIT_ENABLED, C.DEFAULT_OUTSIDE_PORTRAIT_ENABLED)
    bool("横屏窗外点击", "横屏时生效", C.KEY_OUTSIDE_LANDSCAPE_ENABLED, C.DEFAULT_OUTSIDE_LANDSCAPE_ENABLED)
    chooser("窗外单击", listOf("无操作", "关闭小窗", "挂起到右上角", "全屏", "小窗贴边"), C.KEY_OUTSIDE_SINGLE_ACTION, C.DEFAULT_OUTSIDE_SINGLE_ACTION)
    chooser("窗外双击", listOf("无操作", "关闭小窗", "挂起到右上角", "全屏", "小窗贴边"), C.KEY_OUTSIDE_DOUBLE_ACTION, C.DEFAULT_OUTSIDE_DOUBLE_ACTION)
    chooser("窗外长按", listOf("无操作", "关闭小窗", "挂起到右上角", "全屏", "小窗贴边"), C.KEY_OUTSIDE_LONG_ACTION, C.DEFAULT_OUTSIDE_LONG_ACTION)
    slider("单双击判定时间", C.KEY_OUTSIDE_TAP_WINDOW_MS, C.MIN_OUTSIDE_TAP_WINDOW_MS, C.MAX_OUTSIDE_TAP_WINDOW_MS, " ms")

    currentModule = SettingModule.GESTURES
    currentGroup = "动作与目标"
    targetAction("bottom_targets", "底角应用与快捷方式", "选择底角扇形可打开的应用和快捷方式", "bottom")
    targetAction("honeycomb_targets", "蜂巢应用与快捷方式", "选择蜂巢可打开的应用和快捷方式", "honeycomb")
    addUtilityEntries()
    return entries
}

@Composable
private fun GestureBooleanPreference(
    context: Context,
    store: ConfigStore,
    prefs: android.content.SharedPreferences,
    localValues: MutableMap<String, Any>,
    revision: MutableIntState,
    key: String,
    title: String,
    summary: String,
    default: Boolean,
    enabled: Boolean,
) {
    val pending = LocalGesturesRestartPending.current
    revision.intValue
    val checked = (localValues[key] as? Boolean) ?: when (key) {
        C.KEY_BOTTOM_TRIGGER_HAPTIC -> ConfigStore.bottomTriggerHaptic(prefs)
        else -> prefs.getBoolean(key, default)
    }
    SwitchPreference(
        title = title,
        summary = summary,
        enabled = enabled,
        checked = checked,
        onCheckedChange = { value ->
            localValues[key] = value
            saveGestureBooleanSetting(context, store, key, value, pending)
        },
    )
}

@Composable
private fun GestureChooserPreference(
    context: Context,
    store: ConfigStore,
    prefs: android.content.SharedPreferences,
    localValues: MutableMap<String, Any>,
    key: String,
    title: String,
    options: List<String>,
    default: Int,
    booleanValue: Boolean,
    values: List<Int>,
    enabled: Boolean,
) {
    val pending = LocalGesturesRestartPending.current
    val stored = if (booleanValue) {
        if ((localValues[key] as? Boolean) ?: prefs.getBoolean(key, default != 0)) 1 else 0
    } else (localValues[key] as? Int) ?: if (key == C.KEY_FAN_LAYOUT_MODE) ConfigStore.fanLayoutMode(prefs) else prefs.getInt(key, default)
    val selected = values.indexOf(stored).let { if (it < 0) 0 else it }
    OverlayDropdownPreference(
        title = title,
        items = options,
        selectedIndex = selected.coerceIn(options.indices),
        enabled = enabled,
        onSelectedIndexChange = { index ->
            val value = values[index]
            if (booleanValue) {
                localValues[key] = value != 0
                saveGestureBooleanSetting(context, store, key, value != 0, pending)
            } else {
                localValues[key] = value
                saveGestureIntegerSetting(context, store, key, value, pending)
            }
        },
    )
}

@Composable
private fun GestureSliderPreference(
    context: Context,
    store: ConfigStore,
    prefs: android.content.SharedPreferences,
    localValues: MutableMap<String, Any>,
    previewValues: MutableMap<String, Float>,
    revision: MutableIntState,
    key: String,
    title: String,
    min: Int,
    max: Int,
    suffix: String,
    speedMultiplier: Boolean,
    enabled: Boolean,
) {
    val pending = LocalGesturesRestartPending.current
    val currentRevision = revision.intValue
    var value by remember(key, currentRevision) {
        val stored = (localValues[key] as? Int) ?: when (key) {
            C.KEY_BOTTOM_ANIMATION_SPEED -> ConfigStore.bottomAnimationSpeed(prefs)
            else -> prefs.getInt(key, gestureSettingDefault(key, min))
        }
        mutableFloatStateOf(stored.coerceIn(min, max).toFloat())
    }
    DisposableEffect(key, previewValues) {
        onDispose { previewValues.remove(key) }
    }
    val customRow = key == C.KEY_FAN_CUSTOM_INNER_COUNT || key == C.KEY_FAN_CUSTOM_MIDDLE_COUNT
    val smart = customRow && ((localValues[C.KEY_FAN_LAYOUT_MODE] as? Int)
        ?: ConfigStore.fanLayoutMode(prefs)) == C.FAN_LAYOUT_SMART
    SliderPreference(
        title = title,
        summary = when {
            smart -> "切换到自定义排数后生效"
            key == C.KEY_HONEYCOMB_FIXED_X_PERCENT || key == C.KEY_HONEYCOMB_FIXED_Y_PERCENT ->
                "开启跟手后，仅在无法定位触点时使用此坐标"
            else -> null
        },
        enabled = enabled,
        value = value,
        valueText = if (speedMultiplier) String.format(Locale.CHINA, "%.1f×", value / 100f)
            else "${value.toInt()}$suffix",
        valueRange = min.toFloat()..max.toFloat(),
        steps = (max - min - 1).coerceAtLeast(0),
        onValueChange = {
            value = it
            previewValues[key] = it
        },
        onValueChangeFinished = {
            localValues[key] = value.toInt()
            saveGestureIntegerSetting(context, store, key, value.toInt(), pending)
            previewValues.remove(key)
        },
    )
}

@Composable
private fun BottomCornerTriggerPreview(
    visible: Boolean,
    enabled: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(end = 12.dp, top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("屏幕实时预览", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
        Text(
            "显示底角触发范围和菜单位置；叠加层不会拦截触摸，菜单仅作示意。",
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        TextButton(
            text = if (visible) "结束屏幕预览" else "开始屏幕预览",
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary(),
            enabled = enabled,
            onClick = if (visible) onStop else onStart,
        )
    }
}

internal fun observePreviewStops(owner: LifecycleOwner, stop: () -> Unit): () -> Unit {
    val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) stop()
    }
    owner.lifecycle.addObserver(observer)
    return {
        owner.lifecycle.removeObserver(observer)
        stop()
    }
}

internal fun honeycombTargetHint(key: String, hasTargets: Boolean): String? =
    if (!hasTargets && secondStageRequirements(key).isNotEmpty()) "请先在蜂巢布局中添加目标" else null

internal fun secondStageRequirements(key: String): List<String> = when (key) {
    C.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED, C.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM -> buildList {
        add(C.KEY_BOTTOM_PORTRAIT_ENABLED)
        add(C.KEY_HONEYCOMB_ENABLED)
        if (key == C.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM) add(C.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED)
    }
    C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED, C.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM -> buildList {
        add(C.KEY_BOTTOM_LANDSCAPE_ENABLED)
        add(C.KEY_HONEYCOMB_ENABLED)
        add(C.KEY_HONEYCOMB_LANDSCAPE_ENABLED)
        if (key == C.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM) add(C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED)
    }
    else -> emptyList()
}

@Composable
private fun GestureActionPreference(
    title: String,
    summary: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    ArrowPreference(title = title, summary = summary, enabled = enabled, onClick = onClick)
}

@Composable
private fun GestureResetPreference(
    context: Context,
    store: ConfigStore,
    localValues: MutableMap<String, Any>,
    revision: MutableIntState,
    title: String,
    summary: String,
    enabled: Boolean,
) {
    val pending = LocalGesturesRestartPending.current
    var showConfirmation by remember { mutableStateOf(false) }
    GestureActionPreference(title, summary, enabled) {
        showConfirmation = true
    }
    OverlayDialog(
        show = showConfirmation,
        title = "恢复手势与小窗默认设置",
        summary = "将手势和小窗参数恢复为默认值。已选应用、应用排序和快捷方式不会更改。",
        onDismissRequest = { showConfirmation = false },
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", modifier = Modifier.weight(1f), onClick = { showConfirmation = false })
            TextButton(text = "恢复默认", modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary(), onClick = {
                store.resetTuning()
                localValues.clear()
                revision.intValue++
                showConfirmation = false
                Toast.makeText(
                    context,
                    if (pending) gestureSavedMessage(true) else "已恢复默认，目标和快捷方式未更改。",
                    Toast.LENGTH_SHORT,
                ).show()
            })
        }
    }
}

private fun gestureSettingDefault(key: String, fallback: Int): Int = when (key) {
    C.KEY_HOT_WIDTH_PERCENT -> C.DEFAULT_HOT_WIDTH_PERCENT
    C.KEY_HOT_HEIGHT_PERCENT -> C.DEFAULT_HOT_HEIGHT_PERCENT
    C.KEY_HOT_BOTTOM_GAP_DP -> C.DEFAULT_HOT_BOTTOM_GAP_DP
    C.KEY_TRIGGER_PERCENT -> C.DEFAULT_TRIGGER_PERCENT
    C.KEY_SELECTION_RADIUS_PERCENT -> C.DEFAULT_SELECTION_RADIUS_PERCENT
    C.KEY_BOTTOM_HONEYCOMB_SETTLE_MS -> C.DEFAULT_BOTTOM_HONEYCOMB_SETTLE_MS
    C.KEY_ICON_SIZE_DP -> C.DEFAULT_ICON_SIZE_DP
    C.KEY_FAN_MAX_TARGETS -> C.DEFAULT_FAN_MAX_TARGETS
    C.KEY_FAN_CUSTOM_INNER_COUNT -> C.DEFAULT_FAN_CUSTOM_INNER_COUNT
    C.KEY_FAN_CUSTOM_MIDDLE_COUNT -> C.DEFAULT_FAN_CUSTOM_MIDDLE_COUNT
    C.KEY_HONEYCOMB_FIXED_X_PERCENT -> C.DEFAULT_HONEYCOMB_FIXED_X_PERCENT
    C.KEY_HONEYCOMB_FIXED_Y_PERCENT -> C.DEFAULT_HONEYCOMB_FIXED_Y_PERCENT
    C.KEY_HONEYCOMB_MAX_TARGETS -> C.DEFAULT_HONEYCOMB_MAX_TARGETS
    C.KEY_HONEYCOMB_ICON_SIZE_DP -> C.DEFAULT_HONEYCOMB_ICON_SIZE_DP
    C.KEY_HONEYCOMB_DISC_SIZE_PERCENT -> C.DEFAULT_HONEYCOMB_DISC_SIZE_PERCENT
    C.KEY_HONEYCOMB_SPACING_DP -> C.DEFAULT_HONEYCOMB_SPACING_DP
    C.KEY_HONEYCOMB_BLUR_DP -> C.DEFAULT_HONEYCOMB_BLUR_DP
    C.KEY_HONEYCOMB_DIM_PERCENT -> C.DEFAULT_HONEYCOMB_DIM_PERCENT
    C.KEY_HONEYCOMB_LIVE_BLUR_DP -> C.DEFAULT_HONEYCOMB_LIVE_BLUR_DP
    C.KEY_HONEYCOMB_BACKGROUND_DIM_PERCENT -> C.DEFAULT_HONEYCOMB_BACKGROUND_DIM_PERCENT
    C.KEY_HONEYCOMB_ANIMATION_SPEED -> C.DEFAULT_HONEYCOMB_ANIMATION_SPEED
    C.KEY_HONEYCOMB_INERTIA -> C.DEFAULT_HONEYCOMB_INERTIA
    C.KEY_HONEYCOMB_CENTER_SCALE -> C.DEFAULT_HONEYCOMB_CENTER_SCALE
    C.KEY_HONEYCOMB_EDGE_SCALE -> C.DEFAULT_HONEYCOMB_EDGE_SCALE
    C.KEY_HONEYCOMB_SELECTION_SCALE -> C.DEFAULT_HONEYCOMB_SELECTION_SCALE
    C.KEY_WIDTH_PERCENT -> C.DEFAULT_WIDTH_PERCENT
    C.KEY_HEIGHT_PERCENT -> C.DEFAULT_HEIGHT_PERCENT
    C.KEY_POSITION_X -> C.DEFAULT_POSITION_X
    C.KEY_POSITION_Y -> C.DEFAULT_POSITION_Y
    C.KEY_PORTRAIT_NATIVE_SCALE_PERCENT -> C.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT
    C.KEY_LANDSCAPE_WIDTH_PERCENT -> C.DEFAULT_LANDSCAPE_WIDTH_PERCENT
    C.KEY_LANDSCAPE_HEIGHT_PERCENT -> C.DEFAULT_LANDSCAPE_HEIGHT_PERCENT
    C.KEY_LANDSCAPE_POSITION_X -> C.DEFAULT_LANDSCAPE_POSITION_X
    C.KEY_LANDSCAPE_POSITION_Y -> C.DEFAULT_LANDSCAPE_POSITION_Y
    C.KEY_LANDSCAPE_NATIVE_SCALE_PERCENT -> C.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT
    C.KEY_OUTSIDE_TAP_WINDOW_MS -> C.DEFAULT_OUTSIDE_TAP_WINDOW_MS
    C.KEY_FAN_REVEAL_AMOUNT -> C.DEFAULT_FAN_REVEAL_AMOUNT
    C.KEY_FAN_ROTATION_DEGREES -> C.DEFAULT_FAN_ROTATION_DEGREES
    C.KEY_FAN_SELECTION_SCALE_PERCENT -> C.DEFAULT_FAN_SELECTION_SCALE_PERCENT
    else -> fallback
}
