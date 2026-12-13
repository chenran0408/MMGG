package com.leaf.hyperdragshare.codex;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Shared settings stored by the module and read by the injected portal process. */
public final class DragShareSettings {
    public static final int COLOR_LIGHT = 0;
    public static final int COLOR_DARK = 1;
    public static final int COLOR_SYSTEM = 2;

    public static final int CONTENT_CAPTURE_PORTAL = 0;
    public static final int CONTENT_CAPTURE_ACCESSIBILITY = 1;
    public static final int DEFAULT_CONTENT_CAPTURE_MODE = CONTENT_CAPTURE_PORTAL;

    public static final int LOG_LEVEL_DISABLED = 0;
    public static final int LOG_LEVEL_INFO = 1;
    public static final int LOG_LEVEL_DEBUG = 2;
    public static final int DEFAULT_LOG_LEVEL = LOG_LEVEL_INFO;

    public static final int LOG_DESTINATION_SYSTEM = 0;
    public static final int LOG_DESTINATION_FILE = 1;
    public static final int DEFAULT_LOG_DESTINATION = LOG_DESTINATION_SYSTEM;

    /** Change notification only; settings values remain behind the trusted Provider RPC. */
    private static final String SETTINGS_URI_VALUE = "content://com.leaf.hyperdragshare.codex.share/settings";

    /** Compact overlay retained from the original implementation. */
    public static final int STYLE_SIMPLE = 0;
    /** Animated bottom-glow and spring tray modeled after Content Portal. */
    public static final int STYLE_PORTAL = 1;
    /** Left/right semicircle menu modeled after Oplus ROM circlemenuview. */
    public static final int STYLE_CIRCLE = 2;
    /** HyperOS View-blurred overlay with an adaptive square preview. */
    public static final int STYLE_MODERN = 3;
    public static final int DEFAULT_UI_STYLE = STYLE_MODERN;
    /** @deprecated Kept as a source-compatibility alias for pre-1.4 callers. */
    @Deprecated
    public static final int STYLE_CARD = STYLE_PORTAL;

    public static final int MIN_EDGE_TRIGGER_DP = 24;
    public static final int DEFAULT_EDGE_TRIGGER_DP = 56;
    public static final int MAX_EDGE_TRIGGER_DP = 200;

    public static final int MIN_SCROLL_SPEED_DP_PER_SECOND = 120;
    public static final int DEFAULT_SCROLL_SPEED_DP_PER_SECOND = 560;
    public static final int MAX_SCROLL_SPEED_DP_PER_SECOND = 1200;

    public static final int SIMPLE_MENU_POSITION_TOP = 0;
    public static final int SIMPLE_MENU_POSITION_BOTTOM = 1;
    public static final int SIMPLE_MENU_POSITION_LEFT = 2;
    public static final int SIMPLE_MENU_POSITION_RIGHT = 3;
    public static final int SIMPLE_MENU_POSITION_NEAR_HAND = 4;
    public static final int SIMPLE_MENU_POSITION_DRAG_EDGE = 5;
    public static final int DEFAULT_SIMPLE_MENU_POSITION = SIMPLE_MENU_POSITION_DRAG_EDGE;

    public static final int MIN_SIMPLE_MENU_OPACITY_PERCENT = 20;
    public static final int DEFAULT_SIMPLE_MENU_OPACITY_PERCENT = 100;
    public static final int MAX_SIMPLE_MENU_OPACITY_PERCENT = 100;

    public static final int MIN_SIMPLE_MENU_CORNER_RADIUS_DP = 0;
    public static final int DEFAULT_SIMPLE_MENU_CORNER_RADIUS_DP = 8;
    public static final int MAX_SIMPLE_MENU_CORNER_RADIUS_DP = 32;

    public static final int MIN_SIMPLE_MENU_EDGE_DISTANCE_DP = 0;
    public static final int DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP = 8;
    public static final int MAX_SIMPLE_MENU_EDGE_DISTANCE_DP = 64;

    public static final int MIN_ICON_OPACITY_PERCENT = 0;
    public static final int DEFAULT_ICON_OPACITY_PERCENT = 100;
    public static final int MAX_ICON_OPACITY_PERCENT = 100;

    public static final int MIN_MODERN_BLUR_RADIUS_DP = 0;
    public static final int DEFAULT_MODERN_BLUR_RADIUS_DP = 60;
    public static final int MAX_MODERN_BLUR_RADIUS_DP = 150;

    public static final int MIN_MODERN_GLASS_OPACITY_PERCENT = 68;
    public static final int DEFAULT_MODERN_GLASS_OPACITY_PERCENT = 72;
    public static final int MAX_MODERN_GLASS_OPACITY_PERCENT = 100;

    public static final boolean DEFAULT_BLOCK_BACKGROUND_SCROLL = false;
    public static final boolean DEFAULT_TEXT_SHARING_ENABLED = true;
    public static final boolean DEFAULT_IMAGE_SHARING_ENABLED = true;
    public static final boolean DEFAULT_CLOSE_MENU_WHEN_POINTER_LEAVES = true;
    public static final boolean DEFAULT_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED = false;
    public static final int MIN_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS = 250;
    public static final int DEFAULT_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS = 600;
    public static final int MAX_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS = 3000;
    public static final int MIN_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS = 250;
    public static final int DEFAULT_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS = 600;
    public static final int MAX_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS = 3000;
    public static final boolean DEFAULT_DISABLE_SINGLE_FINGER_IN_LANDSCAPE = true;
    public static final int MIN_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT = 50;
    public static final int DEFAULT_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT = 100;
    public static final int MAX_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT = 200;

    /** Stable key for the built-in text copy action. It is kept ahead of app targets. */
    public static final String TARGET_COPY_TEXT = "builtin:copy_text";
    /** Stable key for the built-in image copy action. It is kept ahead of app targets. */
    public static final String TARGET_COPY_IMAGE = "builtin:copy_image";
    /** Legacy key used by versions that exposed one shared copy action. */
    static final String TARGET_COPY = "builtin:copy";
    /** Stable key for the built-in image action. It is kept ahead of app targets. */
    public static final String TARGET_SAVE_LOCAL = "builtin:save_local";
    /** Stable key for the built-in text action. It is kept ahead of app targets. */
    public static final String TARGET_TEXT_SEGMENTATION = "builtin:text_segmentation";
    public static final String TARGET_IMAGE_OCR = "builtin:image_ocr";
    public static final String TARGET_QR_SCAN = "builtin:qr_scan";
    public static final String TARGET_STASH = "builtin:stash";

    static final String METHOD_GET_SETTINGS = "get_settings";

