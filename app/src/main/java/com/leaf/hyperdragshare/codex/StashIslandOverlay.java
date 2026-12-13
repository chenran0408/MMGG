package com.leaf.hyperdragshare.codex;

import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.PowerManager;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.FrameLayout;
import android.widget.TextView;

/** One passive Portal window. Only the Root stream supplies pointer coordinates. */
final class StashIslandOverlay extends FrameLayout implements DisplayManager.DisplayListener {
    private final WindowManager windows;
    private final DisplayManager displays;
    private final TextView label;
    private final View badge;
    private final StashIslandGeometry geometry;
    private final Rect displayBounds;
    private final int rotation;
    private final int displayId;
    private boolean mounted;
    private boolean ready;
    private int zone = -1;

    static StashIslandOverlay show(Context context, WindowManager windows, WindowManager.LayoutParams params,
                                   int position, int trigger) {
        if (!unlocked(context)) return null;
        WindowMetrics metrics = windows.getCurrentWindowMetrics();
        float density = context.getResources().getDisplayMetrics().density;
        StashIslandGeometry geometry = StashIslandGeometry.compute(metrics, density, position, trigger);
        if (geometry == null) return null;
        Rect target = geometry.target;
        StashIslandOverlay island = new StashIslandOverlay(context, windows, geometry, metrics.getBounds());
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.setFitInsetsTypes(0);
        params.x = target.left - metrics.getBounds().left;
        params.y = target.top - metrics.getBounds().top;
        params.width = target.width();
        params.height = target.height();
        try {
            windows.addView(island, params);
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException | SecurityException error) {
            DragShareLog.w("DragShare/Island", "Unable to attach Portal island", error);
            return null;
        }
        island.mounted = true;
        island.displays.registerDisplayListener(island, null);
        return island;
    }

    private StashIslandOverlay(Context context, WindowManager windows, StashIslandGeometry geometry, Rect bounds) {
        super(context);
        this.windows = windows;
        this.geometry = geometry;
        displayBounds = new Rect(bounds);
        displays = context.getSystemService(DisplayManager.class);
        Display display = windows.getDefaultDisplay();
        displayId = display.getDisplayId();
        rotation = display.getRotation();
        GradientDrawable capsule = new GradientDrawable();
        float density = context.getResources().getDisplayMetrics().density;
        capsule.setCornerRadius(geometry.target.height() / 2f);
        capsule.setColor(0xf4000000);
        capsule.setStroke(Math.max(1, Math.round(density)), 0x26ffffff);
        setBackground(capsule);
        setElevation(14f * density);
        badge = new View(context);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xffffb020);
        badge.setBackground(dot);
        FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(
                Math.round(18 * density), Math.round(18 * density));
        dotParams.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
        dotParams.leftMargin = Math.round(14 * density);
        addView(badge, dotParams);
        label = new TextView(context);
        label.setGravity(Gravity.CENTER);
        label.setTextColor(Color.WHITE);
        label.setTextSize(14);
        label.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD));
        label.setSingleLine();
        label.setLetterSpacing(0.06f);
        label.setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        addView(label, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        render(0);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (!ready) {
            ready = true;
            setAlpha(opacity());
        }
    }

    private static boolean unlocked(Context context) {
        return context.getSystemService(PowerManager.class).isInteractive()
                && !context.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private float opacity() {
        return zone == 2 ? 1f : zone == 1 ? .94f : .78f;
    }

    private void render(int next) {
        if (zone == next) return;
        boolean animate = ready && zone >= 0 && ValueAnimator.areAnimatorsEnabled();
        zone = next;
        label.setText(zone == 2 ? "松手存入" : "拖入超级岛");
        label.setTextColor(zone == 2 ? Color.WHITE : 0xccffffff);
        GradientDrawable dot = (GradientDrawable) badge.getBackground();
        dot.setColor(zone == 2 ? 0xffffc46b : zone == 1 ? 0xffffb020 : 0xcc8a6a2a);
        badge.animate().cancel();
        float badgeScale = zone == 2 ? 1.15f : 1f;
        if (animate) badge.animate().scaleX(badgeScale).scaleY(badgeScale).setDuration(140).start();
        else { badge.setScaleX(badgeScale); badge.setScaleY(badgeScale); }
        float scale = zone == 2 ? 1f : zone == 1 ? .96f : .90f;
        float opacity = opacity();
        label.animate().cancel();
        animate().cancel();
        if (animate) {
            label.animate().scaleX(scale).scaleY(scale).setDuration(140).start();
            animate().alpha(opacity).setDuration(140).start();
        } else {
            label.setScaleX(scale);
            label.setScaleY(scale);
            setAlpha(ready ? opacity : 0f);
        }
    }

    boolean update(float x, float y) {
        if (!mounted || !ready || !isShown() || getWindowVisibility() != VISIBLE || !isLaidOut()) return false;
        render(geometry.zone(x, y));
        return zone > 0;
    }

    boolean accepts(float x, float y) {
        return update(x, y) && zone == 2 && currentDisplay() && unlocked(getContext());
    }

    int bottom() { return geometry.target.bottom; }

    private boolean currentDisplay() {
        Display display = windows.getDefaultDisplay();
        if (display.getDisplayId() != displayId || display.getRotation() != rotation
                || display.getState() != Display.STATE_ON) return false;
        WindowMetrics current = windows.getCurrentWindowMetrics();
        return displayBounds.equals(current.getBounds())
                && current.getWindowInsets().isVisible(WindowInsets.Type.statusBars());
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (!insets.isVisible(WindowInsets.Type.statusBars())) {
            setVisibility(INVISIBLE);
            post(this::close);
        }
        return insets;
    }

    @Override protected void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        setVisibility(INVISIBLE);
        post(this::close);
    }

    @Override public void onDisplayChanged(int id) {
        if (mounted && id == displayId && (!currentDisplay() || !unlocked(getContext()))) close();
    }
    @Override public void onDisplayRemoved(int id) { if (id == displayId) close(); }
    @Override public void onDisplayAdded(int id) {}

    void close() {
        if (!mounted) return;
        mounted = false;
        displays.unregisterDisplayListener(this);
        label.animate().cancel();
        animate().cancel();
        windows.removeViewImmediate(this);
    }
}
