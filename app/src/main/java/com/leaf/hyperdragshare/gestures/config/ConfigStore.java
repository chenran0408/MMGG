package com.leaf.hyperdragshare.gestures.config;

import android.content.Context;
import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

public final class ConfigStore {
    private static final String KEY_DOUBLE_PIN_MIGRATED = "double_pin_migrated_v1";
    private static final String KEY_OUTSIDE_OPT_IN_MIGRATED = "outside_opt_in_migrated_v1";
    private static final String KEY_ORIENTATION_BEHAVIOR_MIGRATED =
            "orientation_behavior_migrated_v1";
    private static final String KEY_HONEYCOMB_BACKGROUND_V2_MIGRATED =
            "honeycomb_background_v2_migrated";
    private static final String KEY_HONEYCOMB_BACKGROUND_V3_MIGRATED =
            "honeycomb_background_v3_migrated";
    private static final String KEY_MORE_APPS_TARGET_MIGRATED = "more_apps_target_migrated_v1";
    private static final String[] DEFAULT_BOTTOM_PACKAGES = {"com.ss.android.article.news", "tv.danmaku.bili", "com.twitter.android", "nu.gpu.nagram", "com.tencent.mm", "com.ss.android.yumme.video", "com.xingin.xhs", "com.xunmeng.pinduoduo", "com.miui.calculator", "com.android.purebilibili", "com.zhiliaoapp.musically", "com.tencent.mobileqq", "com.tencent.tmgp.sgame"};
    private static final String[] DEFAULT_HONEYCOMB_PACKAGES = {"com.trim.app", "com.ss.android.ugc.aweme", "com.taobao.idlefish", "tv.danmaku.bili", "com.autonavi.minimap", "com.ss.android.yumme.video", "com.ss.android.article.news", "com.jingdong.app.mall", "com.coolapk.market", "com.xunmeng.pinduoduo", "com.taobao.taobao", "com.tencent.tmgp.sgame", "com.tencent.mm", "com.miui.calculator", "com.miui.gallery", "com.xingin.xhs", "com.eg.android.AlipayGphone", "com.android.purebilibili", "com.openai.chatgpt", "com.android.chrome", "com.anthropic.claude", "com.deepseek.chat", "ai.x.grok", "nu.gpu.nagram", "com.tencent.mobileqq", "com.tencent.androidqqmail", "com.android.vending", "com.zhiliaoapp.musically", "com.twitter.android"};
    private final Context context;
    private final SharedPreferences preferences;
    private final Handler uiHandler;
    private final Runnable notifyHost = this::notifyChanged;

    public ConfigStore(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences(ConfigContract.PREFS, Context.MODE_PRIVATE);
        uiHandler = new Handler(Looper.getMainLooper());
        seedDefaultsIfNeeded(this.context, preferences);
        migrateOutsideOptInIfNeeded(preferences);
        migrateUnifiedActionsIfNeeded(preferences);
        migrateDoubleTapPinIfNeeded(preferences);
        migrateSelectedAppNameIfNeeded(preferences);
        migrateOrientationBehaviorIfNeeded(preferences);
        migrateHoneycombBackgroundIfNeeded(preferences);
        migrateHoneycombWallpaperDefaultIfNeeded(preferences);
        if (migrateMoreAppsTargets(preferences)) notifyChanged();
        ensureNativeWindowScaleDefaults(preferences);
        ensureHoneycombPositions(preferences);
    }

    public static int bottomAnimationSpeed(SharedPreferences prefs) {
        int speed = prefs.getInt(ConfigContract.KEY_BOTTOM_ANIMATION_SPEED,
                prefs.getInt(ConfigContract.KEY_FAN_ANIMATION_SPEED, ConfigContract.DEFAULT_BOTTOM_ANIMATION_SPEED));
        return Math.max(ConfigContract.MIN_FAN_ANIMATION_SPEED, Math.min(ConfigContract.MAX_FAN_ANIMATION_SPEED, speed));
    }

    public static boolean bottomTriggerHaptic(SharedPreferences prefs) {
        return prefs.getBoolean(ConfigContract.KEY_BOTTOM_TRIGGER_HAPTIC,
                prefs.getBoolean(ConfigContract.KEY_HAPTIC, ConfigContract.DEFAULT_BOTTOM_TRIGGER_HAPTIC));
    }

    public static int fanLayoutMode(SharedPreferences prefs) {
        int fallback = prefs.contains(ConfigContract.KEY_FAN_FIXED_SEVEN_ROWS)
                ? ConfigContract.FAN_LAYOUT_SMART : ConfigContract.DEFAULT_FAN_LAYOUT_MODE;
        int mode = prefs.getInt(ConfigContract.KEY_FAN_LAYOUT_MODE, fallback);
        return mode == ConfigContract.FAN_LAYOUT_FIXED_SEVEN ? ConfigContract.FAN_LAYOUT_SMART
                : Math.max(ConfigContract.FAN_LAYOUT_SMART, Math.min(ConfigContract.FAN_LAYOUT_CUSTOM, mode));
    }

    public SharedPreferences preferences() {
        return preferences;
    }