    static final String PREFS_NAME = "drag_share_settings";
    private static final String KEY_COLOR_MODE = "color_mode";
    private static final String KEY_CONTENT_CAPTURE_MODE = "content_capture_mode";
    private static final String KEY_UI_STYLE = "ui_style";
    private static final String KEY_EDGE_TRIGGER_DP = "edge_trigger_dp";
    private static final String KEY_SCROLL_SPEED = "scroll_speed_dp_per_second";
    private static final String KEY_BLOCK_BACKGROUND_SCROLL = "block_background_scroll";
    private static final String KEY_TEXT_SHARING_ENABLED = "text_sharing_enabled";
    private static final String KEY_IMAGE_SHARING_ENABLED = "image_sharing_enabled";
    private static final String KEY_TEXT_COPY_ENABLED = "text_copy_enabled";
    private static final String KEY_IMAGE_COPY_ENABLED = "image_copy_enabled";
    private static final String KEY_SIMPLE_MENU_POSITION = "simple_menu_position";
    private static final String KEY_SIMPLE_MENU_OPACITY = "simple_menu_opacity_percent";
    private static final String KEY_SIMPLE_MENU_CORNER_RADIUS = "simple_menu_corner_radius_dp";
    private static final String KEY_SIMPLE_MENU_EDGE_DISTANCE = "simple_menu_edge_distance_dp";
    private static final String KEY_ICON_OPACITY = "icon_opacity_percent";
    private static final String KEY_MODERN_BLUR_RADIUS = "modern_blur_radius_dp";
    static final String KEY_STASH_ISLAND = "stash_island_enabled";
    private static final String KEY_MODERN_NATIVE_GLASS = "modern_native_glass_enabled";
    private static final String KEY_MODERN_GLASS_OPACITY = "modern_glass_opacity_percent";
    private static final String KEY_CLOSE_MENU_WHEN_POINTER_LEAVES = "close_menu_when_pointer_leaves";
    private static final String KEY_HIDDEN_TARGETS = "hidden_targets";
    private static final String KEY_TARGET_ORDER = "target_order";
    private static final String KEY_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED =
            "accessibility_landscape_recognition_enabled";
    private static final String KEY_ACCESSIBILITY_BLACKLISTED_PACKAGES =
            "accessibility_blacklisted_packages";
    private static final String KEY_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS =
            "accessibility_long_press_timeout_millis";
    private static final String KEY_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS =
            "two_finger_long_press_timeout_millis";
    private static final String KEY_SINGLE_FINGER_DRAG_ENABLED = "single_finger_drag_enabled";
    private static final String KEY_PRESS_OCR_ENGINE = "press_ocr_engine";
    private static final boolean DEFAULT_PRESS_OCR_ENGINE = false;
    private static final String KEY_TWO_FINGER_BIGBANG_ENABLED = "two_finger_bigbang_enabled";
    private static final String KEY_DISABLE_SINGLE_FINGER_IN_LANDSCAPE =
            "disable_single_finger_in_landscape";
    private static final String KEY_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT =
            "accessibility_recognition_sensitivity_percent";
    private static final String KEY_LOG_LEVEL = "log_level";
    private static final String KEY_LOG_DESTINATION = "log_destination";
    private static final String KEY_FULL_DIAGNOSTICS = "full_diagnostics";
    private static final String KEY_PAUSE_AUTOMATIC_IN_GAMES = "pause_automatic_in_games";

    public final int colorMode;
    public final int contentCaptureMode;
    public final int uiStyle;
    public final int edgeTriggerDp;
    public final int scrollSpeedDpPerSecond;
    public final boolean blockBackgroundScroll;
    public final boolean textSharingEnabled;
    public final boolean imageSharingEnabled;
    public final int simpleMenuPosition;
    public final int simpleMenuOpacityPercent;
    public final int simpleMenuCornerRadiusDp;
    public final int simpleMenuEdgeDistanceDp;
    public final int iconOpacityPercent;
    public final int modernBlurRadiusDp;
    public final boolean stashIslandEnabled;
    public final boolean modernNativeGlassEnabled;
    public final int modernGlassOpacityPercent;
    public final boolean closeMenuWhenPointerLeaves;
    public final Set<String> hiddenTargetKeys;
    public final List<String> targetOrder;
    public final boolean accessibilityLandscapeRecognitionEnabled;
    public final Set<String> accessibilityBlacklistedPackages;
    public final int accessibilityLongPressTimeoutMillis;
    public final int twoFingerLongPressTimeoutMillis;
    public final boolean singleFingerDragEnabled;
    /** Press text via root screenshot + OCR instead of the UiAutomation node tree. */
    public final boolean pressOcrEngine;
    public final boolean twoFingerBigBangEnabled;
    public final boolean disableSingleFingerInLandscape;
    public final int accessibilityRecognitionSensitivityPercent;
    public final int logLevel;
    public final int logDestination;
    public final boolean pauseAutomaticInGames;
    public final Set<String> manualGamePackages;
    private static final String KEY_MANUAL_GAME_PACKAGES = "manual_game_packages";

