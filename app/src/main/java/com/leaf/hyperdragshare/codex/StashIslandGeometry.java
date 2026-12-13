package com.leaf.hyperdragshare.codex;

import android.graphics.Insets;
import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.WindowInsets;
import android.view.WindowMetrics;

import java.util.List;

final class StashIslandGeometry {
    final Rect target;
    private final int warm;

    private StashIslandGeometry(Rect target, int warm) {
        this.target = target;
        this.warm = warm;
    }

    static StashIslandGeometry compute(WindowMetrics metrics, float density, int position, int trigger) {
        if (!metrics.getWindowInsets().isVisible(WindowInsets.Type.statusBars())) return null;
        return layout(metrics, density, position, trigger);
    }

    static StashIslandGeometry dock(WindowMetrics metrics, float density) {
        return layout(metrics, density, DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM, 0);
    }

    private static StashIslandGeometry layout(WindowMetrics metrics, float density, int position, int trigger) {
        WindowInsets insets = metrics.getWindowInsets();
        Rect bounds = metrics.getBounds();
        if (bounds.width() >= bounds.height()) return null;
        Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                | WindowInsets.Type.mandatorySystemGestures());
        DisplayCutout cutout = insets.getDisplayCutout();
        List<Rect> holes = cutout == null ? List.of() : cutout.getBoundingRects();
        int left = bounds.left + safe.left;
        int right = bounds.right - safe.right;
        int center = (left + right) / 2;
        if (holes.size() == 1) {
            Rect hole = holes.get(0);
            int mid = bounds.width() / 2;
            if (hole.top < safe.top && hole.left <= mid && hole.right > mid) {
                center = bounds.left + hole.centerX();
            }
        }
        int width = Math.min(Math.round(168 * density), right - left - Math.round(32 * density));
        int margin = Math.round(16 * density);
        int x = Math.max(left + margin, Math.min(center - width / 2, right - margin - width));
        int statusTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
        int top = bounds.top + Math.max(safe.top, statusTop) + Math.round(6 * density);
        int bottom = top + Math.round(48 * density);
        if (bottom > bounds.bottom - safe.bottom) return null;
        // A following menu yields the central slot, a fixed top menu owns its entire band.
        if (position == DragShareSettings.SIMPLE_MENU_POSITION_TOP && top <= bounds.top + safe.top + trigger) return null;
        if (position == DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM && bottom > bounds.bottom - safe.bottom - trigger) return null;
        boolean both = position == DragShareSettings.SIMPLE_MENU_POSITION_NEAR_HAND
                || position == DragShareSettings.SIMPLE_MENU_POSITION_DRAG_EDGE;
        int end = x + width;
        if (both || position == DragShareSettings.SIMPLE_MENU_POSITION_LEFT) x = Math.max(x, bounds.left + trigger + 1);
        if (both || position == DragShareSettings.SIMPLE_MENU_POSITION_RIGHT) end = Math.min(end, bounds.right - trigger);
        if (end - x < Math.round(112 * density)) return null;
        return new StashIslandGeometry(new Rect(x, top, end, bottom), Math.round(24 * density));
    }

    int zone(float x, float y) {
        if (x >= target.left && x < target.right && y >= target.top && y < target.bottom) return 2;
        if (x >= target.left - warm && x < target.right + warm
                && y >= target.top - warm && y < target.bottom + warm) return 1;
        return 0;
    }
}