    public List<AppTarget> getTargets() {
        ArrayList<AppTarget> result = new ArrayList<>();
        String raw = preferences.getString(ConfigContract.KEY_COMPONENTS, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                Object value = array.opt(i);
                AppTarget target = value instanceof JSONObject
                        ? AppTarget.fromJson((JSONObject) value)
                        : new AppTarget(array.optString(i, ""));
                if (target != null && (target.isBuiltIn() || target.isShortcut() || target.componentName() != null)
                        && !result.contains(target)) {
                    result.add(target);
                }
            }
        } catch (Exception ignored) {
            // A malformed list is treated as empty; the settings UI can repair it.
        }
        return result;
    }

    public void setTargets(List<AppTarget> targets) {
        JSONArray array = new JSONArray();
        int count = Math.min(ConfigContract.MAX_FAN_MAX_TARGETS, targets.size());
        for (int i = 0; i < count; i++) {
            array.put(targets.get(i).toJson());
        }
        preferences.edit().putString(ConfigContract.KEY_COMPONENTS, array.toString()).apply();
        notifyChanged();
    }

    public List<AppTarget> getHoneycombTargets() {
        ArrayList<AppTarget> result = new ArrayList<>();
        String raw = preferences.getString(ConfigContract.KEY_HONEYCOMB_COMPONENTS, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < Math.min(ConfigContract.MAX_HONEYCOMB_MAX_TARGETS,
                    array.length()); i++) {
                AppTarget target = readHoneycombTarget(array, i);
                if (target != null && (target.isBuiltIn() || target.isShortcut() || target.componentName() != null)
                        && !result.contains(target)) result.add(target);
            }
        } catch (Exception ignored) { }
        return result;
    }

    public void setHoneycombTargets(List<AppTarget> targets) {
        setHoneycombTargets(targets, null);
    }

    public void setHoneycombTargets(List<AppTarget> targets, HoneycombPositions draft) {
        JSONArray array = new JSONArray();
        for (AppTarget target : targets) {
            if (array.length() >= ConfigContract.MAX_HONEYCOMB_MAX_TARGETS) break;
            if (target != null && (target.isBuiltIn() || target.isShortcut() || target.componentName() != null)) {
                array.put(target.toJson());
            }
        }
        synchronized (ConfigStore.class) {
            List<String> owners = honeycombOwners(array.toString());
            HoneycombPositions positions = draft == null
                    ? HoneycombPositions.read(preferences.getString(ConfigContract.KEY_HONEYCOMB_POSITIONS, ""),
                            owners, visibleHoneycombCount(preferences))
                    : draft.reconcile(owners);
            preferences.edit().putString(ConfigContract.KEY_HONEYCOMB_COMPONENTS, array.toString())
                    .putString(ConfigContract.KEY_HONEYCOMB_POSITIONS, positions.serialize()).apply();
        }
        notifyChanged();
    }

    private static AppTarget readHoneycombTarget(JSONArray array, int index) {
        Object value = array.opt(index);
        if (value instanceof String) {
            AppTarget legacy = new AppTarget((String) value);
            return legacy.componentName() == null ? null : legacy;
        }
        return AppTarget.fromJson(array.optJSONObject(index));
    }

    private static List<String> honeycombOwners(String raw) {
        ArrayList<String> owners = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < Math.min(array.length(), ConfigContract.MAX_HONEYCOMB_MAX_TARGETS); i++) {
                AppTarget target = readHoneycombTarget(array, i);
                if (target != null && !owners.contains(target.positionIdentity())) owners.add(target.positionIdentity());
            }
        } catch (Exception ignored) { }
        return owners;
    }

    private static int visibleHoneycombCount(SharedPreferences prefs) {
        return Math.max(ConfigContract.MIN_HONEYCOMB_MAX_TARGETS, Math.min(
                ConfigContract.MAX_HONEYCOMB_MAX_TARGETS, prefs.getInt(
                ConfigContract.KEY_HONEYCOMB_MAX_TARGETS, ConfigContract.DEFAULT_HONEYCOMB_MAX_TARGETS)));
    }

    public static synchronized void ensureHoneycombPositions(SharedPreferences prefs) {
        String old = prefs.getString(ConfigContract.KEY_HONEYCOMB_POSITIONS, "");
        HoneycombPositions positions = HoneycombPositions.read(old, honeycombOwners(prefs.getString(
                ConfigContract.KEY_HONEYCOMB_COMPONENTS, "[]")), visibleHoneycombCount(prefs));
        String updated = positions.serialize();
        if (!updated.equals(old)) prefs.edit().putString(ConfigContract.KEY_HONEYCOMB_POSITIONS, updated).apply();
    }

    public HoneycombPositions getHoneycombPositions() {
        ensureHoneycombPositions(preferences);
        return HoneycombPositions.read(preferences.getString(ConfigContract.KEY_HONEYCOMB_POSITIONS, ""),
                honeycombOwners(preferences.getString(ConfigContract.KEY_HONEYCOMB_COMPONENTS, "[]")),
                visibleHoneycombCount(preferences));
    }

    public void swapHoneycombSlots(int first, int second) {
        synchronized (ConfigStore.class) {
            preferences.edit().putString(ConfigContract.KEY_HONEYCOMB_POSITIONS,
                    getHoneycombPositions().swap(first, second).serialize()).apply();
        }
        notifyChanged();
    }

    public void compactHoneycombPositions() {
        synchronized (ConfigStore.class) {
            HoneycombPositions positions = HoneycombPositions.compact(honeycombOwners(preferences.getString(
                    ConfigContract.KEY_HONEYCOMB_COMPONENTS, "[]")), visibleHoneycombCount(preferences));
            preferences.edit().putString(ConfigContract.KEY_HONEYCOMB_POSITIONS, positions.serialize()).apply();
        }
        notifyChanged();
    }

    public void resetHoneycombTuning() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_HONEYCOMB_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_MODE,
                        ConfigContract.DEFAULT_HONEYCOMB_MODE)
                .putInt(ConfigContract.KEY_HONEYCOMB_ICON_SIZE_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_ICON_SIZE_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_SPACING_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_SPACING_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_ANIMATION_SPEED,
                        ConfigContract.DEFAULT_HONEYCOMB_ANIMATION_SPEED)
                .putInt(ConfigContract.KEY_HONEYCOMB_INERTIA,
                        ConfigContract.DEFAULT_HONEYCOMB_INERTIA)
                .putInt(ConfigContract.KEY_HONEYCOMB_CENTER_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_CENTER_SCALE)
                .putInt(ConfigContract.KEY_HONEYCOMB_EDGE_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_EDGE_SCALE)
                .putInt(ConfigContract.KEY_HONEYCOMB_SELECTION_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_SELECTION_SCALE)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_SHOW_SELECTED_NAME,
                        ConfigContract.DEFAULT_HONEYCOMB_SHOW_SELECTED_NAME)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_EMPTY_TAP_CLOSE,
                        ConfigContract.DEFAULT_HONEYCOMB_EMPTY_TAP_CLOSE)
                .putInt(ConfigContract.KEY_HONEYCOMB_MAX_TARGETS,
                        ConfigContract.DEFAULT_HONEYCOMB_MAX_TARGETS)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_FOLLOW_FINGER,
                        ConfigContract.DEFAULT_HONEYCOMB_FOLLOW_FINGER)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_LANDSCAPE_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_FIXED_X_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_FIXED_X_PERCENT)
                .putInt(ConfigContract.KEY_HONEYCOMB_FIXED_Y_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_FIXED_Y_PERCENT)
                .putInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_STYLE,
                        ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_STYLE)
                .putInt(ConfigContract.KEY_HONEYCOMB_BLUR_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_BLUR_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_DIM_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_DIM_PERCENT)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_APP_BACKGROUND_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_APP_BACKGROUND_ENABLED)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_LIVE_BLUR_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_LIVE_BLUR_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_DIM_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_DIM_PERCENT)
                .putInt(ConfigContract.KEY_HONEYCOMB_DISC_SIZE_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_DISC_SIZE_PERCENT)
                .apply();
        notifyChanged();
    }

    public void resetHoneycombLayoutSettings() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_HONEYCOMB_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_MODE,
                        ConfigContract.DEFAULT_HONEYCOMB_MODE)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_EMPTY_TAP_CLOSE,
                        ConfigContract.DEFAULT_HONEYCOMB_EMPTY_TAP_CLOSE)
                .putInt(ConfigContract.KEY_HONEYCOMB_MAX_TARGETS,
                        ConfigContract.DEFAULT_HONEYCOMB_MAX_TARGETS)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_FOLLOW_FINGER,
                        ConfigContract.DEFAULT_HONEYCOMB_FOLLOW_FINGER)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_LANDSCAPE_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_FIXED_X_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_FIXED_X_PERCENT)
                .putInt(ConfigContract.KEY_HONEYCOMB_FIXED_Y_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_FIXED_Y_PERCENT)
                .putInt(ConfigContract.KEY_HONEYCOMB_ICON_SIZE_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_ICON_SIZE_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_SPACING_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_SPACING_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_DISC_SIZE_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_DISC_SIZE_PERCENT)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_SHOW_SELECTED_NAME,
                        ConfigContract.DEFAULT_HONEYCOMB_SHOW_SELECTED_NAME)
                .putInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_STYLE,
                        ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_STYLE)
                .putInt(ConfigContract.KEY_HONEYCOMB_BLUR_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_BLUR_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_DIM_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_DIM_PERCENT)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_APP_BACKGROUND_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_APP_BACKGROUND_ENABLED)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_LIVE_BLUR_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_LIVE_BLUR_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_DIM_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_DIM_PERCENT)
                .apply();
        notifyChanged();
    }

    public void resetHoneycombAnimationSettings() {
        preferences.edit()
                .putInt(ConfigContract.KEY_HONEYCOMB_ANIMATION_SPEED,
                        ConfigContract.DEFAULT_HONEYCOMB_ANIMATION_SPEED)
                .putInt(ConfigContract.KEY_HONEYCOMB_INERTIA,
                        ConfigContract.DEFAULT_HONEYCOMB_INERTIA)
                .putInt(ConfigContract.KEY_HONEYCOMB_CENTER_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_CENTER_SCALE)
                .putInt(ConfigContract.KEY_HONEYCOMB_EDGE_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_EDGE_SCALE)
                .putInt(ConfigContract.KEY_HONEYCOMB_SELECTION_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_SELECTION_SCALE)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_CENTERED_SYSTEM_ANIMATION,
                        ConfigContract.DEFAULT_HONEYCOMB_CENTERED_SYSTEM_ANIMATION)
                .apply();
        notifyChanged();
    }

    public void resetGeneralSettings() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_ENABLED, ConfigContract.DEFAULT_ENABLED)
                .putBoolean(ConfigContract.KEY_HAPTIC, ConfigContract.DEFAULT_HAPTIC)
                .putBoolean(ConfigContract.KEY_MORE_APPS_ENHANCED,
                        ConfigContract.DEFAULT_MORE_APPS_ENHANCED)
                .putBoolean(ConfigContract.KEY_SHOW_SELECTED_APP_NAME,
                        ConfigContract.DEFAULT_SHOW_SELECTED_APP_NAME)
                .putBoolean(ConfigContract.KEY_FORCE_CIRCULAR_ICONS,
                        ConfigContract.DEFAULT_FORCE_CIRCULAR_ICONS)
                .putInt(ConfigContract.KEY_SELECTION_TRANSFORM_LEVEL,
                        ConfigContract.DEFAULT_SELECTION_TRANSFORM_LEVEL)
                .apply();
        notifyChanged();
    }

    public void resetAnimationSettings() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_FAN_SHADOW, ConfigContract.DEFAULT_FAN_SHADOW)
                .putBoolean(ConfigContract.KEY_FAN_ANIMATIONS_ENABLED,
                        ConfigContract.DEFAULT_FAN_ANIMATIONS_ENABLED)
                .putInt(ConfigContract.KEY_FAN_ANIMATION_SPEED,
                        ConfigContract.DEFAULT_FAN_ANIMATION_SPEED)
                .putInt(ConfigContract.KEY_BOTTOM_ANIMATION_SPEED,
                        ConfigContract.DEFAULT_BOTTOM_ANIMATION_SPEED)
                .putBoolean(ConfigContract.KEY_BOTTOM_TRIGGER_HAPTIC,
                        ConfigContract.DEFAULT_BOTTOM_TRIGGER_HAPTIC)
                .putInt(ConfigContract.KEY_FAN_REVEAL_AMOUNT,
                        ConfigContract.DEFAULT_FAN_REVEAL_AMOUNT)
                .putInt(ConfigContract.KEY_FAN_ROTATION_DEGREES,
                        ConfigContract.DEFAULT_FAN_ROTATION_DEGREES)
                .putInt(ConfigContract.KEY_FAN_SELECTION_SCALE_PERCENT,
                        ConfigContract.DEFAULT_FAN_SELECTION_SCALE_PERCENT)
                .putBoolean(ConfigContract.KEY_FAN_SELECTION_RING,
                        ConfigContract.DEFAULT_FAN_SELECTION_RING)
                .apply();
        notifyChanged();
    }

    public void resetBottomGestureSettings() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_LEFT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_LEFT_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_RIGHT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_RIGHT_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_FULLSCREEN,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_FULLSCREEN)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_FULLSCREEN,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_FULLSCREEN)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM)

                .putBoolean(ConfigContract.KEY_BOTTOM_FULLSCREEN,
                        ConfigContract.DEFAULT_BOTTOM_FULLSCREEN)
                .putBoolean(ConfigContract.KEY_BOTTOM_HONEYCOMB_FREEFORM,
                        ConfigContract.DEFAULT_BOTTOM_HONEYCOMB_FREEFORM)
                .putBoolean(ConfigContract.KEY_FAN_FIXED_SEVEN_ROWS,
                        ConfigContract.DEFAULT_FAN_FIXED_SEVEN_ROWS)
                .putInt(ConfigContract.KEY_FAN_LAYOUT_MODE,
                        ConfigContract.DEFAULT_FAN_LAYOUT_MODE)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_OUTER_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_OUTER_COUNT)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_MIDDLE_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_MIDDLE_COUNT)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_INNER_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_INNER_COUNT)
                .putInt(ConfigContract.KEY_HOT_WIDTH_PERCENT,
                        ConfigContract.DEFAULT_HOT_WIDTH_PERCENT)
                .putInt(ConfigContract.KEY_HOT_HEIGHT_PERCENT,
                        ConfigContract.DEFAULT_HOT_HEIGHT_PERCENT)
                .putInt(ConfigContract.KEY_HOT_BOTTOM_GAP_DP,
                        ConfigContract.DEFAULT_HOT_BOTTOM_GAP_DP)
                .putInt(ConfigContract.KEY_TRIGGER_PERCENT,
                        ConfigContract.DEFAULT_TRIGGER_PERCENT)
                .putInt(ConfigContract.KEY_SELECTION_RADIUS_PERCENT,
                        ConfigContract.DEFAULT_SELECTION_RADIUS_PERCENT)
                .putInt(ConfigContract.KEY_ICON_SIZE_DP,
                        ConfigContract.DEFAULT_ICON_SIZE_DP)
                .putInt(ConfigContract.KEY_FAN_MAX_TARGETS,
                        ConfigContract.DEFAULT_FAN_MAX_TARGETS)
                .apply();
        notifyChanged();
    }

    public void resetBottomOrientationSettings(boolean landscape) {
        SharedPreferences.Editor editor = preferences.edit();
        if (landscape) {
            editor.putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_ENABLED,
                            ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_ENABLED)
                    .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED,
                            ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED)
                    .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_FULLSCREEN,
                            ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_FULLSCREEN)
                    .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM,
                            ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM);
        } else {
            editor.putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_ENABLED,
                            ConfigContract.DEFAULT_BOTTOM_PORTRAIT_ENABLED)
                    .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED,
                            ConfigContract.DEFAULT_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED)
                    .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_FULLSCREEN,
                            ConfigContract.DEFAULT_BOTTOM_PORTRAIT_FULLSCREEN)
                    .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM,
                            ConfigContract.DEFAULT_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM)

                    ;
        }
        editor.apply();
        notifyChanged();
    }

    public void resetBottomTriggerSettings() {
        preferences.edit()
                .putInt(ConfigContract.KEY_HOT_WIDTH_PERCENT,
                        ConfigContract.DEFAULT_HOT_WIDTH_PERCENT)
                .putInt(ConfigContract.KEY_HOT_HEIGHT_PERCENT,
                        ConfigContract.DEFAULT_HOT_HEIGHT_PERCENT)
                .putInt(ConfigContract.KEY_HOT_BOTTOM_GAP_DP,
                        ConfigContract.DEFAULT_HOT_BOTTOM_GAP_DP)
                .putInt(ConfigContract.KEY_TRIGGER_PERCENT,
                        ConfigContract.DEFAULT_TRIGGER_PERCENT)
                .putInt(ConfigContract.KEY_SELECTION_RADIUS_PERCENT,
                        ConfigContract.DEFAULT_SELECTION_RADIUS_PERCENT)
                .putInt(ConfigContract.KEY_BOTTOM_HONEYCOMB_SETTLE_MS,
                        ConfigContract.DEFAULT_BOTTOM_HONEYCOMB_SETTLE_MS)
                .apply();
        notifyChanged();
    }

    public void resetBottomLayoutSettings() {
        resetFanLayoutSettings();
        preferences.edit()
                .putInt(ConfigContract.KEY_ICON_SIZE_DP, ConfigContract.DEFAULT_ICON_SIZE_DP)
                .putInt(ConfigContract.KEY_FAN_MAX_TARGETS,
                        ConfigContract.DEFAULT_FAN_MAX_TARGETS)
                .apply();
        notifyChanged();
    }

    public void resetFanLayoutSettings() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_FAN_FIXED_SEVEN_ROWS,
                        ConfigContract.DEFAULT_FAN_FIXED_SEVEN_ROWS)
                .putInt(ConfigContract.KEY_FAN_LAYOUT_MODE,
                        ConfigContract.DEFAULT_FAN_LAYOUT_MODE)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_OUTER_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_OUTER_COUNT)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_MIDDLE_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_MIDDLE_COUNT)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_INNER_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_INNER_COUNT)
                .apply();
        notifyChanged();
    }

    public void resetWindowSettings() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED,
                        ConfigContract.DEFAULT_CUSTOM_WINDOW_BOUNDS_ENABLED)
                .putBoolean(ConfigContract.KEY_CUSTOM_WINDOW_PORTRAIT_ENABLED,
                        ConfigContract.DEFAULT_CUSTOM_WINDOW_PORTRAIT_ENABLED)
                .putBoolean(ConfigContract.KEY_CUSTOM_WINDOW_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_CUSTOM_WINDOW_LANDSCAPE_ENABLED)
                .putBoolean(ConfigContract.KEY_PORTRAIT_PROPORTIONAL_SIZE_ENABLED,
                        ConfigContract.DEFAULT_PORTRAIT_PROPORTIONAL_SIZE_ENABLED)
                .putBoolean(ConfigContract.KEY_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED,
                        ConfigContract.DEFAULT_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED)
                .putInt(ConfigContract.KEY_PORTRAIT_NATIVE_SCALE_PERCENT,
                        ConfigContract.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT)
                .putInt(ConfigContract.KEY_LANDSCAPE_NATIVE_SCALE_PERCENT,
                        ConfigContract.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT)
                .putInt(ConfigContract.KEY_WIDTH_PERCENT,
                        ConfigContract.DEFAULT_WIDTH_PERCENT)
                .putInt(ConfigContract.KEY_HEIGHT_PERCENT,
                        ConfigContract.DEFAULT_HEIGHT_PERCENT)
                .putInt(ConfigContract.KEY_POSITION_X, ConfigContract.DEFAULT_POSITION_X)
                .putInt(ConfigContract.KEY_POSITION_Y, ConfigContract.DEFAULT_POSITION_Y)
                .putInt(ConfigContract.KEY_LANDSCAPE_WIDTH_PERCENT,
                        ConfigContract.DEFAULT_LANDSCAPE_WIDTH_PERCENT)
                .putInt(ConfigContract.KEY_LANDSCAPE_HEIGHT_PERCENT,
                        ConfigContract.DEFAULT_LANDSCAPE_HEIGHT_PERCENT)
                .putInt(ConfigContract.KEY_LANDSCAPE_POSITION_X,
                        ConfigContract.DEFAULT_LANDSCAPE_POSITION_X)
                .putInt(ConfigContract.KEY_LANDSCAPE_POSITION_Y,
                        ConfigContract.DEFAULT_LANDSCAPE_POSITION_Y)
                .apply();
        notifyChanged();
    }

    public void resetOutsideSettings() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_OUTSIDE_ENABLED,
                        ConfigContract.DEFAULT_OUTSIDE_ENABLED)
                .putBoolean(ConfigContract.KEY_OUTSIDE_PORTRAIT_ENABLED,
                        ConfigContract.DEFAULT_OUTSIDE_PORTRAIT_ENABLED)
                .putBoolean(ConfigContract.KEY_OUTSIDE_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_OUTSIDE_LANDSCAPE_ENABLED)
                .putInt(ConfigContract.KEY_OUTSIDE_SINGLE_ACTION,
                        ConfigContract.DEFAULT_OUTSIDE_SINGLE_ACTION)
                .putInt(ConfigContract.KEY_OUTSIDE_DOUBLE_ACTION,
                        ConfigContract.DEFAULT_OUTSIDE_DOUBLE_ACTION)
                .putInt(ConfigContract.KEY_OUTSIDE_LONG_ACTION,
                        ConfigContract.DEFAULT_OUTSIDE_LONG_ACTION)
                .putInt(ConfigContract.KEY_OUTSIDE_TAP_WINDOW_MS,
                        ConfigContract.DEFAULT_OUTSIDE_TAP_WINDOW_MS)
                .apply();
        notifyChanged();
    }

    public void resetBottomTargets() {
        resetTargets(ConfigContract.KEY_COMPONENTS, DEFAULT_BOTTOM_PACKAGES, true);
    }

    public void resetHoneycombTargets() {
        resetTargets(ConfigContract.KEY_HONEYCOMB_COMPONENTS,
                DEFAULT_HONEYCOMB_PACKAGES, false);
    }

    public List<AppTarget> presetTargets(boolean honeycomb) {
        JSONArray array = defaultTargets(honeycomb ? DEFAULT_HONEYCOMB_PACKAGES : DEFAULT_BOTTOM_PACKAGES, !honeycomb);
        List<AppTarget> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            AppTarget target = AppTarget.fromJson(array.optJSONObject(i));
            if (!result.contains(target)) result.add(target);
        }
        return result;
    }

    private JSONArray defaultTargets(String[] packages, boolean ensureMinimum) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> activities = context.getPackageManager().queryIntentActivities(intent, 0);
        Map<String, ComponentName> byPackage = new HashMap<>();
        for (ResolveInfo item : activities) {
            if (item.activityInfo != null) {
                byPackage.putIfAbsent(item.activityInfo.packageName,
                        new ComponentName(item.activityInfo.packageName, item.activityInfo.name));
            }
        }
        JSONArray defaults = installedTargets(byPackage, packages);
        if (ensureMinimum && defaults.length() < 3) {
            for (ComponentName component : byPackage.values()) {
                if (context.getPackageName().equals(component.getPackageName())) continue;
                defaults.put(new AppTarget(component.flattenToString()).toJson());
                if (defaults.length() >= 6) break;
            }
        }
        defaults.put(AppTarget.moreApps().toJson());
        return defaults;
    }

    private void resetTargets(String key, String[] packages, boolean ensureMinimum) {
        JSONArray defaults = defaultTargets(packages, ensureMinimum);
        if (ConfigContract.KEY_HONEYCOMB_COMPONENTS.equals(key)) {
            synchronized (ConfigStore.class) {
                ensureHoneycombPositions(preferences);
                HoneycombPositions positions = HoneycombPositions.read(preferences.getString(
                        ConfigContract.KEY_HONEYCOMB_POSITIONS, ""), honeycombOwners(defaults.toString()),
                        Math.max(visibleHoneycombCount(preferences), defaults.length()));
                preferences.edit().putString(key, defaults.toString())
                        .putInt(ConfigContract.KEY_HONEYCOMB_MAX_TARGETS,
                                Math.max(visibleHoneycombCount(preferences), defaults.length()))
                        .putString(ConfigContract.KEY_HONEYCOMB_POSITIONS, positions.serialize()).apply();
            }
        } else preferences.edit().putString(key, defaults.toString())
                .putInt(ConfigContract.KEY_FAN_MAX_TARGETS, Math.max(preferences.getInt(
                        ConfigContract.KEY_FAN_MAX_TARGETS, ConfigContract.DEFAULT_FAN_MAX_TARGETS),
                        defaults.length()))
                .apply();
        notifyChanged();
    }

    public void putBoolean(String key, boolean value) {
        preferences.edit().putBoolean(key, value).apply();
        scheduleNotification();
    }

    public void setBottomCornerZone(int width, int height, int gapDp, int distance, boolean left, boolean right) {
        preferences.edit()
                .putInt(ConfigContract.KEY_HOT_WIDTH_PERCENT, width)
                .putInt(ConfigContract.KEY_HOT_HEIGHT_PERCENT, height)
                .putInt(ConfigContract.KEY_HOT_BOTTOM_GAP_DP, gapDp)
                .putInt(ConfigContract.KEY_TRIGGER_PERCENT, distance)
                .putBoolean(ConfigContract.KEY_BOTTOM_LEFT_ENABLED, left)
                .putBoolean(ConfigContract.KEY_BOTTOM_RIGHT_ENABLED, right)
                .apply();
        notifyChanged();
    }

    public void putInt(String key, int value) {
        preferences.edit().putInt(key, value).apply();
        scheduleNotification();
    }

    public void putFloat(String key, float value) {
        preferences.edit().putFloat(key, value).apply();
        scheduleNotification();
    }

    private void scheduleNotification() {
        uiHandler.removeCallbacks(notifyHost);
        uiHandler.postDelayed(notifyHost, 120L);
    }

    private static boolean migrateMoreAppsTargets(SharedPreferences preferences) {
        if (preferences.getBoolean(KEY_MORE_APPS_TARGET_MIGRATED, false)) return false;
        SharedPreferences.Editor editor = preferences.edit()
                .putBoolean(KEY_MORE_APPS_TARGET_MIGRATED, true);
        boolean changed = appendMoreAppsIfRoom(preferences, editor, ConfigContract.KEY_COMPONENTS,
                ConfigContract.MAX_FAN_MAX_TARGETS);
        changed |= appendMoreAppsIfRoom(preferences, editor, ConfigContract.KEY_HONEYCOMB_COMPONENTS,
                ConfigContract.MAX_HONEYCOMB_MAX_TARGETS);
        editor.apply();
        return changed;
    }

    private static boolean appendMoreAppsIfRoom(SharedPreferences preferences,
                                             SharedPreferences.Editor editor,
                                             String key, int maximum) {
        try {
            JSONArray array = new JSONArray(preferences.getString(key, "[]"));
            for (int i = 0; i < array.length(); i++) {
                AppTarget target = AppTarget.fromJson(array.optJSONObject(i));
                if (target != null && target.isMoreApps()) return false;
            }
            if (array.length() >= maximum) return false;
            array.put(AppTarget.moreApps().toJson());
            editor.putString(key, array.toString());
            if (ConfigContract.KEY_COMPONENTS.equals(key)) {
                editor.putInt(ConfigContract.KEY_FAN_MAX_TARGETS, Math.max(preferences.getInt(
                        ConfigContract.KEY_FAN_MAX_TARGETS,
                        ConfigContract.DEFAULT_FAN_MAX_TARGETS), array.length()));
            } else {
                int maxTargets = Math.max(preferences.getInt(
                        ConfigContract.KEY_HONEYCOMB_MAX_TARGETS,
                        ConfigContract.DEFAULT_HONEYCOMB_MAX_TARGETS), array.length());
                editor.putInt(ConfigContract.KEY_HONEYCOMB_MAX_TARGETS, maxTargets);
                HoneycombPositions positions = HoneycombPositions.read(preferences.getString(
                        ConfigContract.KEY_HONEYCOMB_POSITIONS, ""), honeycombOwners(array.toString()),
                        maxTargets);
                editor.putString(ConfigContract.KEY_HONEYCOMB_POSITIONS, positions.serialize());
            }
            return true;
        } catch (Exception ignored) { return false; }
    }

    public void putFanRowAllocation(int inner, int middle, int outer) {
        preferences.edit()
                .putInt(ConfigContract.KEY_FAN_CUSTOM_INNER_COUNT, Math.max(0, inner))
                .putInt(ConfigContract.KEY_FAN_CUSTOM_MIDDLE_COUNT, Math.max(0, middle))
                .putInt(ConfigContract.KEY_FAN_CUSTOM_OUTER_COUNT, Math.max(0, outer))
                .apply();
        notifyChanged();
    }

    public List<ShortcutCatalogEntry> getShortcutCatalog() {
        ArrayList<ShortcutCatalogEntry> result = new ArrayList<>();
        try {
            JSONArray items = new JSONArray(preferences.getString(
                    ConfigContract.KEY_SHORTCUT_CATALOG, "[]"));
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String packageName = item.optString("package");
                String shortcutId = item.optString("id");
                String label = item.optString("label");
                String intentUri = item.optString("intent");
                int userId = item.optInt("userId", 0);
                boolean launcherShortcut = "launcher".equals(item.optString("kind"))
                        && !intentUri.isEmpty();
                if (!packageName.isEmpty() && !shortcutId.isEmpty() && !label.isEmpty()) {
                    result.add(new ShortcutCatalogEntry(packageName, shortcutId, label,
                            intentUri, userId, launcherShortcut));
                }
            }
        } catch (Exception ignored) { }
        return result;
    }

    public void requestShortcutCatalog() {
        preferences.edit().putLong(ConfigContract.KEY_SHORTCUT_CATALOG_REQUEST,
                System.currentTimeMillis()).apply();
        context.getContentResolver().notifyChange(ConfigContract.CATALOG_REFRESH_URI, null);
    }

    public List<ActivityCatalogEntry> getActivityCatalog() {
        ArrayList<ActivityCatalogEntry> result = new ArrayList<>();
        try {
            JSONArray items = new JSONArray(preferences.getString(
                    ConfigContract.KEY_ACTIVITY_CATALOG, "[]"));
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String component = item.optString("component");
                String label = item.optString("label");
                int userId = item.optInt("userId", 0);
                if (ComponentName.unflattenFromString(component) != null
                        && !label.isEmpty() && userId != 0) {
                    result.add(new ActivityCatalogEntry(component, label, userId));
                }
            }
        } catch (Exception ignored) { }
        return result;
    }

    public void requestActivityCatalog() {
        preferences.edit().putLong(ConfigContract.KEY_ACTIVITY_CATALOG_REQUEST,
                System.currentTimeMillis()).apply();
        context.getContentResolver().notifyChange(ConfigContract.CATALOG_REFRESH_URI, null);
    }

    public static final class ShortcutCatalogEntry {
        public final String packageName;
        public final String shortcutId;
        public final String label;
        public final String intentUri;
        public final int userId;
        public final boolean launcherShortcut;

        ShortcutCatalogEntry(String packageName, String shortcutId, String label,
                             String intentUri, int userId, boolean launcherShortcut) {
            this.packageName = packageName;
            this.shortcutId = shortcutId;
            this.label = label;
            this.intentUri = intentUri;
            this.userId = Math.max(0, userId);
            this.launcherShortcut = launcherShortcut;
        }
    }

    public static final class ActivityCatalogEntry {
        public final String component;
        public final String label;
        public final int userId;

        ActivityCatalogEntry(String component, String label, int userId) {
            this.component = component;
            this.label = label;
            this.userId = userId;
        }
    }

    public void resetTuning() {
        preferences.edit()
                .putBoolean(ConfigContract.KEY_HAPTIC, ConfigContract.DEFAULT_HAPTIC)

                .putBoolean(ConfigContract.KEY_FAN_SHADOW, ConfigContract.DEFAULT_FAN_SHADOW)
                .putBoolean(ConfigContract.KEY_MORE_APPS_ENHANCED,
                        ConfigContract.DEFAULT_MORE_APPS_ENHANCED)
                .putBoolean(ConfigContract.KEY_FAN_ANIMATIONS_ENABLED,
                        ConfigContract.DEFAULT_FAN_ANIMATIONS_ENABLED)
                .putInt(ConfigContract.KEY_FAN_ANIMATION_SPEED,
                        ConfigContract.DEFAULT_FAN_ANIMATION_SPEED)
                .putInt(ConfigContract.KEY_BOTTOM_ANIMATION_SPEED,
                        ConfigContract.DEFAULT_BOTTOM_ANIMATION_SPEED)
                .putBoolean(ConfigContract.KEY_BOTTOM_TRIGGER_HAPTIC,
                        ConfigContract.DEFAULT_BOTTOM_TRIGGER_HAPTIC)
                .putInt(ConfigContract.KEY_SELECTION_TRANSFORM_LEVEL,
                        ConfigContract.DEFAULT_SELECTION_TRANSFORM_LEVEL)
                .putInt(ConfigContract.KEY_FAN_REVEAL_AMOUNT,
                        ConfigContract.DEFAULT_FAN_REVEAL_AMOUNT)
                .putInt(ConfigContract.KEY_FAN_ROTATION_DEGREES,
                        ConfigContract.DEFAULT_FAN_ROTATION_DEGREES)
                .putInt(ConfigContract.KEY_FAN_SELECTION_SCALE_PERCENT,
                        ConfigContract.DEFAULT_FAN_SELECTION_SCALE_PERCENT)
                .putBoolean(ConfigContract.KEY_FAN_SELECTION_RING,
                        ConfigContract.DEFAULT_FAN_SELECTION_RING)
                .putBoolean(ConfigContract.KEY_FORCE_CIRCULAR_ICONS,
                        ConfigContract.DEFAULT_FORCE_CIRCULAR_ICONS)
                .putBoolean(ConfigContract.KEY_FAN_FIXED_SEVEN_ROWS,
                        ConfigContract.DEFAULT_FAN_FIXED_SEVEN_ROWS)
                .putInt(ConfigContract.KEY_FAN_LAYOUT_MODE,
                        ConfigContract.DEFAULT_FAN_LAYOUT_MODE)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_OUTER_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_OUTER_COUNT)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_MIDDLE_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_MIDDLE_COUNT)
                .putInt(ConfigContract.KEY_FAN_CUSTOM_INNER_COUNT,
                        ConfigContract.DEFAULT_FAN_CUSTOM_INNER_COUNT)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_FULLSCREEN,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_FULLSCREEN)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_FULLSCREEN,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_FULLSCREEN)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM,
                        ConfigContract.DEFAULT_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM,
                        ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM)
                .putInt(ConfigContract.KEY_BOTTOM_HONEYCOMB_SETTLE_MS,
                        ConfigContract.DEFAULT_BOTTOM_HONEYCOMB_SETTLE_MS)

                .putBoolean(ConfigContract.KEY_SHOW_SELECTED_APP_NAME,
                        ConfigContract.DEFAULT_SHOW_SELECTED_APP_NAME)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_CENTERED_SYSTEM_ANIMATION,
                        ConfigContract.DEFAULT_HONEYCOMB_CENTERED_SYSTEM_ANIMATION)
                .putBoolean(ConfigContract.KEY_HIDE_SYSTEM_RECENTS_CLEAR,
                        ConfigContract.DEFAULT_HIDE_SYSTEM_RECENTS_CLEAR)
                .putInt(ConfigContract.KEY_TRIGGER_PERCENT, ConfigContract.DEFAULT_TRIGGER_PERCENT)
                .putInt(ConfigContract.KEY_SELECTION_RADIUS_PERCENT, ConfigContract.DEFAULT_SELECTION_RADIUS_PERCENT)
                .putInt(ConfigContract.KEY_HOT_WIDTH_PERCENT, ConfigContract.DEFAULT_HOT_WIDTH_PERCENT)
                .putInt(ConfigContract.KEY_HOT_HEIGHT_PERCENT, ConfigContract.DEFAULT_HOT_HEIGHT_PERCENT)
                .putInt(ConfigContract.KEY_HOT_BOTTOM_GAP_DP,
                        ConfigContract.DEFAULT_HOT_BOTTOM_GAP_DP)
                .putInt(ConfigContract.KEY_ICON_SIZE_DP, ConfigContract.DEFAULT_ICON_SIZE_DP)
                .putBoolean(ConfigContract.KEY_CUSTOM_WINDOW_BOUNDS_ENABLED,
                        ConfigContract.DEFAULT_CUSTOM_WINDOW_BOUNDS_ENABLED)
                .putBoolean(ConfigContract.KEY_CUSTOM_WINDOW_PORTRAIT_ENABLED,
                        ConfigContract.DEFAULT_CUSTOM_WINDOW_PORTRAIT_ENABLED)
                .putBoolean(ConfigContract.KEY_CUSTOM_WINDOW_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_CUSTOM_WINDOW_LANDSCAPE_ENABLED)
                .putBoolean(ConfigContract.KEY_PORTRAIT_PROPORTIONAL_SIZE_ENABLED,
                        ConfigContract.DEFAULT_PORTRAIT_PROPORTIONAL_SIZE_ENABLED)
                .putBoolean(ConfigContract.KEY_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED,
                        ConfigContract.DEFAULT_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED)
                .putInt(ConfigContract.KEY_PORTRAIT_NATIVE_SCALE_PERCENT,
                        ConfigContract.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT)
                .putInt(ConfigContract.KEY_LANDSCAPE_NATIVE_SCALE_PERCENT,
                        ConfigContract.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT)
                .putInt(ConfigContract.KEY_WIDTH_PERCENT, ConfigContract.DEFAULT_WIDTH_PERCENT)
                .putInt(ConfigContract.KEY_HEIGHT_PERCENT, ConfigContract.DEFAULT_HEIGHT_PERCENT)
                .putInt(ConfigContract.KEY_POSITION_X, ConfigContract.DEFAULT_POSITION_X)
                .putInt(ConfigContract.KEY_POSITION_Y, ConfigContract.DEFAULT_POSITION_Y)
                .putInt(ConfigContract.KEY_LANDSCAPE_WIDTH_PERCENT,
                        ConfigContract.DEFAULT_LANDSCAPE_WIDTH_PERCENT)
                .putInt(ConfigContract.KEY_LANDSCAPE_HEIGHT_PERCENT,
                        ConfigContract.DEFAULT_LANDSCAPE_HEIGHT_PERCENT)
                .putInt(ConfigContract.KEY_LANDSCAPE_POSITION_X,
                        ConfigContract.DEFAULT_LANDSCAPE_POSITION_X)
                .putInt(ConfigContract.KEY_LANDSCAPE_POSITION_Y,
                        ConfigContract.DEFAULT_LANDSCAPE_POSITION_Y)
                .putInt(ConfigContract.KEY_OUTSIDE_SINGLE_ACTION, ConfigContract.DEFAULT_OUTSIDE_SINGLE_ACTION)
                .putInt(ConfigContract.KEY_OUTSIDE_DOUBLE_ACTION, ConfigContract.DEFAULT_OUTSIDE_DOUBLE_ACTION)
                .putInt(ConfigContract.KEY_OUTSIDE_LONG_ACTION, ConfigContract.DEFAULT_OUTSIDE_LONG_ACTION)
                .putInt(ConfigContract.KEY_OUTSIDE_TAP_WINDOW_MS,
                        ConfigContract.DEFAULT_OUTSIDE_TAP_WINDOW_MS)
                .putBoolean(ConfigContract.KEY_OUTSIDE_ENABLED,
                        ConfigContract.DEFAULT_OUTSIDE_ENABLED)
                .putBoolean(ConfigContract.KEY_OUTSIDE_PORTRAIT_ENABLED,
                        ConfigContract.DEFAULT_OUTSIDE_PORTRAIT_ENABLED)
                .putBoolean(ConfigContract.KEY_OUTSIDE_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_OUTSIDE_LANDSCAPE_ENABLED)
                .putBoolean(ConfigContract.KEY_NOTIFICATION_FREEFORM_ENABLED,
                        ConfigContract.DEFAULT_NOTIFICATION_FREEFORM_ENABLED)
                .putBoolean(ConfigContract.KEY_MINI_MEDIA_CONTROLS_ENABLED,
                        ConfigContract.DEFAULT_MINI_MEDIA_CONTROLS_ENABLED)
                .putBoolean(ConfigContract.KEY_MINI_MEDIA_AUTO_MUTE,
                        ConfigContract.DEFAULT_MINI_MEDIA_AUTO_MUTE)
                .putBoolean(ConfigContract.KEY_REMOVE_FREEFORM_BLACKLIST,
                        ConfigContract.DEFAULT_REMOVE_FREEFORM_BLACKLIST)
                .putBoolean(ConfigContract.KEY_REMOVE_FREEFORM_COUNT_LIMIT,
                        ConfigContract.DEFAULT_REMOVE_FREEFORM_COUNT_LIMIT)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_MODE,
                        ConfigContract.DEFAULT_HONEYCOMB_MODE)
                .putInt(ConfigContract.KEY_HONEYCOMB_ICON_SIZE_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_ICON_SIZE_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_SPACING_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_SPACING_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_ANIMATION_SPEED,
                        ConfigContract.DEFAULT_HONEYCOMB_ANIMATION_SPEED)
                .putInt(ConfigContract.KEY_HONEYCOMB_INERTIA,
                        ConfigContract.DEFAULT_HONEYCOMB_INERTIA)
                .putInt(ConfigContract.KEY_HONEYCOMB_CENTER_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_CENTER_SCALE)
                .putInt(ConfigContract.KEY_HONEYCOMB_EDGE_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_EDGE_SCALE)
                .putInt(ConfigContract.KEY_HONEYCOMB_SELECTION_SCALE,
                        ConfigContract.DEFAULT_HONEYCOMB_SELECTION_SCALE)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_SHOW_SELECTED_NAME,
                        ConfigContract.DEFAULT_HONEYCOMB_SHOW_SELECTED_NAME)
                .putInt(ConfigContract.KEY_HONEYCOMB_DISC_SIZE_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_DISC_SIZE_PERCENT)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_EMPTY_TAP_CLOSE,
                        ConfigContract.DEFAULT_HONEYCOMB_EMPTY_TAP_CLOSE)
                .putInt(ConfigContract.KEY_FAN_MAX_TARGETS,
                        ConfigContract.DEFAULT_FAN_MAX_TARGETS)
                .putInt(ConfigContract.KEY_HONEYCOMB_MAX_TARGETS,
                        ConfigContract.DEFAULT_HONEYCOMB_MAX_TARGETS)
                .putBoolean(ConfigContract.KEY_BOTTOM_FULLSCREEN,
                        ConfigContract.DEFAULT_BOTTOM_FULLSCREEN)
                .putBoolean(ConfigContract.KEY_BOTTOM_HONEYCOMB_FREEFORM,
                        ConfigContract.DEFAULT_BOTTOM_HONEYCOMB_FREEFORM)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_FOLLOW_FINGER,
                        ConfigContract.DEFAULT_HONEYCOMB_FOLLOW_FINGER)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_LANDSCAPE_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_LANDSCAPE_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_FIXED_X_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_FIXED_X_PERCENT)
                .putInt(ConfigContract.KEY_HONEYCOMB_FIXED_Y_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_FIXED_Y_PERCENT)
                .putInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_STYLE,
                        ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_STYLE)
                .putInt(ConfigContract.KEY_HONEYCOMB_BLUR_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_BLUR_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_DIM_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_DIM_PERCENT)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_APP_BACKGROUND_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_APP_BACKGROUND_ENABLED)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_LIVE_BLUR_ENABLED)
                .putInt(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_LIVE_BLUR_DP)
                .putInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_DIM_PERCENT,
                        ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_DIM_PERCENT)
                .apply();
        notifyChanged();
    }

    public void notifyChanged() {
        context.getContentResolver().notifyChange(ConfigContract.RUNTIME_URI, null);
    }

    @SuppressWarnings("deprecation")
    @SuppressLint("ApplySharedPref")
    static void seedDefaultsIfNeeded(Context context, SharedPreferences preferences) {
        boolean needBottom = !preferences.contains(ConfigContract.KEY_COMPONENTS);
        boolean needHoneycomb = !preferences.contains(ConfigContract.KEY_HONEYCOMB_COMPONENTS);
        boolean needBottomCorners = !preferences.contains(ConfigContract.KEY_BOTTOM_LEFT_ENABLED)
                || !preferences.contains(ConfigContract.KEY_BOTTOM_RIGHT_ENABLED);
        if (!needBottom && !needHoneycomb && !needBottomCorners) return;
        MissingPreferenceEditor editor = MissingPreferenceEditor.edit(preferences);
        if (needBottom) editor.putString(ConfigContract.KEY_COMPONENTS,
                randomInstalledTargets(context, ConfigContract.DEFAULT_FAN_MAX_TARGETS).toString());
        if (needHoneycomb) editor.putString(ConfigContract.KEY_HONEYCOMB_COMPONENTS,
                randomInstalledTargets(context, ConfigContract.DEFAULT_HONEYCOMB_MAX_TARGETS).toString());
        editor.putBoolean(ConfigContract.KEY_BOTTOM_LEFT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_LEFT_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_RIGHT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_RIGHT_ENABLED);
        editor.commit();
    }

    @SuppressWarnings("deprecation")
    private static JSONArray randomInstalledTargets(Context context, int count) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> activities = context.getPackageManager().queryIntentActivities(intent, 0);
        List<AppTarget> candidates = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ResolveInfo item : activities) {
            if (item.activityInfo == null) continue;
            String pkg = item.activityInfo.packageName;
            if (context.getPackageName().equals(pkg) || "com.android.systemui".equals(pkg)
                    || "com.miui.home".equals(pkg)) continue;
            String component = new ComponentName(pkg, item.activityInfo.name).flattenToString();
            if (seen.add(component)) candidates.add(new AppTarget(component));
        }
        java.util.Collections.shuffle(candidates);
        JSONArray result = new JSONArray();
        for (int index = 0; index < Math.min(count, candidates.size()); index++) {
            result.put(candidates.get(index).toJson());
        }
        return result;
    }

    private static JSONArray installedTargets(Map<String, ComponentName> byPackage,
                                               String[] packages) {
        JSONArray result = new JSONArray();
        for (String packageName : packages) {
            ComponentName component = byPackage.get(packageName);
            if (component != null) {
                result.put(new AppTarget(component.flattenToString()).toJson());
            }
        }
        return result;
    }

    @SuppressLint("ApplySharedPref")
    static void migrateOutsideOptInIfNeeded(SharedPreferences preferences) {
        if (preferences.getBoolean(KEY_OUTSIDE_OPT_IN_MIGRATED, false)) return;
        SharedPreferences.Editor editor = preferences.edit().putBoolean(KEY_OUTSIDE_OPT_IN_MIGRATED, true);
        if (preferences.getBoolean(ConfigContract.KEY_OUTSIDE_ENABLED, true)) {
            int single = preferences.getInt(ConfigContract.KEY_OUTSIDE_SINGLE_ACTION,
                    preferences.getInt("lower_single_action", ConfigContract.ACTION_CLOSE));
            int doubleTap = preferences.getInt(ConfigContract.KEY_OUTSIDE_DOUBLE_ACTION,
                    preferences.getInt("lower_double_action", ConfigContract.ACTION_PIN));
            boolean previousDefaults = single == ConfigContract.ACTION_CLOSE
                    && doubleTap == ConfigContract.ACTION_PIN
                    && preferences.getInt(ConfigContract.KEY_OUTSIDE_LONG_ACTION, ConfigContract.ACTION_NONE)
                       == ConfigContract.ACTION_NONE
                    && preferences.getInt(ConfigContract.KEY_OUTSIDE_TAP_WINDOW_MS,
                            ConfigContract.DEFAULT_OUTSIDE_TAP_WINDOW_MS) == ConfigContract.DEFAULT_OUTSIDE_TAP_WINDOW_MS
                    && preferences.getBoolean(ConfigContract.KEY_OUTSIDE_PORTRAIT_ENABLED, true)
                    && preferences.getBoolean(ConfigContract.KEY_OUTSIDE_LANDSCAPE_ENABLED, true);
            if (previousDefaults) {
                editor.putBoolean(ConfigContract.KEY_OUTSIDE_ENABLED, ConfigContract.DEFAULT_OUTSIDE_ENABLED)
                        .putInt(ConfigContract.KEY_OUTSIDE_SINGLE_ACTION, ConfigContract.DEFAULT_OUTSIDE_SINGLE_ACTION);
            } else if (!preferences.contains(ConfigContract.KEY_OUTSIDE_ENABLED)) {
                // Customized actions previously worked without writing the master switch.
                editor.putBoolean(ConfigContract.KEY_OUTSIDE_ENABLED, true);
            }
        }
        editor.commit();
    }

    @SuppressLint("ApplySharedPref")
    static void migrateUnifiedActionsIfNeeded(SharedPreferences preferences) {
        boolean needsSingle = !preferences.contains(ConfigContract.KEY_OUTSIDE_SINGLE_ACTION);
        boolean needsDouble = !preferences.contains(ConfigContract.KEY_OUTSIDE_DOUBLE_ACTION);
        boolean needsLong = !preferences.contains(ConfigContract.KEY_OUTSIDE_LONG_ACTION);
        if (!needsSingle && !needsDouble && !needsLong) return;
        SharedPreferences.Editor editor = preferences.edit();
        if (needsSingle) {
            editor.putInt(ConfigContract.KEY_OUTSIDE_SINGLE_ACTION,
                    preferences.getInt("lower_single_action",
                            ConfigContract.DEFAULT_OUTSIDE_SINGLE_ACTION));
        }
        if (needsDouble) {
            editor.putInt(ConfigContract.KEY_OUTSIDE_DOUBLE_ACTION,
                    preferences.getInt("lower_double_action",
                            ConfigContract.DEFAULT_OUTSIDE_DOUBLE_ACTION));
        }
        if (needsLong) {
            editor.putInt(ConfigContract.KEY_OUTSIDE_LONG_ACTION,
                    ConfigContract.DEFAULT_OUTSIDE_LONG_ACTION);
        }
        editor.commit();
    }

    @SuppressLint("ApplySharedPref")
    static void migrateDoubleTapPinIfNeeded(SharedPreferences preferences) {
        if (preferences.getBoolean(KEY_DOUBLE_PIN_MIGRATED, false)) return;
        // Only legacy installs (which still carry the old per-side action keys) get
        // the historical double-tap->pin behavior. A fresh install must keep the
        // configured default, otherwise the migration below would
        // silently rewrite the default before the user ever opens settings.
        boolean legacySchema = preferences.contains("lower_single_action")
                || preferences.contains("lower_double_action");
        if (!legacySchema) {
            preferences.edit().putBoolean(KEY_DOUBLE_PIN_MIGRATED, true).commit();
            return;
        }
        MissingPreferenceEditor.edit(preferences)
                .putInt(ConfigContract.KEY_OUTSIDE_DOUBLE_ACTION,
                        ConfigContract.ACTION_PIN)
                .putBoolean(KEY_DOUBLE_PIN_MIGRATED, true)
                .commit();
    }

    @SuppressLint("ApplySharedPref")
    static void migrateSelectedAppNameIfNeeded(SharedPreferences preferences) {
        if (preferences.contains(ConfigContract.KEY_SHOW_SELECTED_APP_NAME)) return;
        preferences.edit().putBoolean(
                ConfigContract.KEY_SHOW_SELECTED_APP_NAME,
                ConfigContract.DEFAULT_SHOW_SELECTED_APP_NAME).commit();
    }

    @SuppressLint("ApplySharedPref")
    static void migrateOrientationBehaviorIfNeeded(SharedPreferences preferences) {
        if (preferences.getBoolean(KEY_ORIENTATION_BEHAVIOR_MIGRATED, false)) return;
        boolean bottomPortrait = preferences.getBoolean(
                ConfigContract.KEY_BOTTOM_PORTRAIT_ENABLED,
                ConfigContract.DEFAULT_BOTTOM_PORTRAIT_ENABLED);
        boolean bottomLandscape = preferences.getBoolean(
                ConfigContract.KEY_BOTTOM_LANDSCAPE_ENABLED,
                ConfigContract.DEFAULT_BOTTOM_LANDSCAPE_ENABLED);
        boolean honeycomb = preferences.getBoolean(ConfigContract.KEY_HONEYCOMB_ENABLED,
                ConfigContract.DEFAULT_HONEYCOMB_ENABLED);
        boolean honeycombLandscape = preferences.getBoolean(
                ConfigContract.KEY_HONEYCOMB_LANDSCAPE_ENABLED,
                ConfigContract.DEFAULT_HONEYCOMB_LANDSCAPE_ENABLED);
        boolean bottomFullscreen = preferences.getBoolean(
                ConfigContract.KEY_BOTTOM_FULLSCREEN,
                ConfigContract.DEFAULT_BOTTOM_FULLSCREEN);
        boolean bottomHoneycombFreeform = preferences.getBoolean(
                ConfigContract.KEY_BOTTOM_HONEYCOMB_FREEFORM,
                ConfigContract.DEFAULT_BOTTOM_HONEYCOMB_FREEFORM);
        MissingPreferenceEditor.edit(preferences)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_ENABLED, bottomPortrait)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_ENABLED, bottomLandscape)
                .putBoolean(ConfigContract.KEY_BOTTOM_LEFT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_LEFT_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_RIGHT_ENABLED,
                        ConfigContract.DEFAULT_BOTTOM_RIGHT_ENABLED)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED,
                        honeycomb && bottomPortrait)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED,
                        honeycomb && honeycombLandscape && bottomLandscape)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_FULLSCREEN,
                        bottomFullscreen)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_FULLSCREEN,
                        bottomFullscreen)
                .putBoolean(ConfigContract.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM,
                        bottomHoneycombFreeform)
                .putBoolean(ConfigContract.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM,
                        bottomHoneycombFreeform)
                .putBoolean(KEY_ORIENTATION_BEHAVIOR_MIGRATED, true)
                .commit();
    }

    @SuppressLint("ApplySharedPref")
    static void migrateHoneycombBackgroundIfNeeded(SharedPreferences preferences) {
        if (preferences.getBoolean(KEY_HONEYCOMB_BACKGROUND_V2_MIGRATED, false)) return;
        int oldStyle = preferences.getInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_STYLE,
                ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_STYLE);
        MissingPreferenceEditor.edit(preferences)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_APP_BACKGROUND_ENABLED,
                        ConfigContract.DEFAULT_HONEYCOMB_APP_BACKGROUND_ENABLED)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_ENABLED, false)
                .putInt(ConfigContract.KEY_HONEYCOMB_LIVE_BLUR_DP, preferences.getInt(
                        ConfigContract.KEY_HONEYCOMB_BLUR_DP,
                        ConfigContract.DEFAULT_HONEYCOMB_LIVE_BLUR_DP))
                .putInt(ConfigContract.KEY_HONEYCOMB_BACKGROUND_DIM_PERCENT,
                        preferences.getInt(ConfigContract.KEY_HONEYCOMB_DIM_PERCENT,
                                ConfigContract.DEFAULT_HONEYCOMB_BACKGROUND_DIM_PERCENT))
                .putBoolean(KEY_HONEYCOMB_BACKGROUND_V2_MIGRATED, true)
                .commit();
    }

    @SuppressLint("ApplySharedPref")
    static void migrateHoneycombWallpaperDefaultIfNeeded(SharedPreferences preferences) {
        if (preferences.getBoolean(KEY_HONEYCOMB_BACKGROUND_V3_MIGRATED, false)) return;
        MissingPreferenceEditor.edit(preferences)
                .putBoolean(ConfigContract.KEY_HONEYCOMB_APP_BACKGROUND_ENABLED, false)
                .putBoolean(KEY_HONEYCOMB_BACKGROUND_V3_MIGRATED, true)
                .commit();
    }

    @SuppressLint("ApplySharedPref")
    static void ensureNativeWindowScaleDefaults(SharedPreferences preferences) {
        SharedPreferences.Editor editor = null;
        if (!preferences.contains(ConfigContract.KEY_PORTRAIT_PROPORTIONAL_SIZE_ENABLED)) {
            editor = preferences.edit().putBoolean(
                    ConfigContract.KEY_PORTRAIT_PROPORTIONAL_SIZE_ENABLED,
                    ConfigContract.DEFAULT_PORTRAIT_PROPORTIONAL_SIZE_ENABLED);
        }
        if (!preferences.contains(ConfigContract.KEY_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED)) {
            editor = (editor == null ? preferences.edit() : editor).putBoolean(
                    ConfigContract.KEY_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED,
                    ConfigContract.DEFAULT_LANDSCAPE_PROPORTIONAL_SIZE_ENABLED);
        }
        if (!preferences.contains(ConfigContract.KEY_PORTRAIT_NATIVE_SCALE_PERCENT)) {
            editor = (editor == null ? preferences.edit() : editor).putInt(
                    ConfigContract.KEY_PORTRAIT_NATIVE_SCALE_PERCENT,
                    ConfigContract.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT);
        }
        if (!preferences.contains(ConfigContract.KEY_LANDSCAPE_NATIVE_SCALE_PERCENT)) {
            editor = (editor == null ? preferences.edit() : editor).putInt(
                    ConfigContract.KEY_LANDSCAPE_NATIVE_SCALE_PERCENT,
                    ConfigContract.DEFAULT_NATIVE_WINDOW_SCALE_PERCENT);
        }
        if (editor != null) editor.commit();
    }
}