    /** Backward-compatible constructor for callers using the original settings shape. */
    public DragShareSettings(int colorMode, int edgeTriggerDp, int scrollSpeedDpPerSecond) {
        this(
                colorMode,
                DEFAULT_UI_STYLE,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                DEFAULT_BLOCK_BACKGROUND_SCROLL,
                DEFAULT_TEXT_SHARING_ENABLED,
                DEFAULT_IMAGE_SHARING_ENABLED,
                DEFAULT_SIMPLE_MENU_POSITION,
                DEFAULT_SIMPLE_MENU_OPACITY_PERCENT,
                DEFAULT_SIMPLE_MENU_CORNER_RADIUS_DP,
                DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP,
                DEFAULT_ICON_OPACITY_PERCENT,
                DEFAULT_CLOSE_MENU_WHEN_POINTER_LEAVES,
                Collections.emptySet(),
                Collections.emptyList());
    }

    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                DEFAULT_TEXT_SHARING_ENABLED,
                DEFAULT_IMAGE_SHARING_ENABLED,
                DEFAULT_SIMPLE_MENU_POSITION,
                DEFAULT_SIMPLE_MENU_OPACITY_PERCENT,
                DEFAULT_SIMPLE_MENU_CORNER_RADIUS_DP,
                DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP,
                DEFAULT_ICON_OPACITY_PERCENT,
                DEFAULT_CLOSE_MENU_WHEN_POINTER_LEAVES,
                Collections.emptySet(),
                Collections.emptyList());
    }

    /** Backward-compatible constructor for callers that predate simple-menu options. */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                DEFAULT_SIMPLE_MENU_POSITION,
                DEFAULT_SIMPLE_MENU_OPACITY_PERCENT,
                DEFAULT_SIMPLE_MENU_CORNER_RADIUS_DP,
                DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP,
                DEFAULT_ICON_OPACITY_PERCENT,
                DEFAULT_CLOSE_MENU_WHEN_POINTER_LEAVES,
                hiddenTargetKeys,
                targetOrder);
    }

    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP,
                DEFAULT_ICON_OPACITY_PERCENT,
                closeMenuWhenPointerLeaves,
                hiddenTargetKeys,
                targetOrder);
    }

    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                simpleMenuEdgeDistanceDp,
                iconOpacityPercent,
                closeMenuWhenPointerLeaves,
                hiddenTargetKeys,
                targetOrder,
                DEFAULT_CONTENT_CAPTURE_MODE);
    }

    /** Full constructor. Invalid capture modes intentionally migrate to the portal default. */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                simpleMenuEdgeDistanceDp,
                iconOpacityPercent,
                closeMenuWhenPointerLeaves,
                hiddenTargetKeys,
                targetOrder,
                contentCaptureMode,
                DEFAULT_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED,
                Collections.emptySet());
    }

    /** Full constructor including accessibility-only recognition settings. */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode,
            boolean accessibilityLandscapeRecognitionEnabled,
            Set<String> accessibilityBlacklistedPackages) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                simpleMenuEdgeDistanceDp,
                iconOpacityPercent,
                closeMenuWhenPointerLeaves,
                hiddenTargetKeys,
                targetOrder,
                contentCaptureMode,
                accessibilityLandscapeRecognitionEnabled,
                accessibilityBlacklistedPackages,
                DEFAULT_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS,
                DEFAULT_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT);
    }

    /** Full constructor including all accessibility-only recognition settings. */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode,
            boolean accessibilityLandscapeRecognitionEnabled,
            Set<String> accessibilityBlacklistedPackages,
            int accessibilityLongPressTimeoutMillis,
            int accessibilityRecognitionSensitivityPercent) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                simpleMenuEdgeDistanceDp,
                iconOpacityPercent,
                closeMenuWhenPointerLeaves,
                hiddenTargetKeys,
                targetOrder,
                contentCaptureMode,
                accessibilityLandscapeRecognitionEnabled,
                accessibilityBlacklistedPackages,
                accessibilityLongPressTimeoutMillis,
                accessibilityRecognitionSensitivityPercent,
                DEFAULT_MODERN_BLUR_RADIUS_DP,
                DEFAULT_MODERN_GLASS_OPACITY_PERCENT);
    }

    /**
     * Compatibility constructor for the per-payload copy switches used before copy actions
     * became independently visible menu targets.
     */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode,
            boolean accessibilityLandscapeRecognitionEnabled,
            Set<String> accessibilityBlacklistedPackages,
            int accessibilityLongPressTimeoutMillis,
            int accessibilityRecognitionSensitivityPercent,
            boolean textCopyEnabled,
            boolean imageCopyEnabled) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                simpleMenuEdgeDistanceDp,
                iconOpacityPercent,
                closeMenuWhenPointerLeaves,
                migrateLegacyCopyTargetVisibility(
                        hiddenTargetKeys,
                        textCopyEnabled,
                        imageCopyEnabled),
                targetOrder,
                contentCaptureMode,
                accessibilityLandscapeRecognitionEnabled,
                accessibilityBlacklistedPackages,
                accessibilityLongPressTimeoutMillis,
                accessibilityRecognitionSensitivityPercent,
                DEFAULT_MODERN_BLUR_RADIUS_DP,
                DEFAULT_MODERN_GLASS_OPACITY_PERCENT);
    }

    /** Full constructor including Miuix modern-overlay blur parameters. */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode,
            boolean accessibilityLandscapeRecognitionEnabled,
            Set<String> accessibilityBlacklistedPackages,
            int accessibilityLongPressTimeoutMillis,
            int accessibilityRecognitionSensitivityPercent,
            int modernBlurRadiusDp,
            int modernGlassOpacityPercent) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                simpleMenuEdgeDistanceDp,
                iconOpacityPercent,
                closeMenuWhenPointerLeaves,
                hiddenTargetKeys,
                targetOrder,
                contentCaptureMode,
                accessibilityLandscapeRecognitionEnabled,
                accessibilityBlacklistedPackages,
                accessibilityLongPressTimeoutMillis,
                accessibilityRecognitionSensitivityPercent,
                modernBlurRadiusDp,
                modernGlassOpacityPercent,
                DEFAULT_LOG_LEVEL,
                DEFAULT_LOG_DESTINATION,
                false);
    }

    /** Full constructor including diagnostic logging and automatic game capture preference. */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode,
            boolean accessibilityLandscapeRecognitionEnabled,
            Set<String> accessibilityBlacklistedPackages,
            int accessibilityLongPressTimeoutMillis,
            int accessibilityRecognitionSensitivityPercent,
            int modernBlurRadiusDp,
            int modernGlassOpacityPercent,
            int logLevel,
            int logDestination,
            boolean pauseAutomaticInGames) {
        this(
                colorMode,
                uiStyle,
                edgeTriggerDp,
                scrollSpeedDpPerSecond,
                blockBackgroundScroll,
                textSharingEnabled,
                imageSharingEnabled,
                simpleMenuPosition,
                simpleMenuOpacityPercent,
                simpleMenuCornerRadiusDp,
                simpleMenuEdgeDistanceDp,
                iconOpacityPercent,
                closeMenuWhenPointerLeaves,
                hiddenTargetKeys,
                targetOrder,
                contentCaptureMode,
                accessibilityLandscapeRecognitionEnabled,
                accessibilityBlacklistedPackages,
                accessibilityLongPressTimeoutMillis,
                accessibilityRecognitionSensitivityPercent,
                modernBlurRadiusDp,
                modernGlassOpacityPercent,
                logLevel,
                logDestination,
                pauseAutomaticInGames,
                Collections.emptySet());
    }

    /** Full constructor including diagnostic logging and automatic game capture preference. */
    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode,
            boolean accessibilityLandscapeRecognitionEnabled,
            Set<String> accessibilityBlacklistedPackages,
            int accessibilityLongPressTimeoutMillis,
            int accessibilityRecognitionSensitivityPercent,
            int modernBlurRadiusDp,
            int modernGlassOpacityPercent,
            int logLevel,
            int logDestination,
            boolean pauseAutomaticInGames,
            Set<String> manualGamePackages) {
        this(colorMode, uiStyle, edgeTriggerDp, scrollSpeedDpPerSecond, blockBackgroundScroll, textSharingEnabled, imageSharingEnabled, simpleMenuPosition, simpleMenuOpacityPercent, simpleMenuCornerRadiusDp, simpleMenuEdgeDistanceDp, iconOpacityPercent, closeMenuWhenPointerLeaves, hiddenTargetKeys, targetOrder, contentCaptureMode, accessibilityLandscapeRecognitionEnabled, accessibilityBlacklistedPackages, accessibilityLongPressTimeoutMillis, accessibilityRecognitionSensitivityPercent, modernBlurRadiusDp, modernGlassOpacityPercent, logLevel, logDestination, pauseAutomaticInGames, manualGamePackages,
                DEFAULT_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS,
                true, true, DEFAULT_DISABLE_SINGLE_FINGER_IN_LANDSCAPE, true, true,
                DEFAULT_PRESS_OCR_ENGINE);
    }

    public DragShareSettings(
            int colorMode,
            int uiStyle,
            int edgeTriggerDp,
            int scrollSpeedDpPerSecond,
            boolean blockBackgroundScroll,
            boolean textSharingEnabled,
            boolean imageSharingEnabled,
            int simpleMenuPosition,
            int simpleMenuOpacityPercent,
            int simpleMenuCornerRadiusDp,
            int simpleMenuEdgeDistanceDp,
            int iconOpacityPercent,
            boolean closeMenuWhenPointerLeaves,
            Set<String> hiddenTargetKeys,
            List<String> targetOrder,
            int contentCaptureMode,
            boolean accessibilityLandscapeRecognitionEnabled,
            Set<String> accessibilityBlacklistedPackages,
            int accessibilityLongPressTimeoutMillis,
            int accessibilityRecognitionSensitivityPercent,
            int modernBlurRadiusDp,
            int modernGlassOpacityPercent,
            int logLevel,
            int logDestination,
            boolean pauseAutomaticInGames,
            Set<String> manualGamePackages,
            int twoFingerLongPressTimeoutMillis,
            boolean singleFingerDragEnabled,
            boolean twoFingerBigBangEnabled,
            boolean disableSingleFingerInLandscape,
            boolean modernNativeGlassEnabled,
            boolean stashIslandEnabled,
            boolean pressOcrEngine) {
        this.pressOcrEngine = pressOcrEngine;
        this.stashIslandEnabled = stashIslandEnabled;
        this.modernNativeGlassEnabled = modernNativeGlassEnabled;
        this.colorMode = colorMode == COLOR_DARK || colorMode == COLOR_SYSTEM
                ? colorMode : COLOR_LIGHT;
        this.contentCaptureMode = normalizeContentCaptureMode(contentCaptureMode);
        this.uiStyle = uiStyle == STYLE_SIMPLE
                || uiStyle == STYLE_PORTAL
                || uiStyle == STYLE_CIRCLE
                || uiStyle == STYLE_MODERN
                ? uiStyle
                : DEFAULT_UI_STYLE;
        this.edgeTriggerDp = clamp(
                edgeTriggerDp,
                MIN_EDGE_TRIGGER_DP,
                MAX_EDGE_TRIGGER_DP);
        this.scrollSpeedDpPerSecond = clamp(
                scrollSpeedDpPerSecond,
                MIN_SCROLL_SPEED_DP_PER_SECOND,
                MAX_SCROLL_SPEED_DP_PER_SECOND);
        this.blockBackgroundScroll = blockBackgroundScroll;
        this.textSharingEnabled = textSharingEnabled;
        this.imageSharingEnabled = imageSharingEnabled;
        this.simpleMenuPosition = normalizeSimpleMenuPosition(simpleMenuPosition);
        this.simpleMenuOpacityPercent = clamp(
                simpleMenuOpacityPercent,
                MIN_SIMPLE_MENU_OPACITY_PERCENT,
                MAX_SIMPLE_MENU_OPACITY_PERCENT);
        this.simpleMenuCornerRadiusDp = clamp(
                simpleMenuCornerRadiusDp,
                MIN_SIMPLE_MENU_CORNER_RADIUS_DP,
                MAX_SIMPLE_MENU_CORNER_RADIUS_DP);
        this.simpleMenuEdgeDistanceDp = clamp(
                simpleMenuEdgeDistanceDp,
                MIN_SIMPLE_MENU_EDGE_DISTANCE_DP,
                MAX_SIMPLE_MENU_EDGE_DISTANCE_DP);
        this.iconOpacityPercent = clamp(
                iconOpacityPercent,
                MIN_ICON_OPACITY_PERCENT,
                MAX_ICON_OPACITY_PERCENT);
        this.modernBlurRadiusDp = clamp(
                modernBlurRadiusDp,
                MIN_MODERN_BLUR_RADIUS_DP,
                MAX_MODERN_BLUR_RADIUS_DP);
        this.modernGlassOpacityPercent = clamp(
                modernGlassOpacityPercent,
                MIN_MODERN_GLASS_OPACITY_PERCENT,
                MAX_MODERN_GLASS_OPACITY_PERCENT);
        this.closeMenuWhenPointerLeaves = closeMenuWhenPointerLeaves;
        this.hiddenTargetKeys = immutableKeys(normalizeHiddenTargetKeys(hiddenTargetKeys));
        this.targetOrder = immutableKeysAsList(targetOrder);
        this.accessibilityLandscapeRecognitionEnabled =
                accessibilityLandscapeRecognitionEnabled;
        this.accessibilityBlacklistedPackages = immutableKeys(accessibilityBlacklistedPackages);
        this.accessibilityLongPressTimeoutMillis = normalizeAccessibilityLongPressTimeout(
                accessibilityLongPressTimeoutMillis);
        this.accessibilityRecognitionSensitivityPercent = clamp(
                accessibilityRecognitionSensitivityPercent,
                MIN_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT,
                MAX_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT);
        this.logLevel = normalizeLogLevel(logLevel);
        this.logDestination = normalizeLogDestination(logDestination);
        this.pauseAutomaticInGames = pauseAutomaticInGames;
        this.manualGamePackages = immutableKeys(manualGamePackages);
        this.twoFingerLongPressTimeoutMillis = clamp(twoFingerLongPressTimeoutMillis,
                MIN_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS,
                MAX_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS);
        this.singleFingerDragEnabled = singleFingerDragEnabled;
        this.twoFingerBigBangEnabled = twoFingerBigBangEnabled;
        this.disableSingleFingerInLandscape = disableSingleFingerInLandscape;
    }

    /** Starts a settings builder populated with the current defaults. */
    public static Builder builder() {
        return new Builder(defaults());
    }

    /** Copies this immutable settings value into a builder. */
    public Builder toBuilder() {
        return new Builder(this);
    }

    /**
     * Mutable copy used to create one immutable {@link DragShareSettings} value.
     * Collection setters take a snapshot immediately; validation remains in the
     * existing full constructor invoked by {@link #build()}.
     */
    public static final class Builder {
        private int colorMode;
        private int contentCaptureMode;
        private int uiStyle;
        private int edgeTriggerDp;
        private int scrollSpeedDpPerSecond;
        private boolean blockBackgroundScroll;
        private boolean textSharingEnabled;
        private boolean imageSharingEnabled;
        private int simpleMenuPosition;
        private int simpleMenuOpacityPercent;
        private int simpleMenuCornerRadiusDp;
        private int simpleMenuEdgeDistanceDp;
        private int iconOpacityPercent;
        private int modernBlurRadiusDp;
        private boolean stashIslandEnabled;
        private boolean modernNativeGlassEnabled;
        private int modernGlassOpacityPercent;
        private boolean closeMenuWhenPointerLeaves;
        private Set<String> hiddenTargetKeys;
        private List<String> targetOrder;
        private boolean accessibilityLandscapeRecognitionEnabled;
        private Set<String> accessibilityBlacklistedPackages;
        private int accessibilityLongPressTimeoutMillis;
        private int twoFingerLongPressTimeoutMillis;
        private boolean singleFingerDragEnabled;
        private boolean twoFingerBigBangEnabled;
        private boolean disableSingleFingerInLandscape;
        private boolean pressOcrEngine;
        private int accessibilityRecognitionSensitivityPercent;
        private int logLevel;
        private int logDestination;
        private boolean pauseAutomaticInGames;
        private Set<String> manualGamePackages;

        private Builder(DragShareSettings source) {
            colorMode = source.colorMode;
            contentCaptureMode = source.contentCaptureMode;
            uiStyle = source.uiStyle;
            edgeTriggerDp = source.edgeTriggerDp;
            scrollSpeedDpPerSecond = source.scrollSpeedDpPerSecond;
            blockBackgroundScroll = source.blockBackgroundScroll;
            textSharingEnabled = source.textSharingEnabled;
            imageSharingEnabled = source.imageSharingEnabled;
            simpleMenuPosition = source.simpleMenuPosition;
            simpleMenuOpacityPercent = source.simpleMenuOpacityPercent;
            simpleMenuCornerRadiusDp = source.simpleMenuCornerRadiusDp;
            simpleMenuEdgeDistanceDp = source.simpleMenuEdgeDistanceDp;
            iconOpacityPercent = source.iconOpacityPercent;
            modernBlurRadiusDp = source.modernBlurRadiusDp;
            stashIslandEnabled = source.stashIslandEnabled;
            modernNativeGlassEnabled = source.modernNativeGlassEnabled;
            modernGlassOpacityPercent = source.modernGlassOpacityPercent;
            closeMenuWhenPointerLeaves = source.closeMenuWhenPointerLeaves;
            hiddenTargetKeys = copySet(source.hiddenTargetKeys);
            targetOrder = copyList(source.targetOrder);
            accessibilityLandscapeRecognitionEnabled =
                    source.accessibilityLandscapeRecognitionEnabled;
            accessibilityBlacklistedPackages = copySet(source.accessibilityBlacklistedPackages);
            accessibilityLongPressTimeoutMillis = source.accessibilityLongPressTimeoutMillis;
            twoFingerLongPressTimeoutMillis = source.twoFingerLongPressTimeoutMillis;
            singleFingerDragEnabled = source.singleFingerDragEnabled;
            twoFingerBigBangEnabled = source.twoFingerBigBangEnabled;
            disableSingleFingerInLandscape = source.disableSingleFingerInLandscape;
            pressOcrEngine = source.pressOcrEngine;
            accessibilityRecognitionSensitivityPercent =
                    source.accessibilityRecognitionSensitivityPercent;
            logLevel = source.logLevel;
            logDestination = source.logDestination;
            pauseAutomaticInGames = source.pauseAutomaticInGames;
            manualGamePackages = copySet(source.manualGamePackages);
        }

        private static Set<String> copySet(Set<String> values) {
            return values == null ? null : new LinkedHashSet<>(values);
        }

        private static List<String> copyList(List<String> values) {
            return values == null ? null : new ArrayList<>(values);
        }

        public Builder setColorMode(int value) {
            colorMode = value;
            return this;
        }

        public Builder setContentCaptureMode(int value) {
            contentCaptureMode = value;
            return this;
        }

        public Builder setUiStyle(int value) {
            uiStyle = value;
            return this;
        }

        public Builder setEdgeTriggerDp(int value) {
            edgeTriggerDp = value;
            return this;
        }

        public Builder setScrollSpeedDpPerSecond(int value) {
            scrollSpeedDpPerSecond = value;
            return this;
        }

        public Builder setBlockBackgroundScroll(boolean value) {
            blockBackgroundScroll = value;
            return this;
        }

        public Builder setTextSharingEnabled(boolean value) {
            textSharingEnabled = value;
            return this;
        }

        public Builder setImageSharingEnabled(boolean value) {
            imageSharingEnabled = value;
            return this;
        }

        public Builder setSimpleMenuPosition(int value) {
            simpleMenuPosition = value;
            return this;
        }

        public Builder setSimpleMenuOpacityPercent(int value) {
            simpleMenuOpacityPercent = value;
            return this;
        }

        public Builder setSimpleMenuCornerRadiusDp(int value) {
            simpleMenuCornerRadiusDp = value;
            return this;
        }

        public Builder setSimpleMenuEdgeDistanceDp(int value) {
            simpleMenuEdgeDistanceDp = value;
            return this;
        }

        public Builder setIconOpacityPercent(int value) {
            iconOpacityPercent = value;
            return this;
        }

        public Builder setStashIslandEnabled(boolean value) {
            stashIslandEnabled = value;
            return this;
        }

        public Builder setPressOcrEngine(boolean value) {
            pressOcrEngine = value;
            return this;
        }

        public Builder setModernNativeGlassEnabled(boolean value) {
            modernNativeGlassEnabled = value;
            return this;
        }

        public Builder setModernBlurRadiusDp(int value) {
            modernBlurRadiusDp = value;
            return this;
        }

        public Builder setModernGlassOpacityPercent(int value) {
            modernGlassOpacityPercent = value;
            return this;
        }

        public Builder setCloseMenuWhenPointerLeaves(boolean value) {
            closeMenuWhenPointerLeaves = value;
            return this;
        }

        public Builder setHiddenTargetKeys(Set<String> values) {
            hiddenTargetKeys = copySet(values);
            return this;
        }

        public Builder setTargetOrder(List<String> values) {
            targetOrder = copyList(values);
            return this;
        }

        public Builder setAccessibilityLandscapeRecognitionEnabled(boolean value) {
            accessibilityLandscapeRecognitionEnabled = value;
            return this;
        }

        public Builder setAccessibilityBlacklistedPackages(Set<String> values) {
            accessibilityBlacklistedPackages = copySet(values);
            return this;
        }

        public Builder setAccessibilityLongPressTimeoutMillis(int value) {
            accessibilityLongPressTimeoutMillis = value;
            return this;
        }

        public Builder setTwoFingerLongPressTimeoutMillis(int value) {
            twoFingerLongPressTimeoutMillis = value;
            return this;
        }

        public Builder setSingleFingerDragEnabled(boolean value) {
            singleFingerDragEnabled = value;
            return this;
        }

        public Builder setTwoFingerBigBangEnabled(boolean value) {
            twoFingerBigBangEnabled = value;
            return this;
        }

        public Builder setDisableSingleFingerInLandscape(boolean value) {
            disableSingleFingerInLandscape = value;
            return this;
        }

        public Builder setAccessibilityRecognitionSensitivityPercent(int value) {
            accessibilityRecognitionSensitivityPercent = value;
            return this;
        }

        public Builder setLogLevel(int value) {
            logLevel = value;
            return this;
        }

        public Builder setLogDestination(int value) {
            logDestination = value;
            return this;
        }

        public Builder setPauseAutomaticInGames(boolean value) {
            pauseAutomaticInGames = value;
            return this;
        }

        public Builder setManualGamePackages(Set<String> values) {
            manualGamePackages = copySet(values);
            return this;
        }

        public DragShareSettings build() {
            return new DragShareSettings(
                    colorMode,
                    uiStyle,
                    edgeTriggerDp,
                    scrollSpeedDpPerSecond,
                    blockBackgroundScroll,
                    textSharingEnabled,
                    imageSharingEnabled,
                    simpleMenuPosition,
                    simpleMenuOpacityPercent,
                    simpleMenuCornerRadiusDp,
                    simpleMenuEdgeDistanceDp,
                    iconOpacityPercent,
                    closeMenuWhenPointerLeaves,
                    hiddenTargetKeys,
                    targetOrder,
                    contentCaptureMode,
                    accessibilityLandscapeRecognitionEnabled,
                    accessibilityBlacklistedPackages,
                    accessibilityLongPressTimeoutMillis,
                    accessibilityRecognitionSensitivityPercent,
                    modernBlurRadiusDp,
                    modernGlassOpacityPercent,
                    logLevel,
                    logDestination,
                    pauseAutomaticInGames,
                    manualGamePackages,
                    twoFingerLongPressTimeoutMillis,
                    singleFingerDragEnabled, twoFingerBigBangEnabled,
                    disableSingleFingerInLandscape, modernNativeGlassEnabled, stashIslandEnabled,
                    pressOcrEngine);
        }
    }

    public static DragShareSettings defaults() {
        return new DragShareSettings(
                COLOR_LIGHT,
                DEFAULT_UI_STYLE,
                DEFAULT_EDGE_TRIGGER_DP,
                DEFAULT_SCROLL_SPEED_DP_PER_SECOND,
                DEFAULT_BLOCK_BACKGROUND_SCROLL,
                DEFAULT_TEXT_SHARING_ENABLED,
                DEFAULT_IMAGE_SHARING_ENABLED,
                DEFAULT_SIMPLE_MENU_POSITION,
                DEFAULT_SIMPLE_MENU_OPACITY_PERCENT,
                DEFAULT_SIMPLE_MENU_CORNER_RADIUS_DP,
                DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP,
                DEFAULT_ICON_OPACITY_PERCENT,
                DEFAULT_CLOSE_MENU_WHEN_POINTER_LEAVES,
                Collections.emptySet(),
                Collections.emptyList(),
                DEFAULT_CONTENT_CAPTURE_MODE);
    }

    public static DragShareSettings readLocal(Context context) {
        if (context == null) {
            return defaults();
        }
        SharedPreferences preferences = context.getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE);
        int longPressTimeoutMillis = preferences.getInt(
                KEY_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS,
                DEFAULT_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS);
        if (longPressTimeoutMillis == 0) {
            longPressTimeoutMillis = DEFAULT_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS;
            preferences.edit()
                    .putInt(KEY_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS, longPressTimeoutMillis)
                    .apply();
        }
        Set<String> hiddenTargetKeys = migrateLegacyCopyTargetVisibility(
                preferences.getStringSet(KEY_HIDDEN_TARGETS, Collections.emptySet()),
                preferences.getBoolean(KEY_TEXT_COPY_ENABLED, true),
                preferences.getBoolean(KEY_IMAGE_COPY_ENABLED, true));
        return new DragShareSettings(
                preferences.getInt(KEY_COLOR_MODE, COLOR_LIGHT),
                preferences.getInt(KEY_UI_STYLE, DEFAULT_UI_STYLE),
                preferences.getInt(KEY_EDGE_TRIGGER_DP, DEFAULT_EDGE_TRIGGER_DP),
                preferences.getInt(
                        KEY_SCROLL_SPEED,
                        DEFAULT_SCROLL_SPEED_DP_PER_SECOND),
                preferences.getBoolean(
                        KEY_BLOCK_BACKGROUND_SCROLL,
                        DEFAULT_BLOCK_BACKGROUND_SCROLL),
                preferences.getBoolean(
                        KEY_TEXT_SHARING_ENABLED,
                        DEFAULT_TEXT_SHARING_ENABLED),
                preferences.getBoolean(
                        KEY_IMAGE_SHARING_ENABLED,
                        DEFAULT_IMAGE_SHARING_ENABLED),
                preferences.getInt(
                        KEY_SIMPLE_MENU_POSITION,
                        DEFAULT_SIMPLE_MENU_POSITION),
                preferences.getInt(
                        KEY_SIMPLE_MENU_OPACITY,
                        DEFAULT_SIMPLE_MENU_OPACITY_PERCENT),
                preferences.getInt(
                        KEY_SIMPLE_MENU_CORNER_RADIUS,
                        DEFAULT_SIMPLE_MENU_CORNER_RADIUS_DP),
                preferences.getInt(
                        KEY_SIMPLE_MENU_EDGE_DISTANCE,
                        DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP),
                preferences.getInt(
                        KEY_ICON_OPACITY,
                        DEFAULT_ICON_OPACITY_PERCENT),
                preferences.getBoolean(
                        KEY_CLOSE_MENU_WHEN_POINTER_LEAVES,
                        DEFAULT_CLOSE_MENU_WHEN_POINTER_LEAVES),
                hiddenTargetKeys,
                parseKeys(preferences.getString(KEY_TARGET_ORDER, "")),
                preferences.getInt(
                        KEY_CONTENT_CAPTURE_MODE,
                        DEFAULT_CONTENT_CAPTURE_MODE),
                preferences.getBoolean(
                        KEY_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED,
                        DEFAULT_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED),
                preferences.getStringSet(
                        KEY_ACCESSIBILITY_BLACKLISTED_PACKAGES,
                        Collections.emptySet()),
                longPressTimeoutMillis,
                preferences.getInt(
                        KEY_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT,
                        DEFAULT_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT),
                preferences.getInt(
                        KEY_MODERN_BLUR_RADIUS,
                        DEFAULT_MODERN_BLUR_RADIUS_DP),
                preferences.getInt(
                        KEY_MODERN_GLASS_OPACITY,
                        DEFAULT_MODERN_GLASS_OPACITY_PERCENT),
                preferences.getInt(KEY_LOG_LEVEL, DEFAULT_LOG_LEVEL),
                preferences.getInt(KEY_LOG_DESTINATION, DEFAULT_LOG_DESTINATION),
                preferences.getBoolean(KEY_PAUSE_AUTOMATIC_IN_GAMES, false),
                preferences.getStringSet(KEY_MANUAL_GAME_PACKAGES, Collections.emptySet()),
                preferences.getInt(KEY_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS,
                        DEFAULT_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS),
                preferences.getBoolean(KEY_SINGLE_FINGER_DRAG_ENABLED, true),
                preferences.getBoolean(KEY_TWO_FINGER_BIGBANG_ENABLED, true),
                preferences.getBoolean(KEY_DISABLE_SINGLE_FINGER_IN_LANDSCAPE,
                        DEFAULT_DISABLE_SINGLE_FINGER_IN_LANDSCAPE),
                preferences.getBoolean(KEY_MODERN_NATIVE_GLASS, true),
                preferences.getBoolean(KEY_STASH_ISLAND, true),
                preferences.getBoolean(KEY_PRESS_OCR_ENGINE, DEFAULT_PRESS_OCR_ENGINE));
    }

    /** Export-only switch; not part of the provider settings bundle or hooked processes. */
    static boolean readFullDiagnostics(Context context) {
        return context != null && context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FULL_DIAGNOSTICS, false);
    }

    static void writeFullDiagnostics(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_FULL_DIAGNOSTICS, enabled).apply();
    }

    public void saveLocal(Context context) {
        if (context == null) {
            return;
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_COLOR_MODE, colorMode)
                .putInt(KEY_CONTENT_CAPTURE_MODE, contentCaptureMode)
                .putInt(KEY_UI_STYLE, uiStyle)
                .putInt(KEY_EDGE_TRIGGER_DP, edgeTriggerDp)
                .putInt(KEY_SCROLL_SPEED, scrollSpeedDpPerSecond)
                .putBoolean(KEY_BLOCK_BACKGROUND_SCROLL, blockBackgroundScroll)
                .putBoolean(KEY_TEXT_SHARING_ENABLED, textSharingEnabled)
                .putBoolean(KEY_IMAGE_SHARING_ENABLED, imageSharingEnabled)
                .remove(KEY_TEXT_COPY_ENABLED)
                .remove(KEY_IMAGE_COPY_ENABLED)
                .putInt(KEY_SIMPLE_MENU_POSITION, simpleMenuPosition)
                .putInt(KEY_SIMPLE_MENU_OPACITY, simpleMenuOpacityPercent)
                .putInt(KEY_SIMPLE_MENU_CORNER_RADIUS, simpleMenuCornerRadiusDp)
                .putInt(KEY_SIMPLE_MENU_EDGE_DISTANCE, simpleMenuEdgeDistanceDp)
                .putInt(KEY_ICON_OPACITY, iconOpacityPercent)
                .putInt(KEY_MODERN_BLUR_RADIUS, modernBlurRadiusDp)
                .putBoolean(KEY_STASH_ISLAND, stashIslandEnabled)
                .putBoolean(KEY_PRESS_OCR_ENGINE, pressOcrEngine)
                .putBoolean(KEY_MODERN_NATIVE_GLASS, modernNativeGlassEnabled)
                .putInt(KEY_MODERN_GLASS_OPACITY, modernGlassOpacityPercent)
                .putBoolean(
                        KEY_CLOSE_MENU_WHEN_POINTER_LEAVES,
                        closeMenuWhenPointerLeaves)
                .putStringSet(KEY_HIDDEN_TARGETS, new LinkedHashSet<>(hiddenTargetKeys))
                .putString(KEY_TARGET_ORDER, joinKeys(targetOrder))
                .putBoolean(
                        KEY_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED,
                        accessibilityLandscapeRecognitionEnabled)
                .putStringSet(
                        KEY_ACCESSIBILITY_BLACKLISTED_PACKAGES,
                        new LinkedHashSet<>(accessibilityBlacklistedPackages))
                .putInt(
                        KEY_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS,
                        accessibilityLongPressTimeoutMillis)
                .putInt(
                        KEY_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT,
                        accessibilityRecognitionSensitivityPercent)
                .putInt(KEY_LOG_LEVEL, logLevel)
                .putInt(KEY_LOG_DESTINATION, logDestination)
                .putBoolean(KEY_PAUSE_AUTOMATIC_IN_GAMES, pauseAutomaticInGames)
                .putStringSet(KEY_MANUAL_GAME_PACKAGES, new LinkedHashSet<>(manualGamePackages))
                .putInt(KEY_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS,
                        twoFingerLongPressTimeoutMillis)
                .putBoolean(KEY_SINGLE_FINGER_DRAG_ENABLED, singleFingerDragEnabled)
                .putBoolean(KEY_TWO_FINGER_BIGBANG_ENABLED, twoFingerBigBangEnabled)
                .putBoolean(KEY_DISABLE_SINGLE_FINGER_IN_LANDSCAPE,
                        disableSingleFingerInLandscape)
                .apply();
        DragShareLog.configure(this);
        DragShareLog.i("DragShare/Settings", "logging configured level=" + logLevel
                + " destination=" + logDestination);
        context.getContentResolver().notifyChange(settingsUri(), null);
        context.getContentResolver().notifyChange(
                com.leaf.hyperdragshare.gestures.config.ConfigContract.RUNTIME_URI, null);
    }

    static DragShareSettings readFromProvider(Context portalContext) {
        if (portalContext == null) {
            return defaults();
        }
        try {
            Bundle result = portalContext.getContentResolver().call(
                    ImageStagingClient.BASE_URI,
                    METHOD_GET_SETTINGS,
                    null,
                    null);
            return fromBundle(result);
        } catch (Throwable ignored) {
            return defaults();
        }
    }

    Bundle toBundle() {
        Bundle result = new Bundle();
        result.putInt(KEY_COLOR_MODE, colorMode);
        result.putInt(KEY_CONTENT_CAPTURE_MODE, contentCaptureMode);
        result.putInt(KEY_UI_STYLE, uiStyle);
        result.putInt(KEY_EDGE_TRIGGER_DP, edgeTriggerDp);
        result.putInt(KEY_SCROLL_SPEED, scrollSpeedDpPerSecond);
        result.putBoolean(KEY_BLOCK_BACKGROUND_SCROLL, blockBackgroundScroll);
        result.putBoolean(KEY_TEXT_SHARING_ENABLED, textSharingEnabled);
        result.putBoolean(KEY_IMAGE_SHARING_ENABLED, imageSharingEnabled);
        // Keep an older injected process aligned until it reloads this module version.
        result.putBoolean(
                KEY_TEXT_COPY_ENABLED,
                isTargetVisible(TARGET_COPY_TEXT));
        result.putBoolean(
                KEY_IMAGE_COPY_ENABLED,
                isTargetVisible(TARGET_COPY_IMAGE));
        result.putInt(KEY_SIMPLE_MENU_POSITION, simpleMenuPosition);
        result.putInt(KEY_SIMPLE_MENU_OPACITY, simpleMenuOpacityPercent);
        result.putInt(KEY_SIMPLE_MENU_CORNER_RADIUS, simpleMenuCornerRadiusDp);
        result.putInt(KEY_SIMPLE_MENU_EDGE_DISTANCE, simpleMenuEdgeDistanceDp);
        result.putInt(KEY_ICON_OPACITY, iconOpacityPercent);
        result.putInt(KEY_MODERN_BLUR_RADIUS, modernBlurRadiusDp);
        result.putBoolean(KEY_STASH_ISLAND, stashIslandEnabled);
        result.putBoolean(KEY_PRESS_OCR_ENGINE, pressOcrEngine);
        result.putBoolean(KEY_MODERN_NATIVE_GLASS, modernNativeGlassEnabled);
        result.putInt(KEY_MODERN_GLASS_OPACITY, modernGlassOpacityPercent);
        result.putBoolean(KEY_CLOSE_MENU_WHEN_POINTER_LEAVES, closeMenuWhenPointerLeaves);
        result.putStringArrayList(KEY_HIDDEN_TARGETS, new ArrayList<>(hiddenTargetKeys));
        result.putStringArrayList(KEY_TARGET_ORDER, new ArrayList<>(targetOrder));
        result.putBoolean(
                KEY_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED,
                accessibilityLandscapeRecognitionEnabled);
        result.putStringArrayList(
                KEY_ACCESSIBILITY_BLACKLISTED_PACKAGES,
                new ArrayList<>(accessibilityBlacklistedPackages));
        result.putInt(
                KEY_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS,
                accessibilityLongPressTimeoutMillis);
        result.putInt(
                KEY_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT,
                accessibilityRecognitionSensitivityPercent);
        result.putInt(KEY_LOG_LEVEL, logLevel);
        result.putInt(KEY_LOG_DESTINATION, logDestination);
        result.putBoolean(KEY_PAUSE_AUTOMATIC_IN_GAMES, pauseAutomaticInGames);
        result.putStringArrayList(KEY_MANUAL_GAME_PACKAGES, new ArrayList<>(manualGamePackages));
        result.putInt(KEY_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS,
                twoFingerLongPressTimeoutMillis);
        result.putBoolean(KEY_SINGLE_FINGER_DRAG_ENABLED, singleFingerDragEnabled);
        result.putBoolean(KEY_TWO_FINGER_BIGBANG_ENABLED, twoFingerBigBangEnabled);
        result.putBoolean(KEY_DISABLE_SINGLE_FINGER_IN_LANDSCAPE,
                disableSingleFingerInLandscape);
        result.putBoolean(KEY_PRESS_OCR_ENGINE, pressOcrEngine);
        return result;
    }

    static DragShareSettings fromBundle(Bundle bundle) {
        if (bundle == null) {
            return defaults();
        }
        ArrayList<String> hiddenValues = bundle.getStringArrayList(KEY_HIDDEN_TARGETS);
        ArrayList<String> orderValues = bundle.getStringArrayList(KEY_TARGET_ORDER);
        ArrayList<String> accessibilityBlacklistValues = bundle.getStringArrayList(
                KEY_ACCESSIBILITY_BLACKLISTED_PACKAGES);
        Set<String> hiddenTargetKeys = migrateLegacyCopyTargetVisibility(
                hiddenValues == null
                        ? Collections.emptySet()
                        : new LinkedHashSet<>(hiddenValues),
                bundle.getBoolean(KEY_TEXT_COPY_ENABLED, true),
                bundle.getBoolean(KEY_IMAGE_COPY_ENABLED, true));
        return new DragShareSettings(
                bundle.getInt(KEY_COLOR_MODE, COLOR_LIGHT),
                bundle.getInt(KEY_UI_STYLE, DEFAULT_UI_STYLE),
                bundle.getInt(KEY_EDGE_TRIGGER_DP, DEFAULT_EDGE_TRIGGER_DP),
                bundle.getInt(
                        KEY_SCROLL_SPEED,
                        DEFAULT_SCROLL_SPEED_DP_PER_SECOND),
                bundle.getBoolean(
                        KEY_BLOCK_BACKGROUND_SCROLL,
                        DEFAULT_BLOCK_BACKGROUND_SCROLL),
                bundle.getBoolean(
                        KEY_TEXT_SHARING_ENABLED,
                        DEFAULT_TEXT_SHARING_ENABLED),
                bundle.getBoolean(
                        KEY_IMAGE_SHARING_ENABLED,
                        DEFAULT_IMAGE_SHARING_ENABLED),
                bundle.getInt(
                        KEY_SIMPLE_MENU_POSITION,
                        DEFAULT_SIMPLE_MENU_POSITION),
                bundle.getInt(
                        KEY_SIMPLE_MENU_OPACITY,
                        DEFAULT_SIMPLE_MENU_OPACITY_PERCENT),
                bundle.getInt(
                        KEY_SIMPLE_MENU_CORNER_RADIUS,
                        DEFAULT_SIMPLE_MENU_CORNER_RADIUS_DP),
                bundle.getInt(
                        KEY_SIMPLE_MENU_EDGE_DISTANCE,
                        DEFAULT_SIMPLE_MENU_EDGE_DISTANCE_DP),
                bundle.getInt(
                        KEY_ICON_OPACITY,
                        DEFAULT_ICON_OPACITY_PERCENT),
                bundle.getBoolean(
                        KEY_CLOSE_MENU_WHEN_POINTER_LEAVES,
                        DEFAULT_CLOSE_MENU_WHEN_POINTER_LEAVES),
                hiddenTargetKeys,
                orderValues == null ? Collections.emptyList() : orderValues,
                bundle.getInt(
                        KEY_CONTENT_CAPTURE_MODE,
                        DEFAULT_CONTENT_CAPTURE_MODE),
                bundle.getBoolean(
                        KEY_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED,
                        DEFAULT_ACCESSIBILITY_LANDSCAPE_RECOGNITION_ENABLED),
                accessibilityBlacklistValues == null
                        ? Collections.emptySet()
                        : new LinkedHashSet<>(accessibilityBlacklistValues),
                bundle.getInt(
                        KEY_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS,
                        DEFAULT_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS),
                bundle.getInt(
                        KEY_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT,
                        DEFAULT_ACCESSIBILITY_RECOGNITION_SENSITIVITY_PERCENT),
                bundle.getInt(
                        KEY_MODERN_BLUR_RADIUS,
                        DEFAULT_MODERN_BLUR_RADIUS_DP),
                bundle.getInt(
                        KEY_MODERN_GLASS_OPACITY,
                        DEFAULT_MODERN_GLASS_OPACITY_PERCENT),
                bundle.getInt(KEY_LOG_LEVEL, DEFAULT_LOG_LEVEL),
                bundle.getInt(KEY_LOG_DESTINATION, DEFAULT_LOG_DESTINATION),
                bundle.getBoolean(KEY_PAUSE_AUTOMATIC_IN_GAMES, false),
                bundle.containsKey(KEY_MANUAL_GAME_PACKAGES)
                        ? new LinkedHashSet<>(bundle.getStringArrayList(KEY_MANUAL_GAME_PACKAGES))
                        : Collections.emptySet(),
                bundle.getInt(KEY_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS,
                        DEFAULT_TWO_FINGER_LONG_PRESS_TIMEOUT_MILLIS),
                bundle.getBoolean(KEY_SINGLE_FINGER_DRAG_ENABLED, true),
                bundle.getBoolean(KEY_TWO_FINGER_BIGBANG_ENABLED, true),
                bundle.getBoolean(KEY_DISABLE_SINGLE_FINGER_IN_LANDSCAPE,
                        DEFAULT_DISABLE_SINGLE_FINGER_IN_LANDSCAPE),
                bundle.getBoolean(KEY_MODERN_NATIVE_GLASS, true),
                bundle.getBoolean(KEY_STASH_ISLAND, true),
                bundle.getBoolean(KEY_PRESS_OCR_ENGINE, DEFAULT_PRESS_OCR_ENGINE));
    }

    public boolean isDarkTheme(Context context) {
        return isDarkTheme(context.getResources().getConfiguration().uiMode);
    }

    public boolean isDarkTheme(int uiMode) {
        return colorMode == COLOR_DARK || (colorMode == COLOR_SYSTEM
                && (uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
    }

    public boolean isSharingEnabled(boolean image) {
        return image ? imageSharingEnabled : textSharingEnabled;
    }

    public boolean isPortalCaptureMode() {
        return contentCaptureMode == CONTENT_CAPTURE_PORTAL;
    }

    public boolean isAccessibilityCaptureMode() {
        return contentCaptureMode == CONTENT_CAPTURE_ACCESSIBILITY;
    }

    public boolean isModernStyle() {
        return uiStyle == STYLE_MODERN;
    }

    public boolean isAccessibilityPackageBlacklisted(String packageName) {
        return packageName != null && accessibilityBlacklistedPackages.contains(packageName);
    }

    public boolean isAccessibilityRecognitionEnabledForOrientation(int orientation) {
        return accessibilityLandscapeRecognitionEnabled
                || orientation != Configuration.ORIENTATION_LANDSCAPE;
    }

    public int resolvePressConfirmationTimeoutMillis() {
        return accessibilityLongPressTimeoutMillis;
    }

    public int resolveTwoFingerPressConfirmationTimeoutMillis() {
        return twoFingerLongPressTimeoutMillis;
    }

    public float accessibilityTouchSlopMultiplier() {
        return accessibilityRecognitionSensitivityPercent / 100f;
    }

    public boolean isTargetVisible(String key) {
        return key != null && !hiddenTargetKeys.contains(key);
    }

    static Uri settingsUri() {
        return Uri.parse(SETTINGS_URI_VALUE);
    }

    private static Set<String> migrateLegacyCopyTargetVisibility(
            Set<String> hiddenTargetKeys,
            boolean textCopyEnabled,
            boolean imageCopyEnabled) {
        LinkedHashSet<String> hidden = new LinkedHashSet<>(normalizeHiddenTargetKeys(
                hiddenTargetKeys));
        if (!textCopyEnabled) {
            hidden.add(TARGET_COPY_TEXT);
        }
        if (!imageCopyEnabled) {
            hidden.add(TARGET_COPY_IMAGE);
        }
        return hidden;
    }

    private static Set<String> normalizeHiddenTargetKeys(Set<String> hiddenTargetKeys) {
        LinkedHashSet<String> hidden = new LinkedHashSet<>();
        if (hiddenTargetKeys != null) {
            hidden.addAll(hiddenTargetKeys);
        }
        if (hidden.remove(TARGET_COPY)) {
            hidden.add(TARGET_COPY_TEXT);
            hidden.add(TARGET_COPY_IMAGE);
        }
        return hidden;
    }

    private static Set<String> immutableKeys(Collection<String> values) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.trim().isEmpty()) {
                    result.add(value);
                }
            }
        }
        return Collections.unmodifiableSet(result);
    }

    private static List<String> immutableKeysAsList(Collection<String> values) {
        ArrayList<String> result = new ArrayList<>();
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.trim().isEmpty() && !result.contains(value)) {
                    result.add(value);
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    private static String joinKeys(List<String> values) {
        StringBuilder result = new StringBuilder();
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value == null || value.trim().isEmpty() || value.indexOf('\n') >= 0) {
                continue;
            }
            if (result.length() > 0) {
                result.append('\n');
            }
            result.append(value);
        }
        return result.toString();
    }

    private static List<String> parseKeys(String encoded) {
        ArrayList<String> result = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) {
            return result;
        }
        String[] values = encoded.split("\\n");
        Collections.addAll(result, values);
        return result;
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static int normalizeSimpleMenuPosition(int position) {
        return position >= SIMPLE_MENU_POSITION_TOP && position <= SIMPLE_MENU_POSITION_DRAG_EDGE
                ? position
                : DEFAULT_SIMPLE_MENU_POSITION;
    }

    private static int normalizeContentCaptureMode(int mode) {
        return mode == CONTENT_CAPTURE_ACCESSIBILITY
                ? CONTENT_CAPTURE_ACCESSIBILITY
                : CONTENT_CAPTURE_PORTAL;
    }

    private static int normalizeAccessibilityLongPressTimeout(int timeoutMillis) {
        // Older builds persisted 0 as a "follow system" sentinel.
        if (timeoutMillis == 0) return DEFAULT_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS;
        return clamp(
                timeoutMillis,
                MIN_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS,
                MAX_ACCESSIBILITY_LONG_PRESS_TIMEOUT_MILLIS);
    }

    private static int normalizeLogLevel(int level) {
        if (level == LOG_LEVEL_DISABLED || level == LOG_LEVEL_DEBUG) {
            return level;
        }
        return LOG_LEVEL_INFO;
    }

    private static int normalizeLogDestination(int destination) {
        return destination == LOG_DESTINATION_FILE
                ? LOG_DESTINATION_FILE
                : LOG_DESTINATION_SYSTEM;
    }
}
