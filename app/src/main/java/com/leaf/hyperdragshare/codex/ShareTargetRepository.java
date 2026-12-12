package com.leaf.hyperdragshare.codex;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ShareTargetRepository {
    private static final String MODULE_PACKAGE = "com.leaf.hyperdragshare.codex";
    static final int BUILT_IN_ACTION_TILE_COLOR = 0xFF3482FF;

    private ShareTargetRepository() {}

    static List<ShareTarget> queryMenu(Context context, CapturedContent payload, DragShareSettings settings) {
        List<ShareTarget> apps = query(context, payload.mimeType(), settings.hiddenTargetKeys);
        return applySettings(context, apps, settings, payload.isImage());
    }

    @SuppressLint("QueryPermissionsNeeded")
    private static List<ShareTarget> query(Context context, String mimeType, Set<String> hiddenKeys) {
        PackageManager packageManager = context.getPackageManager();
        Intent prototype = new Intent(Intent.ACTION_SEND).setType(mimeType);
        List<ResolveInfo> resolveInfos = packageManager.queryIntentActivities(
                prototype, PackageManager.MATCH_DEFAULT_ONLY);
        List<ShareTarget> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (ResolveInfo info : resolveInfos) {
            ActivityInfo activity = info.activityInfo;
            if (activity == null || !activity.exported) {
                continue;
            }
            // These activities already have one configurable built-in action each.
            if (MODULE_PACKAGE.equals(activity.packageName)
                    && ("com.leaf.hyperdragshare.codex.ImageOcrActivity".equals(activity.name)
                    || "com.leaf.hyperdragshare.codex.TextSegmentationActivity".equals(activity.name)
                    || "com.leaf.hyperdragshare.codex.StashActivity".equals(activity.name))) {
                continue;
            }
            ComponentName component = new ComponentName(activity.packageName, activity.name);
            String key = component.flattenToString();
            if (hiddenKeys.contains(key) || !seen.add(key)) {
                continue;
            }

            CharSequence label;
            Drawable icon;
            try {
                label = info.loadLabel(packageManager);
            } catch (Throwable ignored) {
                label = activity.applicationInfo.loadLabel(packageManager);
            }
            try {
                icon = info.loadIcon(packageManager);
            } catch (Throwable ignored) {
                icon = activity.applicationInfo.loadIcon(packageManager);
            }
            result.add(new ShareTarget(component, label, icon));
        }
        return result;
    }

    /** Returns the union used by the settings pages, without built-in actions. */
    static List<ShareTarget> queryAll(Context context) {
        Map<String, ShareTarget> byKey = new LinkedHashMap<>();
        try {
            for (ShareTarget target : query(context, "text/plain", Collections.emptySet())) {
                byKey.put(target.key(), target);
            }
        } catch (Throwable ignored) {
            // Keep image targets available if a ROM rejects one MIME query.
        }
        try {
            for (ShareTarget target : query(context, "image/*", Collections.emptySet())) {
                byKey.putIfAbsent(target.key(), target);
            }
        } catch (Throwable ignored) {
            // The settings page can still manage the targets from the first query.
        }
        return new ArrayList<>(byKey.values());
    }

    /**
     * Applies visibility and the user-defined order to a runtime menu. Built-in actions are
     * deliberately inserted before package targets; each payload type has its own copy action.
     */
    static List<ShareTarget> applySettings(
            Context context,
            List<ShareTarget> queried,
            DragShareSettings settings,
            boolean imagePayload) {
        DragShareSettings effective = settings == null
                ? DragShareSettings.defaults()
                : settings;
        Map<String, ShareTarget> visible = new LinkedHashMap<>();
        if (effective.isTargetVisible(DragShareSettings.TARGET_STASH)) {
            visible.put(DragShareSettings.TARGET_STASH,
                    stashTarget(context));
        }
        String copyKey = imagePayload
                ? DragShareSettings.TARGET_COPY_IMAGE
                : DragShareSettings.TARGET_COPY_TEXT;
        if (effective.isTargetVisible(copyKey)) {
            visible.put(copyKey, imagePayload
                    ? ShareTarget.copyImageToClipboard(loadCopyIcon(context))
                    : ShareTarget.copyTextToClipboard(loadCopyIcon(context)));
        }
        if (imagePayload && effective.isTargetVisible(DragShareSettings.TARGET_SAVE_LOCAL)) {
            visible.put(
                    DragShareSettings.TARGET_SAVE_LOCAL,
                    ShareTarget.saveToLocal(loadSaveIcon(context)));
        } else if (!imagePayload
                && effective.isTargetVisible(DragShareSettings.TARGET_TEXT_SEGMENTATION)) {
            visible.put(
                    DragShareSettings.TARGET_TEXT_SEGMENTATION,
                    ShareTarget.textSegmentation(loadTextSegmentationIcon(context)));
        }
        if (imagePayload && effective.isTargetVisible(DragShareSettings.TARGET_IMAGE_OCR)) {
            visible.put(DragShareSettings.TARGET_IMAGE_OCR,
                    ShareTarget.imageOcr(loadTextSegmentationIcon(context)));
        }
        if (imagePayload && effective.isTargetVisible(DragShareSettings.TARGET_QR_SCAN)) {
            visible.put(DragShareSettings.TARGET_QR_SCAN,
                    ShareTarget.qrScan(loadQrScanIcon(context)));
        }
        if (queried != null) {
            for (ShareTarget target : queried) {
                if (target == null || target.key() == null
                        || !effective.isTargetVisible(target.key())) {
                    continue;
                }
                visible.putIfAbsent(target.key(), target);
            }
        }

        List<ShareTarget> result = new ArrayList<>();
        ShareTarget stash = visible.remove(DragShareSettings.TARGET_STASH);
        if (stash != null) result.add(stash);
        ShareTarget copy = visible.remove(copyKey);
        if (copy != null) {
            result.add(copy);
        }
        if (imagePayload) {
            ShareTarget save = visible.remove(DragShareSettings.TARGET_SAVE_LOCAL);
            if (save != null) {
                result.add(save);
            }
            ShareTarget qrScan = visible.remove(DragShareSettings.TARGET_QR_SCAN);
            if (qrScan != null) {
                result.add(qrScan);
            }
            ShareTarget imageOcr = visible.remove(DragShareSettings.TARGET_IMAGE_OCR);
            if (imageOcr != null) {
                result.add(imageOcr);
            }
        } else {
            ShareTarget textSegmentation = visible.remove(
                    DragShareSettings.TARGET_TEXT_SEGMENTATION);
            if (textSegmentation != null) {
                result.add(textSegmentation);
            }
        }
        for (String key : effective.targetOrder) {
            ShareTarget target = visible.remove(key);
            if (target != null) {
                result.add(target);
            }
        }
        result.addAll(visible.values());
        return result;
    }

    /** Orders all installed targets for the settings screen, preserving newly discovered apps. */
    static List<ShareTarget> orderForSettings(
            List<ShareTarget> queried,
            DragShareSettings settings) {
        if (queried == null || queried.isEmpty()) {
            return new ArrayList<>();
        }
        DragShareSettings effective = settings == null
                ? DragShareSettings.defaults()
                : settings;
        Map<String, ShareTarget> remaining = new LinkedHashMap<>();
        for (ShareTarget target : queried) {
            if (target != null && target.key() != null
                    && effective.isTargetVisible(target.key())) {
                remaining.putIfAbsent(target.key(), target);
            }
        }
        List<ShareTarget> result = new ArrayList<>();
        for (String key : effective.targetOrder) {
            ShareTarget target = remaining.remove(key);
            if (target != null) {
                result.add(target);
            }
        }
        result.addAll(remaining.values());
        return result;
    }

    static Drawable loadSaveIcon(Context context) {
        return loadBuiltInIcon(context, R.drawable.ic_download);
    }

    static Drawable loadCopyIcon(Context context) {
        return loadBuiltInIcon(context, R.drawable.ic_copy);
    }

    static Drawable loadTextSegmentationIcon(Context context) {
        return loadBuiltInIcon(context, R.drawable.ic_text_segment);
    }

    static Drawable loadQrScanIcon(Context context) {
        return loadBuiltInIcon(context, R.drawable.ic_qr_scan);
    }

    /** Returns a visually consistent icon for every menu and settings surface. */
    static Drawable iconForDisplay(ShareTarget target) {
        if (target == null) {
            return null;
        }
        if (target.isCopyToClipboard()) {
            return new CopyTargetIconDrawable(target.icon, BUILT_IN_ACTION_TILE_COLOR);
        }
        if (target.isSaveToLocal()) {
            return new SaveTargetIconDrawable(target.icon, BUILT_IN_ACTION_TILE_COLOR);
        }
        if (target.isTextSegmentation() || target.isImageOcr() || target.isQrScan()) {
            return new TextSegmentationTargetIconDrawable(
                    target.icon,
                    BUILT_IN_ACTION_TILE_COLOR);
        }
        if (target.isStash()) {
            return new SaveTargetIconDrawable(target.icon, BUILT_IN_ACTION_TILE_COLOR);
        }
        return target.icon;
    }

    static ShareTarget stashTarget(Context context) {
        return ShareTarget.stash(loadBuiltInIcon(context, R.drawable.ic_stash));
    }

    private static Drawable loadBuiltInIcon(Context context, int resourceId) {
        if (context == null) {
            return null;
        }
        try {
            Context resourceContext = MODULE_PACKAGE.equals(context.getPackageName())
                    ? context
                    : context.createPackageContext(
                            MODULE_PACKAGE,
                            Context.CONTEXT_IGNORE_SECURITY);
            return resourceContext.getDrawable(resourceId);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
