package com.leaf.hyperdragshare.codex;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class DragShareController {
    private static final String TAG = "DragShare/UI";
    private static final int PREVIEW_TEXT_WIDTH_DP = 184;
    private static final int PREVIEW_TEXT_HEIGHT_DP = 112;
    private static final int PREVIEW_IMAGE_SIZE_DP = 148;
    private static final int PORTAL_PREVIEW_TEXT_SIZE_DP = 112;
    private static final int PORTAL_PREVIEW_IMAGE_SIZE_DP = 116;
    private static final int MENU_TRIGGER_DP = 72;
    private static final int EDGE_SCROLL_FULL_SPEED_INSET_DP = 8;
    private static final long MODERN_OVERLAY_EXIT_DURATION_MS = 220L;
    private static final long LINEAR_MENU_EXIT_DURATION_MS = 160L;
    private static final long PREVIEW_EXIT_DURATION_MS = 160L;
    private static final long PREVIEW_ENTER_DURATION_MS = 140L;
    private static final int CIRCLE_EDGE_TRIGGER_DP = 76;
    private static final int CIRCLE_EDGE_SOFT_DISTANCE_DP = 180;
    private static final long CIRCLE_EDGE_OPEN_DELAY_MS = 200L;
    private static final long DUPLICATE_EVENT_WINDOW_MS = 2;
    // Emergency recovery only: normal completion still follows Root UP/CANCEL. A long
    // stationary drag remains valid for 30 seconds without input before being cancelled.
    static final long STALE_INPUT_TIMEOUT_MS = 30_000L;
    private static final ThreadPoolExecutor TARGET_QUERY_EXECUTOR =
            new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                    new LinkedBlockingQueue<>(), runnable -> {
                Thread thread = new Thread(runnable, "dragshare-target-query");
                thread.setDaemon(true);
                return thread;
            });
    private final Context context;
    private final WindowManager windowManager;
    private final BackgroundTouchBlocker backgroundTouchBlocker;
    private final OverlayWindowPolicy windowPolicy;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final LatestRequest targetQueryRequests = new LatestRequest();
    private final LatestTaskSlot targetQueryTask = new LatestTaskSlot(TARGET_QUERY_EXECUTOR);
    private final DragShareToast dragShareToast;
    private final DragShareActions actions;
    private final DragShareLifecycle lifecycle = new DragShareLifecycle();
    private Runnable staleInputWatchdog;
    private final ModernOverlayPrewarm overlayPrewarm;
    private final Runnable edgeScrollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!active || !menuShown) {
                return;
            }
            if (isCircleStyle()) {
                if (circleMenuView == null || circleScrollDirection == 0) {
                    return;
                }
                circleMenuView.scrollWindow(circleScrollDirection);
                updateSelectedTarget(lastX, lastY);
                mainHandler.postDelayed(this, circleScrollIntervalMs());
                return;
            }
            if (edgeDirection == 0 || (menuScroll == null
                    && menuVerticalScroll == null
                    && modernMenuView == null)) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            long elapsed = lastEdgeScrollUptime == 0
                    ? 16L
                    : Math.min(48L, Math.max(1L, now - lastEdgeScrollUptime));
            lastEdgeScrollUptime = now;
            float distanceWithRemainder = dpFloat(settings.scrollSpeedDpPerSecond)
                    * edgeScrollSpeedMultiplier() * elapsed / 1000f
                    + edgeScrollRemainderPx;
            int distance = (int) distanceWithRemainder;
            edgeScrollRemainderPx = distanceWithRemainder - distance;
            if (distance > 0) {
                if (modernMenuView != null) {
                    modernMenuView.scrollByPixels(edgeDirection * distance);
                } else if (menuScroll != null) {
                    menuScroll.scrollBy(edgeDirection * distance, 0);
                } else {
                    menuVerticalScroll.scrollBy(0, edgeDirection * distance);
                }
                updateSelectedTarget(lastX, lastY);
            }
            mainHandler.postDelayed(this, 16L);
        }
    };
    private final Runnable circleExpandRunnable = new Runnable() {
        @Override
        public void run() {
            if (!active || menuShown || circleMenuView == null
                    || circlePendingEdge == CircleMenuGeometry.EDGE_NONE) {
                return;
            }
            int edge = distanceFromMenuEdge(lastX, lastY) <= circleTriggerPx()
                    ? circleEdgeForPosition() : CircleMenuGeometry.EDGE_NONE;
            if (edge == circlePendingEdge) {
                circleEdge = edge;
                try {
                    showMenuOnMain();
                } catch (RuntimeException error) {
                    failOverlay("分享菜单显示失败", error);
                }
            }
        }
    };

    private volatile boolean active;
    private volatile boolean destroyed;
    private volatile long rootDownTime = -1L;
    private volatile boolean fallbackPress;
    private float rootStartX;
    private float rootStartY;
    private long movedRootDownTime = -1L;
    private StashIslandOverlay island;
    private boolean islandHover;
    private volatile long releasedRootDownTime = -1L;
    private volatile long pressHandoffTime = -1L;
    private volatile long pressPipelineDownTime = -1L;
    // startPick*Task can create Taplus' full-screen float view before this controller reaches
    // the main thread. Keep its window suppressed during that small handoff.
    private volatile boolean pendingPortalHostFloatWindowSuppression;
    private volatile CapturedContent pendingImagePreview;
    private boolean pendingImagePreviewWhileHolding;
    private DragShareSettings pendingImageSettings;
    private long pendingImageOriginDownTime = -1L;
    private boolean activeImageDragStartedFromPreview;
    private final PendingPreviewGesture pendingPreviewGesture = new PendingPreviewGesture();
    private volatile float lastObservedX = -1;
    private volatile float lastObservedY = -1;
    private volatile long lastObservedEventTime;
    private float lastX;
    private float menuDragOriginX;
    private float lastY;
    private long lastHandledEventTime = Long.MIN_VALUE;
    private int lastHandledAction = -1;
    private int edgeDirection;
    private boolean inputSourceLogged;
    private boolean duplicateStartLogged;
    private boolean backgroundBlockAttempted;
    private boolean portalGlowStartedLogged;
    private boolean portalGlowExpandedLogged;
    private long lastEdgeScrollUptime;
    private float edgeScrollRemainderPx;
    private int circleEdge = CircleMenuGeometry.EDGE_NONE;
    private int circlePendingEdge = CircleMenuGeometry.EDGE_NONE;
    private int circleScrollDirection;

    private int screenWidth;
    private int screenHeight;
    private int topInset;
    private int bottomInset;
    private int menuTop;
    private int menuHeight;
    private int menuTriggerTop;
    private int menuLeft;
    private int menuWidth;
    private int simpleMenuPosition = DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM;
    private int configuredSimpleMenuPosition = DragShareSettings.DEFAULT_SIMPLE_MENU_POSITION;




    private View previewView;
    private ModernPreviewOverlayView modernPreviewView;
    private TextView thumbnailBadgeView;
    private ModernOverlayWindow modernPreviewWindow;
    private WindowManager.LayoutParams previewParams;
    private boolean previewLayoutScheduled;
    private final Choreographer.FrameCallback previewLayoutFrame = frameTimeNanos -> applyPreviewLayout();
    private int previewWidth;
    private int previewHeight;
    private boolean modernPreviewEnterStarted;
    // Keep an exiting preview addressable until its animation completes so a new drag can
    // tear it down immediately instead of briefly stacking two overlay windows.
    private int previewExitGeneration;
    private View exitingPreviewView;
    private ModernPreviewOverlayView exitingModernPreviewView;
    private ModernOverlayWindow exitingModernPreviewWindow;

    private PortalGlowView glowView;
    private WindowManager.LayoutParams glowParams;

    private View menuView;
    private ModernMenuOverlayView modernMenuView;
    private ModernOverlayWindow modernMenuWindow;
    private Runnable modernMenuDisposeRunnable;
    private int linearMenuFadeGeneration;
    private View fadingLinearMenuView;
    private WindowManager.LayoutParams menuParams;
    private HorizontalScrollView menuScroll;
    private ScrollView menuVerticalScroll;
    private LinearLayout menuRow;
    private final List<View> menuItems = new ArrayList<>();
    private CircleMenuOverlayView circleMenuView;
    private WindowManager.LayoutParams circleMenuParams;
    private List<ShareTarget> shareTargets = new ArrayList<>();
    private boolean targetsLoaded;
    private boolean targetQueryRequested;
    private View targetQueryPreviewView;
    private ViewTreeObserver.OnDrawListener targetQueryDrawListener;
    private Runnable targetQueryStartRunnable;
    private ShareTarget selectedTarget;
    private boolean menuShown;

    private volatile Session session;
    /** Main-thread accepted Root ACTION_DOWN owner, used by delayed host callbacks. */
    private volatile long rootOperationGeneration;
    private DragShareSettings settings = DragShareSettings.defaults();
    private OverlayColors palette = OverlayColors.light();
    private final GestureDiagnostics.Stream diagnostics = new GestureDiagnostics.Stream("drag_controller");
    private final GestureTraceRecorder gestureTrace = new GestureTraceRecorder(message -> log(message));
    private String diagnosticSourcePackage;

    private String diagnosticState() {
        return active ? "DRAGGING" : pressHandoffTime >= 0L ? "HANDOFF"
                : pressPipelineDownTime >= 0L ? "ARMED" : rootDownTime >= 0L ? "PENDING" : "IDLE";
    }

    String diagnosticPackage() {
        return active && session != null ? session.payload.sourcePackage : diagnosticSourcePackage;
    }

    void notePressDiagnostics(long expectedDown, String pkg, String phase, String reason) {
        if (!GestureDiagnostics.enabled()) return;
        runOnMain(() -> {
            if (expectedDown != rootDownTime) return;
            if (pkg != null) diagnosticSourcePackage = pkg;
            traceDiagnostic("STATE", reason, phase);
        });
    }

    void traceDiagnostic(String action, String reason, String phase) {
        if (!GestureDiagnostics.enabled()) return;
        try {
            Boolean wf = previewView != null && previewView.isAttachedToWindow() ? previewView.hasWindowFocus() : null;
            Boolean vf = previewView != null && previewView.isAttachedToWindow() ? previewView.hasFocus() : null;
            diagnostics.mark(action, diagnosticPackage(), phase == null ? diagnosticState() : phase,
                    active, wf, vf, reason);
        } catch (RuntimeException ignored) { /* Observe without influencing gesture handling. */ }
    }

    DragShareController(Context context) {
        this(context, OverlayWindowPolicy.portal());
    }

    DragShareController(Context context, OverlayWindowPolicy windowPolicy) {
        this.context = context;
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.backgroundTouchBlocker = new BackgroundTouchBlocker(context);
        this.windowPolicy = windowPolicy == null ? OverlayWindowPolicy.portal() : windowPolicy;
        this.dragShareToast = new DragShareToast(context, this.windowPolicy);
        this.actions = new DragShareActions(
                context,
                mainHandler,
                dragShareToast,
                "accessibility".equals(this.windowPolicy.sourceName));
        overlayPrewarm = new ModernOverlayPrewarm(context, windowManager, mainHandler,
                new ModernOverlayPrewarm.Host() {
                    @Override
                    public boolean isDestroyed() {
                        return destroyed;
                    }

                    @Override
                    public WindowManager.LayoutParams warmupParams() {
                        return overlayParams(2, 2, "DragShare modern overlay warmup");
                    }

                    @Override
                    public void log(String message) {
                        DragShareController.log(message);
                    }

                    @Override
                    public void log(String message, Throwable error) {
                        DragShareController.log(message, error);
                    }
                });
        overlayPrewarm.start();
    }

    boolean isActive() {
        return active;
    }

    boolean canContinuePress(long downTime) {
        long currentDownTime = rootDownTime;
        if (currentDownTime >= 0L && currentDownTime != downTime) return false;
        Session current = session;
        return !active || (downTime >= 0L && current != null
                && current.rootDownTime == downTime);
    }

    boolean inputCanBlockHostTouch() {
        // Pilfering pointers can cancel the same MotionEvent stream that the fallback relies on.
        return !fallbackPress;
    }

    boolean isAwaitingRootRelease() {
        return active || (rootDownTime >= 0L && (pressHandoffTime == rootDownTime
                || pressPipelineDownTime == rootDownTime));
    }

    void notePressPipeline(long downTime) {
        if (downTime >= 0L && rootDownTime == downTime) pressPipelineDownTime = downTime;
    }

    void endPressPipeline(long downTime) {
        if (pressPipelineDownTime == downTime) pressPipelineDownTime = -1L;
    }

    /** Called on main only after the text/OCR provider has accepted the press. */
    void handoffToPress(long downTime) {
        if (downTime < 0L || rootDownTime != downTime) return;
        pressHandoffTime = downTime;
        endPressPipeline(downTime);
        Session current = session;
        if (active && current != null && current.rootDownTime == downTime) {
            current.discard();
            active = false;
            stopEdgeScroll();
            backgroundTouchBlocker.stop();
            overlayPrewarm.dispose();
            removeGestureViews();
        }
        pendingPortalHostFloatWindowSuppression = false;
        log("press accepted; native preview suppressed until root release");
    }

    void reservePortalHostFloatWindowSuppression() {
        pendingPortalHostFloatWindowSuppression = true;
    }

    boolean shouldSuppressPortalHostFloatWindow() {
        return isAwaitingRootRelease() || pendingPortalHostFloatWindowSuppression;
    }

    void show(
            CapturedContent content,
            float initialX,
            float initialY,
            DragShareSettings loadedSettings) {
        show(content, initialX, initialY, loadedSettings, rootDownTime);
    }

    void show(CapturedContent content, float initialX, float initialY,
              DragShareSettings loadedSettings, long downTime) {
        if (content == null) {
            return;
        }
        runOnMain(() -> showOnMain(content, initialX, initialY, loadedSettings, downTime, false));
    }

    /** Reclaim a still-active Root press after its OCR text handoff was shown. */
    void showContentForPressTakeover(
            CapturedContent content,
            float initialX,
            float initialY,
            DragShareSettings loadedSettings,
            long downTime) {
        showContentForPressTakeover(content, initialX, initialY, loadedSettings, downTime, false);
    }

    private void showContentForPressTakeover(
            CapturedContent content,
            float initialX,
            float initialY,
            DragShareSettings loadedSettings,
            long downTime,
            boolean reuseAttachedPreview) {
        if (content == null) return;
        runOnMain(() -> {
            if (destroyed || downTime < 0L || rootDownTime != downTime
                    || (pressHandoffTime >= 0L && pressHandoffTime != downTime)) {
                if (reuseAttachedPreview) removeGestureViews();
                if (content.isImage() && content.bitmapOwnedByDragShare
                        && !content.bitmap.isRecycled()) content.bitmap.recycle();
                log("press content takeover rejected because Root press changed");
                return;
            }
            pressHandoffTime = -1L;
            pressPipelineDownTime = -1L;
            if (active && session != null && session.rootDownTime == downTime) {
                cancelGestureOnMain("same_press_takeover");
            }
            showOnMain(content, initialX, initialY, loadedSettings, downTime,
                    reuseAttachedPreview);
        });
    }

    /** Holds a bounded preview until the user starts the drag. */
    void showPendingImagePreview(CapturedContent content, float x, float y,
                                 DragShareSettings loadedSettings, long originDownTime) {
        showPendingImagePreview(content, x, y, loadedSettings, originDownTime, false);
    }

    /**
     * Same preview, shown while the Root press is still holding. The window stays
     * NOT_TOUCHABLE so the live host touch stream is undisturbed until the user
     * either starts moving (direct takeover) or lifts (interactive pending preview).
     */
    void showPendingImagePreview(CapturedContent content, float x, float y,
                                 DragShareSettings loadedSettings, long originDownTime,
                                 boolean whileHolding) {
        if (content == null) return;
        runOnMain(() -> {
            boolean ownsRootRelease = isRootPressCurrentOrReleased(originDownTime);
            if (!ownsRootRelease) {
                recycleOwnedImage(content);
                OperationTrace.event(OperationTrace.id("press", originDownTime),
                        "preview", "pending_image_late_ignored");
                return;
            }
            if (destroyed || (loadedSettings != null
                    && !loadedSettings.isSharingEnabled(content.isImage()))) {
                recycleOwnedImage(content);
                return;
            }
            dismissPendingImagePreview(true);
            active = false;
            settings = loadedSettings == null ? DragShareSettings.defaults() : loadedSettings;
            pendingImagePreview = content;
            pendingImagePreviewWhileHolding = whileHolding;
            pendingImageSettings = settings;
            pendingImageOriginDownTime = originDownTime;
            palette = OverlayColors.from(settings.isDarkTheme(context));
            refreshDisplayGeometry();
            try {
                createPreview(content);
                if (!whileHolding) {
                    previewParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                    previewView.setOnTouchListener((view, event) -> true);
                } else {
                    previewView.setOnTouchListener(null);
                }
                // The bounded preview consumes only its own View stream. Root remains the
                // sole owner of drag recognition and outside-tap cancellation.
                float initialX = Float.isFinite(x) && x >= 0f ? x : screenWidth / 2f;
                float initialY = Float.isFinite(y) && y >= 0f
                        ? y : Math.max(topInset + dp(80), screenHeight * 0.32f);
                updatePreviewPosition(initialX, initialY, false);
                showPreviewOverlay();
                startPreviewEnterAnimation();
                if (whileHolding) {
                    OperationTrace.event(OperationTrace.id("press", originDownTime),
                            "preview", "hold_preview_shown");
                } else {
                    OperationTrace.event(OperationTrace.id("press", originDownTime),
                            "preview", "pending_image_shown");
                }
                log("press timing stage=preview_shown fromDownMs="
                        + elapsedFromPressDown(originDownTime)
                        + " mode=" + (whileHolding ? "holding" : "pending"));
            } catch (RuntimeException error) {
                dismissPendingImagePreview(true);
                failOverlay("图片预览窗口创建失败", error);
            }
        });
    }

    private void promotePendingImagePreview(float x, float y, long eventTime) {
        CapturedContent payload = pendingImagePreview;
        if (payload == null) return;
        if (previewView != null) previewView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        DragShareSettings loadedSettings = pendingImageSettings;
        long down = rootDownTime;
        float startX = pendingPreviewGesture.startX();
        float startY = pendingPreviewGesture.startY();
        detachPendingImagePreviewForPromotion();
        pressHandoffTime = -1L;
        pressPipelineDownTime = -1L;
        movedRootDownTime = -1L;
        showOnMain(payload, x, y, loadedSettings, down, true);
        activeImageDragStartedFromPreview = active && session != null && session.payload == payload;
        String source = fallbackPress ? "miui" : "root";
        handleMotionOnMain(MotionEvent.ACTION_DOWN, startX, startY, down, source, null);
        handleMotionOnMain(MotionEvent.ACTION_MOVE, x, y, eventTime, source, null);
    }

    /** Converts the live-hold preview into the active drag session when the user starts moving. */
    void takeoverHoldingImagePreview(float x, float y, long pressDownTime) {
        runOnMain(() -> {
            CapturedContent payload = pendingImagePreview;
            if (payload == null || !pendingImagePreviewWhileHolding
                    || pendingImageOriginDownTime != pressDownTime) return;
            log("press timing stage=takeover fromDownMs="
                    + elapsedFromPressDown(pressDownTime));
            DragShareSettings loadedSettings = pendingImageSettings;
            detachPendingImagePreviewForPromotion();
            showContentForPressTakeover(payload, x, y, loadedSettings, pressDownTime, true);
        });
    }

    /** Drops the live-hold preview when the press pipeline is cancelled before release. */
    void cancelHoldingImagePreview(long pressDownTime) {
        runOnMain(() -> {
            if (!pendingImagePreviewWhileHolding
                    || pendingImageOriginDownTime != pressDownTime) return;
            dismissPendingImagePreview(true);
            OperationTrace.event(OperationTrace.id("press", pressDownTime),
                    "preview", "hold_preview_cancelled");
        });
    }

    boolean holdsSourceFileOver(CapturedContent preview, long pressDownTime, float x, float y) {
        if (pendingImageOriginDownTime == pressDownTime && pendingImagePreview != null)
            return pendingImagePreview.keepsSourceFileOver(preview, x, y);
        return active && session != null && session.rootDownTime == pressDownTime
                && session.payload.keepsSourceFileOver(preview, x, y);
    }

    /** Promotes a late original into the still-pending preview. */
    boolean replacePendingImagePreview(CapturedContent replacement, long pressDownTime) {
        if (replacement == null || !replacement.isImage()) return false;
        if (Looper.myLooper() == Looper.getMainLooper() && pendingImagePreview == null) {
            return false;
        }
        runOnMain(() -> {
            CapturedContent current = pendingImagePreview;
            if (current == null || !current.isImage()
                    || pendingImageOriginDownTime != pressDownTime) {
                recycleOwnedImage(replacement);
                return;
            }
            if (!CapturedContent.shouldReplaceImage(current, replacement)) {
                recycleOwnedImage(replacement);
                return;
            }
            if (modernPreviewView != null) {
                modernPreviewView.setPreviewContent(replacement);
            } else {
                ImageView image = findPreviewImage(previewView);
                if (image == null) {
                    recycleOwnedImage(replacement);
                    return;
                }
                image.setImageBitmap(replacement.bitmap);
                if (replacement.hasSourceFile() && thumbnailBadgeView != null) {
                    thumbnailBadgeView.setVisibility(View.GONE);
                }
            }
            pendingImagePreview = replacement;
            recycleOwnedImage(current);
            OperationTrace.event(OperationTrace.id("press", pressDownTime),
                    "preview", "original_image_promoted");
        });
        return true;
    }

    /** Upgrades the payload only for the Root press that owns this active drag or pending UP. */
    boolean replaceActiveImagePayload(CapturedContent replacement, long pressDownTime) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> replaceActiveImagePayload(replacement, pressDownTime));
            return true;
        }
        Session current = session;
        if (replacement == null || !replacement.isImage() || !replacement.hasSourceFile()
                || replacement.imageOrigin != CapturedContent.ImageOrigin.REFERENCED_MEDIA
                || current == null || !current.payload.isImage() || current.rootDownTime != pressDownTime
                || (!active && current.pendingTarget == null)) return false;
        if (!replacement.keepsSourceFileOver(current.payload, lastX, lastY)) return false;
        CapturedContent previous = current.payload;
        if (previous.hasSourceFile() || !CapturedContent.shouldReplaceImage(previous, replacement)) return false;
        current.payload = replacement;
        // An unfinished PNG encoder still reads the preview. Its callback releases it.
        boolean previewStageFinished = current.stagedUri != null || current.stagingFailed;
        current.stagedUri = null;
        current.stagingFailed = false;
        if (modernPreviewView != null) modernPreviewView.setPreviewContent(replacement);
        else {
            ImageView image = findPreviewImage(previewView);
            if (image != null) image.setImageBitmap(replacement.bitmap);
            if (thumbnailBadgeView != null) thumbnailBadgeView.setVisibility(View.GONE);
        }
        if (previewStageFinished) recycleOwnedImage(previous);
        stageSession(current);
        return true;
    }

    boolean canUpgradeImagePayload(long pressDownTime) {
        Session current = session;
        return current != null && current.rootDownTime == pressDownTime
                && current.payload.isImage() && !current.payload.hasSourceFile()
                && (active || current.pendingTarget != null) && !current.cancelled;
    }

    private static ImageView findPreviewImage(View view) {
        if (view instanceof ImageView) return (ImageView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            ImageView image = findPreviewImage(group.getChildAt(i));
            if (image != null) return image;
        }
        return null;
    }

    private boolean isRootPressCurrentOrReleased(long pressDownTime) {
        if (pressDownTime < 0L) return false;
        if (rootDownTime >= 0L) {
            return releasedRootDownTime < 0L && rootDownTime <= pressDownTime;
        }
        return releasedRootDownTime >= 0L && releasedRootDownTime <= pressDownTime;
    }

    private void dismissPendingImagePreview(boolean recyclePayload) {
        CapturedContent payload = pendingImagePreview;
        pendingImagePreview = null;
        pendingImagePreviewWhileHolding = false;
        pendingImageSettings = null;
        pendingImageOriginDownTime = -1L;
        pendingPreviewGesture.reset();
        if (previewView != null || modernPreviewWindow != null) removeGestureViews();
        if (recyclePayload) recycleOwnedImage(payload);
    }

    /** Clears pending ownership while keeping the already attached preview window for promotion. */
    private void detachPendingImagePreviewForPromotion() {
        pendingImagePreview = null;
        pendingImagePreviewWhileHolding = false;
        pendingImageSettings = null;
        pendingImageOriginDownTime = -1L;
        pendingPreviewGesture.reset();
        if (previewView != null) {
            previewView.setOnTouchListener(null);
        }
        if (previewParams != null
                && (previewParams.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0) {
            previewParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            if (modernPreviewWindow != null) {
                modernPreviewWindow.updateLayout();
            } else if (previewView != null && previewView.isAttachedToWindow()) {
                try {
                    windowManager.updateViewLayout(previewView, previewParams);
                } catch (RuntimeException error) {
                    log("preview promotion layout update failed", error);
                }
            }
        }
    }

    private static void recycleOwnedImage(CapturedContent content) {
        if (content != null && content.isImage() && content.bitmapOwnedByDragShare
                && !content.bitmap.isRecycled()) content.bitmap.recycle();
    }

    private void handlePendingOutsideEvent(int action, float x, float y, long eventTime) {
        if (pendingImagePreview == null || previewParams == null) return;
        PendingPreviewGesture.Outcome outcome = pendingPreviewGesture.onEvent(
                action, x, y, previewParams.x, previewParams.y,
                previewParams.x + previewWidth, previewParams.y + previewHeight,
                android.view.ViewConfiguration.get(context).getScaledTouchSlop());
        if (outcome == PendingPreviewGesture.Outcome.START_DRAG) {
            promotePendingImagePreview(x, y, eventTime);
        } else if (outcome == PendingPreviewGesture.Outcome.CANCEL_PREVIEW) {
            dismissPendingImagePreview(true);
        }
    }

    void cancelActiveSession() {
        runOnMain(() -> {
            if (pendingImagePreview != null) dismissPendingImagePreview(true);
            cancelGestureOnMain("explicit_cancel_active_session");
        });
    }

    float latestPointerX() {
        return lastObservedX;
    }

    float latestPointerY() {
        return lastObservedY;
    }

    boolean hasPendingImagePreview() {
        return pendingImagePreview != null;
    }

    /** True when the preview waits for a second press; live-hold previews keep the press stream. */
    boolean hasInteractivePendingImagePreview() {
        return pendingImagePreview != null && !pendingImagePreviewWhileHolding;
    }

    void acceptPointerEvent(
            int action,
            float x,
            float y,
            long eventTime,
            String source) {
        acceptPointerEvent(action, x, y, eventTime, source, null);
    }

    void acceptPointerEvent(
            int action,
            float x,
            float y,
            long eventTime,
            String source,
            Runnable beforeFinish) {
        boolean physicalInput = "root".equals(source) || "miui".equals(source);
        if (physicalInput && action == MotionEvent.ACTION_DOWN) {
            fallbackPress = "miui".equals(source);
            diagnosticSourcePackage = null;
            rootDownTime = eventTime;
            releasedRootDownTime = -1L;
            pressHandoffTime = -1L;
            pressPipelineDownTime = -1L;
        }
        long downTime = rootDownTime;
        Session terminalOwner = active && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                ? session : null;
        if (action != MotionEvent.ACTION_MOVE) {
            gestureTrace.samplePointerReceived(action, x, y, eventTime, source, () -> active);
        }
        lastObservedX = x;
        lastObservedY = y;
        lastObservedEventTime = eventTime;
        mainHandler.post(() -> {
            if (physicalInput && action == MotionEvent.ACTION_DOWN) {
                // Advance ownership once, when the selected physical stream starts a new gesture.
                rootOperationGeneration++;
                rootStartX = x;
                rootStartY = y;
                movedRootDownTime = -1L;
            } else if (action == MotionEvent.ACTION_MOVE && "root".equals(source)
                    && downTime >= 0 && movedRootDownTime != downTime
                    && Math.hypot(x - rootStartX, y - rootStartY) > android.view.ViewConfiguration.get(context).getScaledTouchSlop()) {
                movedRootDownTime = downTime;
                if (active) showIslandForDrag();
            }
            if (GestureDiagnostics.enabled()) {
                try {
                    diagnostics.root(action, x, y, Float.NaN, Float.NaN, downTime, eventTime,
                            diagnosticPackage(), diagnosticState(), active,
                            previewView != null && previewView.isAttachedToWindow() ? previewView.hasWindowFocus() : null,
                            previewView != null && previewView.isAttachedToWindow() ? previewView.hasFocus() : null,
                            "input_" + source);
                } catch (RuntimeException ignored) { /* Diagnostics remain optional. */ }
            }
            boolean traceWasActive = active;
            gestureTrace.record(action, x, y, eventTime, source);
            boolean pendingPreviewOwnsRootEvent = physicalInput
                    && pendingImagePreview != null && !pendingImagePreviewWhileHolding;
            if (pendingPreviewOwnsRootEvent) {
                handlePendingOutsideEvent(action, x, y, eventTime);
            }
            if (active && !inputSourceLogged) {
                inputSourceLogged = true;
                log("input source=" + source
                        + " action=" + MotionEvent.actionToString(action)
                        + " point=" + Math.round(x) + "," + Math.round(y));
            }
            try {
                if (pendingPreviewOwnsRootEvent) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        finishGestureOnMain(false, beforeFinish,
                                source + "_pending_preview_terminal");
                    }
                } else {
                    if (physicalInput && active && session != null && (session.rootDownTime != downTime
                            || (terminalOwner != null && session != terminalOwner))) return;
                    handleMotionOnMain(action, x, y, eventTime, source, beforeFinish);
                }
            } finally {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    finishGestureTrace(source, eventTime, traceWasActive);
                }
                if (physicalInput
                        && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                    if (rootDownTime == downTime) {
                        if (action == MotionEvent.ACTION_UP) releasedRootDownTime = downTime;
                        rootDownTime = -1L;
                    }
                    if (pressHandoffTime == downTime) pressHandoffTime = -1L;
                    endPressPipeline(downTime);
                }
            }
        });
    }

    private void finishGestureTrace(String source, long eventTime, boolean wasActive) {
        long durationMs = gestureTrace.durationMs(eventTime);
        boolean worthKeeping = wasActive || menuShown
                || ("root".equals(source) && durationMs >= 650L);
        gestureTrace.finish(source, eventTime, worthKeeping, wasActive, menuShown);
    }

    /** Called by a root-backed source after it has created an active drag session. */
    void onRootDragSessionStarted() {
        runOnMain(() -> {
            if (active) {
                startBackgroundBlockerIfEnabled();
            }
        });
    }

    void finishFromControlEvent() {
        Session expectedSession = session;
        if (expectedSession == null) return;
        mainHandler.post(() -> {
            if (!active || session != expectedSession) {
                return;
            }
            handlePointerOnMain(lastObservedX, lastObservedY);
            // The fallback path does not have a physical root ACTION_UP callback.
            finishGestureOnMain(true, null, "host_control_257");
        });
    }

    void onHostTaskCancelled() {
        traceDiagnostic("HOST_CANCEL_SCHEDULED", "host_cancel_delay_32ms", null);
        long expectedGeneration = rootOperationGeneration;
        Session expectedSession = session;
        // Give the queued 257/control callback a chance to finish the drag first.
        mainHandler.postDelayed(() -> {
            if (rootOperationGeneration != expectedGeneration || session != expectedSession) {
                traceDiagnostic("HOST_CANCEL_RESOLVED", "stale_root_owner", null);
                return;
            }
            if (active) {
                cancelGestureOnMain("delayed_host_cancel_task");
            } else if (expectedSession != null) {
                // That owner already completed its own cleanup; do not clean current-oriented state again.
                traceDiagnostic("HOST_CANCEL_RESOLVED", "owner_already_finished", null);
            } else {
                traceDiagnostic("HOST_CANCEL_RESOLVED", "inactive_at_delayed_callback", null);
                backgroundTouchBlocker.stop();
                if (!isPreviewExitPending()) {
                    removeGestureViews();
                }
            }
        }, 32L);
    }

    void destroy() {
        traceDiagnostic("DESTROY", "controller_destroy", null);
        destroyed = true;
        lifecycle.destroy();
        rootDownTime = -1L;
        pressHandoffTime = -1L;
        pressPipelineDownTime = -1L;
        pendingPortalHostFloatWindowSuppression = false;
        runOnMain(() -> {
            boolean diagnosticWasActive = active;
            active = false;
            if (diagnosticWasActive) traceDiagnostic("DRAG_STOP", "controller_destroy", "CANCELLED");
            if (session != null && session.pendingTarget == null) {
                session.discard();
            }
            overlayPrewarm.dispose();
            stopEdgeScroll();
            backgroundTouchBlocker.stop();
            dismissPendingImagePreview(true);
            removeGestureViews();
            dragShareToast.close();
        });
    }

    private void showOnMain(
            CapturedContent payload,
            float requestedInitialX,
            float requestedInitialY,
            DragShareSettings loadedSettings,
            long downTime) {
        showOnMain(payload, requestedInitialX, requestedInitialY, loadedSettings, downTime, false);
    }

    private void showOnMain(
            CapturedContent payload,
            float requestedInitialX,
            float requestedInitialY,
            DragShareSettings loadedSettings,
            long downTime,
            boolean reuseAttachedPreview) {
        String operation = OperationTrace.id("press", downTime);
        if (downTime < 0L) {
            pendingPortalHostFloatWindowSuppression = false;
            if (reuseAttachedPreview) removeGestureViews();
            if (payload.isImage() && payload.bitmapOwnedByDragShare
                    && !payload.bitmap.isRecycled()) payload.bitmap.recycle();
            OperationTrace.event(operation, "show", "rejected_no_root");
            log("native preview skipped because no physical Root gesture was observed");
            return;
        }
        boolean ownsCurrentPress = isRootPressCurrentOrReleased(downTime);
        if (!ownsCurrentPress || (downTime >= 0L && downTime == pressHandoffTime)) {
            pendingPortalHostFloatWindowSuppression = false;
            if (reuseAttachedPreview) removeGestureViews();
            OperationTrace.event(operation, "show", "rejected_stale");
            recycleOwnedImage(payload);
            return;
        }
        if (destroyed) {
            pendingPortalHostFloatWindowSuppression = false;
            if (reuseAttachedPreview) removeGestureViews();
            OperationTrace.event(operation, "show", "rejected_destroyed");
            recycleOwnedImage(payload);
            return;
        }
        if (pendingImagePreview != null && pendingImagePreview != payload) {
            dismissPendingImagePreview(true);
        }
        if (active) {
            pendingPortalHostFloatWindowSuppression = false;
            OperationTrace.event(operation, "show", "rejected_duplicate");
            recycleOwnedImage(payload);
            if (!duplicateStartLogged) {
                duplicateStartLogged = true;
                log("duplicate Taplus start ignored during active drag");
            }
            return;
        }
        activeImageDragStartedFromPreview = false;
        active = false;
        inputSourceLogged = false;
        duplicateStartLogged = false;
        backgroundBlockAttempted = false;
        portalGlowStartedLogged = false;
        portalGlowExpandedLogged = false;
        shareTargets = new ArrayList<>();
        targetsLoaded = false;
        targetQueryRequested = false;
        lastHandledEventTime = Long.MIN_VALUE;
        lastHandledAction = -1;
        settings = loadedSettings == null ? DragShareSettings.defaults() : loadedSettings;
        if (GestureDiagnostics.enabled()) diagnosticSourcePackage = payload.sourcePackage;

        configuredSimpleMenuPosition = settings.simpleMenuPosition;

        palette = OverlayColors.from(settings.isDarkTheme(context));
        stopEdgeScroll();
        backgroundTouchBlocker.stop();
        if (!reuseAttachedPreview) removeGestureViews();

        if (!settings.isSharingEnabled(payload.isImage())) {
            pendingPortalHostFloatWindowSuppression = false;
            if (reuseAttachedPreview) removeGestureViews();
            log("sharing disabled kind=" + payload.kind);
            return;
        }

        try {
            refreshDisplayGeometry();
            DragShareLifecycle.SessionToken sessionToken = lifecycle.beginSession();
            session = new Session(payload, downTime, operation, sessionToken);
            if (!reuseAttachedPreview) createPreview(payload);
            createGlow();
            if (glowView != null && glowParams != null) {
                windowManager.addView(glowView, glowParams);
                glowView.start();
            }
            float initialX = Float.isFinite(requestedInitialX) && requestedInitialX >= 0f
                    ? requestedInitialX
                    : screenWidth / 2f;
            float initialY = Float.isFinite(requestedInitialY) && requestedInitialY >= 0f
                    ? requestedInitialY
                    : Math.max(topInset + dp(80), screenHeight * 0.32f);
            lastX = initialX;
            menuDragOriginX = initialX;
            lastY = initialY;
            simpleMenuPosition = GestureMath.initialMenuPosition(
                    configuredSimpleMenuPosition, initialX, screenWidth);
            updateGestureMenuPosition(initialX, initialY);
            updateMenuGeometry();
            updatePreviewPosition(initialX, initialY, reuseAttachedPreview);
            if (!reuseAttachedPreview) showPreviewOverlay();
            active = true;
            showIslandForDrag();
            traceDiagnostic("DRAG_START", "preview_attached", "DRAGGING");
            OperationTrace.event(operation, "show", "accepted");
            OperationTrace.event(operation, "preview", "attached");
            refreshStaleInputWatchdog();
            pendingPortalHostFloatWindowSuppression = false;
            traceAccessibility("overlay added kind=" + payload.kind);
            updatePortalPullEffect(initialX, initialY);
            if (!reuseAttachedPreview) startPreviewEnterAnimation();

            if (reuseAttachedPreview) {
                // The held preview is already visible and may never need another draw.
                queryTargetsForSession(session, payload, initialX, initialY);
            } else {
                loadTargetsAndCreateMenu(session, payload, initialX, initialY);
            }
        } catch (RuntimeException error) {
            OperationTrace.event(operation, "preview", "failed_" + error.getClass().getSimpleName());
            failOverlay("拖拽窗口创建失败", error);
            return;
        }

        if (payload.isImage()) stageSession(session);
    }

    private void stageSession(Session stagedSession) {
        if (stagedSession == null || !stagedSession.payload.isImage()) return;
        stagedSession.stagingGeneration++;
        final int stageGeneration = stagedSession.stagingGeneration;
        final CapturedContent stagedPayload = stagedSession.payload;
        OperationTrace.event(stagedSession.operationId, "stage", "requested");
        stagedSession.stagingTask = ImageStagingClient.stage(context, stagedPayload, new ImageStagingClient.Callback() {
            @Override
            public void onStaged(Uri uri) {
                mainHandler.post(() -> {
                    if (stageGeneration != stagedSession.stagingGeneration || !acceptsStageResult(stagedSession)) {
                        if (stageGeneration != stagedSession.stagingGeneration) recycleOwnedImage(stagedPayload);
                        OperationTrace.event(stagedSession.operationId, "stage", "late_ignored", uri);
                        return;
                    }
                    stagedSession.stagedUri = uri;
                    OperationTrace.event(stagedSession.operationId, "stage", "completed", uri);
                    if (stagedSession.pendingTarget != null) {
                        launchPendingShare(stagedSession);
                    }
                });
            }

            @Override
            public void onFailure(Throwable error) {
                mainHandler.post(() -> {
                    if (stageGeneration == stagedSession.stagingGeneration && acceptsStageResult(stagedSession)) {
                        stagedSession.stagingFailed = true;
                        OperationTrace.event(stagedSession.operationId, "stage",
                                "failed_" + error.getClass().getSimpleName());
                        log("image staging failed error=" + error.getClass().getSimpleName());
                        if (stagedSession.pendingTarget != null) {
                            launchPendingShare(stagedSession);
                        }
                    } else {
                        if (stageGeneration != stagedSession.stagingGeneration) recycleOwnedImage(stagedPayload);
                        OperationTrace.event(stagedSession.operationId, "stage", "late_ignored");
                    }
                });
            }
        });
    }

    private boolean acceptsStageResult(Session request) {
        return !request.cancelled && (request.pendingTarget != null
                || (!destroyed && lifecycle.isCurrent(request.lifecycleToken)));
    }

    private void loadTargetsAndCreateMenu(
            Session capturedSession,
            CapturedContent payload,
            float initialX,
            float initialY) {
        View targetPreview = previewView;
        ViewTreeObserver.OnDrawListener drawListener = new ViewTreeObserver.OnDrawListener() {
                    @Override
                    public void onDraw() {
                        if (targetQueryRequested || destroyed || !active
                                || session != capturedSession) {
                            return;
                        }
                        targetQueryRequested = true;
                        Runnable startQuery = () -> {
                            ViewTreeObserver observer = targetPreview.getViewTreeObserver();
                            if (observer.isAlive()) {
                                observer.removeOnDrawListener(this);
                            }
                            if (targetQueryPreviewView == targetPreview) {
                                targetQueryPreviewView = null;
                                targetQueryDrawListener = null;
                                targetQueryStartRunnable = null;
                            }
                            if (destroyed || !active || session != capturedSession) return;
                            queryTargetsForSession(
                                    capturedSession, payload, initialX, initialY);
                        };
                        targetQueryPreviewView = targetPreview;
                        targetQueryDrawListener = this;
                        targetQueryStartRunnable = startQuery;
                        targetPreview.post(startQuery);
                    }
                };
        targetQueryPreviewView = targetPreview;
        targetQueryDrawListener = drawListener;
        targetPreview.getViewTreeObserver().addOnDrawListener(drawListener);
    }

    private void queryTargetsForSession(
            Session capturedSession,
            CapturedContent payload,
            float initialX,
            float initialY) {
        cancelTargetQuery();
        long request = targetQueryRequests.begin();
        DragShareSettings menuSettings = settings;
        targetQueryTask.submit(() -> {
            long started = SystemClock.elapsedRealtime();
            List<ShareTarget> queried;
            try {
                queried = ShareTargetRepository.queryMenu(context, payload, menuSettings);
            } catch (RuntimeException error) {
                mainHandler.post(() -> {
                            if (targetQueryRequests.accepts(request)
                            && !destroyed && active && session == capturedSession
                            && lifecycle.isCurrent(capturedSession.lifecycleToken)) {
                        failOverlay("分享目标读取失败", error);
                    }
                });
                return;
            }
            long elapsedMs = SystemClock.elapsedRealtime() - started;
            mainHandler.post(() -> {
                if (!targetQueryRequests.accepts(request)
                        || destroyed || !active || session != capturedSession
                        || !lifecycle.isCurrent(capturedSession.lifecycleToken)) {
                    return;
                }
                shareTargets = queried;
                targetsLoaded = true;
                createMenu();
                if (isCircleStyle() && circleMenuView != null && circleMenuParams != null) {
                    circleMenuView.setVisibility(View.VISIBLE);
                    windowManager.addView(circleMenuView, circleMenuParams);
                    if (!islandHover) updateCirclePointer(lastX, lastY);
                }
                if (!islandHover && !isCircleStyle() && shouldShowSimpleMenu(lastX, lastY)) {
                    showMenuOnMain();
                }
                log("preview shown kind=" + payload.kind
                        + " source=" + payload.sourcePackage
                        + " targets=" + shareTargets.size()
                        + " targetQueryMs=" + elapsedMs
                        + " fromDownMs=" + elapsedFromPressDown(capturedSession.rootDownTime)
                        + " style=" + settings.uiStyle
                        + " blockBackground=" + settings.blockBackgroundScroll
                        + " at=" + Math.round(initialX) + "," + Math.round(initialY));
            });
        });
    }

    private void cancelTargetQuery() {
        targetQueryRequests.invalidate();
        targetQueryTask.cancel();
    }

    private void cancelPreviewTargetLoad() {
        View targetPreview = targetQueryPreviewView;
        Runnable startQuery = targetQueryStartRunnable;
        ViewTreeObserver.OnDrawListener drawListener = targetQueryDrawListener;
        targetQueryPreviewView = null;
        targetQueryStartRunnable = null;
        targetQueryDrawListener = null;
        if (targetPreview == null) return;
        if (startQuery != null) targetPreview.removeCallbacks(startQuery);
        if (drawListener != null) {
            ViewTreeObserver observer = targetPreview.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnDrawListener(drawListener);
        }
    }

    private void createPreview(CapturedContent payload) {
        if (isModernStyle()) {
            int side = ModernPreviewSizer.squareSidePx(
                    payload,
                    screenWidth,
                    context.getResources().getDisplayMetrics().density);
            previewWidth = side;
            previewHeight = side;
            modernPreviewView = new ModernPreviewOverlayView(context, payload, settings);
            thumbnailBadgeView = null;
            previewView = modernPreviewView;
            previewParams = overlayParams(previewWidth, previewHeight, "DragShare modern preview");
            modernPreviewWindow = new ModernOverlayWindow(
                    context,
                    windowManager,
                    modernPreviewView,
                    previewParams,
                    dp(settings.modernBlurRadiusDp));
            return;
        }
        boolean portalStyle = isPortalStyle();
        boolean circleStyle = isCircleStyle();
        boolean compactStyle = portalStyle || circleStyle;
        FrameLayout standardPreviewView = new FrameLayout(context);
        previewView = standardPreviewView;
        previewView.setClipToOutline(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            previewView.setForceDarkAllowed(false);
        }
        previewView.setElevation(dp(compactStyle ? 6 : 8));
        previewView.setBackground(roundDrawable(
                palette.previewBackground,
                compactStyle ? 12 : 8));

        if (compactStyle) {
            int sizeDp = !payload.isImage()
                    ? PORTAL_PREVIEW_TEXT_SIZE_DP
                    : PORTAL_PREVIEW_IMAGE_SIZE_DP;
            previewWidth = dp(sizeDp);
            previewHeight = dp(sizeDp);
            if (!payload.isImage()) {
                TextView text = new TextView(context);
                text.setText(payload.text);
                text.setTextColor(palette.primaryText);
                text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                text.setGravity(Gravity.CENTER);
                text.setPadding(dp(7), dp(7), dp(7), dp(7));
                text.setMaxLines(4);
                text.setEllipsize(android.text.TextUtils.TruncateAt.END);
                standardPreviewView.addView(text, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                ImageView image = new ImageView(context);
                image.setImageBitmap(payload.bitmap);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setPadding(dp(3), dp(3), dp(3), dp(3));
                standardPreviewView.addView(image, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } else if (!payload.isImage()) {
            previewWidth = dp(PREVIEW_TEXT_WIDTH_DP);
            previewHeight = dp(PREVIEW_TEXT_HEIGHT_DP);
            TextView text = new TextView(context);
            text.setText(payload.text);
            text.setTextColor(palette.primaryText);
            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            text.setGravity(Gravity.CENTER_VERTICAL);
            text.setPadding(dp(12), dp(10), dp(12), dp(10));
            text.setMaxLines(4);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            standardPreviewView.addView(text, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            previewWidth = dp(PREVIEW_IMAGE_SIZE_DP);
            previewHeight = dp(PREVIEW_IMAGE_SIZE_DP);
            ImageView image = new ImageView(context);
            image.setImageBitmap(payload.bitmap);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setPadding(dp(6), dp(6), dp(6), dp(6));
            standardPreviewView.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        if (payload.isImage() && payload.imageOrigin == CapturedContent.ImageOrigin.NODE_THUMBNAIL) {
            TextView badge = new TextView(context);
            thumbnailBadgeView = badge;
            badge.setText("缩略图");
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            badge.setPadding(dp(7), dp(3), dp(7), dp(3));
            badge.setBackground(roundDrawable(0xB0000000, 8));
            FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.START);
            badgeParams.setMargins(dp(7), 0, 0, dp(7));
            standardPreviewView.addView(badge, badgeParams);
        }

        previewParams = overlayParams(previewWidth, previewHeight, "DragShare preview");
    }

    private void showPreviewOverlay() {
        if (isModernStyle()) {
            modernPreviewWindow.show();
        } else {
            previewView.setAlpha(0f);
            previewView.setScaleX(0.96f);
            previewView.setScaleY(0.96f);
            windowManager.addView(previewView, previewParams);
        }
    }

    private void createGlow() {
        if (!isPortalStyle()) {
            glowView = null;
            glowParams = null;
            return;
        }
        glowView = new PortalGlowView(
                context,
                settings.isDarkTheme(context),
                bottomInset);
        glowParams = overlayParams(screenWidth, screenHeight, "DragShare portal glow");
    }

    private void startPreviewEnterAnimation() {
        if (isModernStyle()) {
            enableModernLocalBlurAndReveal();
            return;
        }
        previewView.animate()
                .alpha(isPortalStyle() ? 0.94f : 1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(PREVIEW_ENTER_DURATION_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void enableModernLocalBlurAndReveal() {
        ModernPreviewOverlayView preview = modernPreviewView;
        if (preview == null) {
            return;
        }
        modernPreviewEnterStarted = false;
        int blurRadiusPx = dp(settings.modernBlurRadiusDp);
        boolean enabled = modernPreviewWindow != null
                && modernPreviewWindow.isNativeBackdropBlurEnabled();
        log("modern Android background blur " + (enabled ? "enabled" : "unavailable")
                + " radiusPx=" + blurRadiusPx);
        revealModernPreview(preview);
    }

    private void revealModernPreview(ModernPreviewOverlayView preview) {
        if (preview == null || modernPreviewEnterStarted) {
            return;
        }
        modernPreviewEnterStarted = true;
        if (modernPreviewWindow != null) {
            modernPreviewWindow.showAnimated();
        } else {
            preview.showAnimated();
        }
    }
    private void createMenu() {
        updateMenuGeometry();
        if (isModernStyle()) {
            Map<ShareTarget, Drawable> icons = new LinkedHashMap<>();
            for (ShareTarget target : shareTargets) {
                icons.put(target, iconForTarget(target));
            }
            modernMenuView = new ModernMenuOverlayView(
                    context,
                    new ArrayList<>(shareTargets),
                    icons,
                    settings,
                    isVerticalSimpleMenu());
            menuView = modernMenuView;
            menuParams = overlayParams(menuWidth, menuHeight, "DragShare modern targets");
            menuParams.x = menuLeft;
            menuParams.y = menuTop;
            modernMenuWindow = new ModernOverlayWindow(
                    context,
                    windowManager,
                    modernMenuView,
                    menuParams,
                    dp(settings.modernBlurRadiusDp));
            return;
        }
        if (isCircleStyle()) {
            circleMenuView = new CircleMenuOverlayView(
                    context,
                    screenWidth,
                    screenHeight,
                    topInset,
                    bottomInset,
                    settings.isDarkTheme(context),
                    palette.accent,
                    palette.primaryText,
                    palette.selectedItemBackground,
                    palette.selectedItemBorder,
                    settings.iconOpacityPercent);
            circleMenuView.setTargets(shareTargets);
            circleMenuParams = overlayParams(
                    screenWidth,
                    screenHeight,
                    "DragShare circle menu");
            return;
        }
        boolean portalStyle = isPortalStyle();
        boolean vertical = isVerticalSimpleMenu();
        FrameLayout linearMenuView = new FrameLayout(context);
        menuView = linearMenuView;
        linearMenuView.setClipChildren(false);
        linearMenuView.setClipToPadding(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            linearMenuView.setForceDarkAllowed(false);
        }
        int horizontalPadding = dp(4);
        int verticalPadding = dp(4);
        int bottomPadding = dp(portalStyle ? 2 : 4);
        addLinearMenuBackground();
        linearMenuView.setElevation(dp(portalStyle ? 0 : 10));

        FrameLayout menuContent = new FrameLayout(context);
        menuContent.setClipChildren(false);
        menuContent.setClipToPadding(false);
        menuContent.setPadding(
                horizontalPadding,
                verticalPadding,
                horizontalPadding,
                bottomPadding);
        linearMenuView.addView(menuContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        menuRow = new LinearLayout(context);
        menuRow.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        menuRow.setGravity(vertical ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER_VERTICAL);
        menuRow.setClipChildren(false);
        menuRow.setClipToPadding(false);
        if (vertical) {
            menuVerticalScroll = new ScrollView(context);
            menuVerticalScroll.setVerticalScrollBarEnabled(false);
            menuVerticalScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            menuVerticalScroll.setClipToPadding(false);
            menuVerticalScroll.setClipChildren(false);
            menuVerticalScroll.addView(menuRow, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            menuContent.addView(menuVerticalScroll, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            menuScroll = new HorizontalScrollView(context);
            menuScroll.setHorizontalScrollBarEnabled(false);
            menuScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            menuScroll.setClipToPadding(false);
            menuScroll.setClipChildren(false);
            menuScroll.setFillViewport(false);
            menuScroll.addView(menuRow, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            menuContent.addView(menuScroll, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        menuItems.clear();
        if (shareTargets.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("没有可用的分享应用");
            empty.setTextColor(palette.secondaryText);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setGravity(Gravity.CENTER);
            if (vertical) {
                menuRow.addView(empty, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            } else if (portalStyle) {
                menuRow.addView(empty, new LinearLayout.LayoutParams(
                        screenWidth,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                menuContent.addView(empty, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } else {
            int itemWidth = dp(LinearMenuGeometry.ITEM_WIDTH_DP);
            int itemHeight = dp(LinearMenuGeometry.ITEM_HEIGHT_DP);
            int iconSize = dp(40);
            for (ShareTarget target : shareTargets) {
                LinearLayout item = new LinearLayout(context);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setPadding(dp(3), dp(3), dp(3), dp(3));
                item.setTag(target);
                item.setBackground(itemBackground(target, false));

                ImageView icon = new ImageView(context);
                icon.setImageDrawable(iconForTarget(target));
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                icon.setAlpha(settings.iconOpacityPercent / 100f);
                item.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

                TextView label = new TextView(context);
                label.setText(target.label);
                label.setTextColor(palette.primaryText);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(1);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setAlpha(settings.iconOpacityPercent / 100f);
                if (portalStyle) {
                    label.setShadowLayer(dpFloat(2), 0f, dpFloat(1),
                            settings.isDarkTheme(context)
                                    ? 0xCC000000
                                    : 0x66000000);
                }
                item.addView(label, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(22)));

                if (vertical) {
                    int width = Math.max(1, menuWidth - dp(8));
                    menuRow.addView(item, new LinearLayout.LayoutParams(width, itemHeight));
                } else {
                    menuRow.addView(item, new LinearLayout.LayoutParams(itemWidth, itemHeight));
                }
                menuItems.add(item);
            }
        }

        menuParams = overlayParams(menuWidth, menuHeight, "DragShare targets");
        menuParams.x = menuLeft;
        menuParams.y = menuTop;
    }

    private void addLinearMenuBackground() {
        if (!(menuView instanceof FrameLayout)) {
            return;
        }
        FrameLayout linearMenuView = (FrameLayout) menuView;
        int cornerRadiusDp = isPortalStyle() ? 16 : settings.simpleMenuCornerRadiusDp;
        View background = new View(context);
        background.setBackground(roundDrawable(
                applyAbsoluteOpacity(palette.menuBackground, 100),
                cornerRadiusDp));
        background.setAlpha(isPortalStyle() ? 0.94f : simpleMenuBackgroundOpacityFraction(
                settings.simpleMenuOpacityPercent));
        linearMenuView.addView(background, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        int cornerRadiusPx = dp(cornerRadiusDp);
        linearMenuView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadiusPx);
            }
        });
        linearMenuView.setClipToOutline(true);
    }

    private void handleMotionOnMain(
            int action,
            float x,
            float y,
            long eventTime,
            String source,
            Runnable beforeFinish) {
        if (pendingImagePreview != null) return;
        if (!active) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                finishGestureOnMain(false, beforeFinish, source + "_terminal_while_inactive");
            }
            return;
        }
        // Only pilfer once the authoritative root stream has produced an
        // event. The MIUI fallback cannot safely consume its synthetic cancel.
        if ("root".equals(source)
                && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE)) {
            startBackgroundBlockerIfEnabled();
        }
        // Distinct root touch frames can share the same millisecond.
        if (eventTime == lastHandledEventTime && action == lastHandledAction
                && eventTime != 0 && eventTime > lastObservedEventTime - DUPLICATE_EVENT_WINDOW_MS
                && (action != MotionEvent.ACTION_MOVE || (x == lastX && y == lastY))) {
            return;
        }
        lastHandledEventTime = eventTime;
        lastHandledAction = action;
        lastX = x;
        lastY = y;
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            refreshStaleInputWatchdog();
        }

        if (action == MotionEvent.ACTION_CANCEL) {
            log("gesture cancelled source=" + source);
            finishGestureOnMain(false, beforeFinish, source + "_cancel");
            return;
        }
        if (action == MotionEvent.ACTION_UP) {
            try {
                handlePointerOnMain(x, y);
            } finally {
                log("gesture finished source=" + source
                        + " point=" + Math.round(x) + "," + Math.round(y)
                        + " menu=" + menuShown);
                boolean islandDrop = "root".equals(source) && island != null && session != null
                        && session.rootDownTime == rootDownTime && island.accepts(x, y);
                finishGestureOnMain(true, beforeFinish, source + "_up", islandDrop);
            }
        } else handlePointerOnMain(x, y);
    }

    private void showIslandForDrag() {
        if (!settings.stashIslandEnabled || fallbackPress || session == null
                || movedRootDownTime < 0 || session.rootDownTime != movedRootDownTime
                || rootDownTime != movedRootDownTime || activeImageDragStartedFromPreview
                || windowPolicy.windowType != OverlayWindowPolicy.portal().windowType) return;
        CapturedContent payload = session.payload;
        if (payload.isImage() && payload.imageOrigin != CapturedContent.ImageOrigin.NODE_THUMBNAIL
                && payload.imageOrigin != CapturedContent.ImageOrigin.PORTAL_MEDIA
                && payload.imageOrigin != CapturedContent.ImageOrigin.REFERENCED_MEDIA) return;
        int trigger = isCircleStyle() ? circleTriggerPx() : Math.max(dp(settings.edgeTriggerDp), dp(MENU_TRIGGER_DP));
        island = StashIslandOverlay.show(context, windowManager, overlayParams(0, 0, "DragShare stash island"),
                configuredSimpleMenuPosition, trigger);
    }

    private void handlePointerOnMain(float x, float y) {
        if (!active || !Float.isFinite(x) || !Float.isFinite(y)) {
            return;
        }
        try {
            lastX = x;
            lastY = y;
            islandHover = island != null && island.update(x, y);
            updatePreviewPosition(x, y);
            if (islandHover) {
                stopEdgeScroll();
                selectedTarget = null;
                updateCirclePendingEdge(CircleMenuGeometry.EDGE_NONE);
                if (isCircleStyle()) hideCircleMenu();
                else hideLinearMenu();
                if (glowView != null) glowView.setPullProgress(0f, 0.5f);
                return;
            }
            updatePortalPullEffect(x, y);
            updateGestureMenuPosition(x, y);
            if (isCircleStyle()) {
                updateCirclePointer(x, y);
                if (menuShown) {
                    updateSelectedTarget(x, y);
                }
                return;
            }
            boolean menuOpenedNow = false;
            if (!menuShown && shouldShowSimpleMenu(x, y)) {
                showMenuOnMain();
                menuOpenedNow = menuShown;
            }
            if (menuShown) {
                if (settings.closeMenuWhenPointerLeaves
                        && !menuOpenedNow
                        && !isPointerWithinSimpleMenuZone(x, y)) {
                    hideLinearMenu();
                    return;
                }
                updateSelectedTarget(x, y);
                boolean pointerInScrollableMenu = isPointerInsideSimpleMenu(x, y);
                int nextDirection = 0;
                if (pointerInScrollableMenu) {
                    int edgeAxisSize = edgeScrollAxisSize();
                    int edgeWidth = edgeScrollWidthPx();
                    nextDirection = GestureMath.edgeScrollDirection(
                            isVerticalSimpleMenu() ? y - menuTop : x - menuLeft,
                            edgeAxisSize,
                            edgeWidth);
                }
                if (nextDirection != edgeDirection) {
                    edgeDirection = nextDirection;
                    edgeScrollRemainderPx = 0f;
                    log("edge scroll direction=" + nextDirection);
                    if (nextDirection == 0) {
                        stopEdgeScroll();
                    } else {
                        lastEdgeScrollUptime = 0L;
                        mainHandler.removeCallbacks(edgeScrollRunnable);
                        mainHandler.post(edgeScrollRunnable);
                    }
                }
            }
        } catch (RuntimeException error) {
            failOverlay("分享菜单显示失败", error);
        }
    }

    private void updateCirclePointer(float x, float y) {
        if (circleMenuView == null) {
            return;
        }
        int trigger = circleTriggerPx();
        int wantedEdge = circleEdgeForPosition();
        float distance = distanceFromMenuEdge(x, y);
        int nextEdge = distance <= trigger ? wantedEdge : CircleMenuGeometry.EDGE_NONE;
        float progress = GestureMath.clamp01(1f - distance
                / Math.max(trigger, dp(CIRCLE_EDGE_SOFT_DISTANCE_DP)));
        if (menuShown) {
            circleMenuView.updatePointer(x, y);
            if (settings.closeMenuWhenPointerLeaves
                    && !circleMenuView.containsExpandedRegion(x, y)) {
                hideCircleMenu();
                circleMenuView.setEdgeProgress(nextEdge, progress, x, y);
                updateCirclePendingEdge(nextEdge);
                return;
            }
        } else {
            circleMenuView.setEdgeProgress(nextEdge, progress, x, y);
            updateCirclePendingEdge(nextEdge);
            return;
        }

        int nextScrollDirection = circleMenuView.scrollDirectionForPointer(x, y);
        if (nextScrollDirection != circleScrollDirection) {
            circleScrollDirection = nextScrollDirection;
            mainHandler.removeCallbacks(edgeScrollRunnable);
            if (nextScrollDirection != 0) {
                mainHandler.post(edgeScrollRunnable);
            }
        }
        // The reference side menu keeps the edge and vertical anchor captured
        // at expansion time. Pointer movement only changes hover/drop state.
    }

    private void updateCirclePendingEdge(int nextEdge) {
        if (nextEdge == circlePendingEdge) {
            return;
        }
        mainHandler.removeCallbacks(circleExpandRunnable);
        circlePendingEdge = nextEdge;
        if (nextEdge != CircleMenuGeometry.EDGE_NONE) {
            mainHandler.postDelayed(circleExpandRunnable, CIRCLE_EDGE_OPEN_DELAY_MS);
        }
    }

    private int circleTriggerPx() {
        int maxTrigger = Math.max(1, Math.min(screenWidth, screenHeight) / 2);
        return Math.min(
                maxTrigger,
                Math.max(dp(CIRCLE_EDGE_TRIGGER_DP), dp(settings.edgeTriggerDp)));
    }

    private int circleEdgeForPosition() {
        switch (simpleMenuPosition) {
            case DragShareSettings.SIMPLE_MENU_POSITION_TOP: return CircleMenuGeometry.EDGE_TOP;
            case DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM: return CircleMenuGeometry.EDGE_BOTTOM;
            case DragShareSettings.SIMPLE_MENU_POSITION_LEFT: return CircleMenuGeometry.EDGE_LEFT;
            default: return CircleMenuGeometry.EDGE_RIGHT;
        }
    }

    private float distanceFromMenuEdge(float x, float y) {
        switch (simpleMenuPosition) {
            case DragShareSettings.SIMPLE_MENU_POSITION_TOP: return Math.max(0f, y - topInset);
            case DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM: return Math.max(0f, screenHeight - bottomInset - y);
            case DragShareSettings.SIMPLE_MENU_POSITION_LEFT: return Math.max(0f, x);
            default: return Math.max(0f, screenWidth - x);
        }
    }

    private float glowPointerFraction(float x, float y) {
        if (menuShown) {
            return 0.5f;
        }
        return isVerticalSimpleMenu() ? y / Math.max(1f, screenHeight) : x / Math.max(1f, screenWidth);
    }



    private boolean isVerticalSimpleMenu() {
        return (simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_LEFT
                || simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_RIGHT);
    }

    private int edgeScrollAxisSize() {
        return isVerticalSimpleMenu() ? menuHeight : menuWidth;
    }

    private int edgeScrollWidthPx() {
        int edgeAxisSize = edgeScrollAxisSize();
        int maxEdgeWidth = Math.max(1, (edgeAxisSize - 1) / 2);
        return Math.min(dp(settings.edgeTriggerDp), maxEdgeWidth);
    }

    private float edgeScrollSpeedMultiplier() {
        boolean vertical = isVerticalSimpleMenu();
        return GestureMath.edgeScrollSpeedMultiplier(
                vertical ? lastY - menuTop : lastX - menuLeft,
                edgeScrollAxisSize(),
                edgeScrollWidthPx(),
                dp(EDGE_SCROLL_FULL_SPEED_INSET_DP));
    }

    private boolean shouldShowSimpleMenu(float x, float y) {
        int trigger = Math.max(dp(settings.edgeTriggerDp), dp(MENU_TRIGGER_DP));
        return distanceFromMenuEdge(x, y) <= trigger;
    }

    private boolean isPointerInsideSimpleMenu(float x, float y) {
        return menuShown
                && x >= menuLeft
                && x < menuLeft + menuWidth
                && y >= menuTop
                && y < menuTop + menuHeight;
    }

    private boolean isPointerWithinSimpleMenuZone(float x, float y) {
        return isPointerInsideSimpleMenu(x, y) || shouldShowSimpleMenu(x, y);
    }

    private void hideLinearMenu() {
        if (!menuShown || isCircleStyle()) {
            return;
        }
        stopEdgeScroll();
        menuShown = false;
        if (isModernStyle() && modernMenuView != null) {
            ModernMenuOverlayView menuToDispose = modernMenuView;
            scheduleModernMenuDispose(menuToDispose, modernMenuWindow);
        } else if (menuView != null) {
            fadeOutLinearMenu(menuView);
        }
        selectedTarget = null;
        if (modernMenuView != null) {
            modernMenuView.setSelectedTarget(null);
        }
        if (glowView != null && isPortalStyle()) {
            glowView.collapseMenu();
            updatePortalPullEffect(lastX, lastY);
        }
        updatePreviewPosition(lastX, lastY);
    }

    private void hideCircleMenu() {
        if (!menuShown || !isCircleStyle() || circleMenuView == null) {
            return;
        }
        stopEdgeScroll();
        mainHandler.removeCallbacks(circleExpandRunnable);
        circleMenuView.collapse();
        menuShown = false;
        selectedTarget = null;
        circleEdge = CircleMenuGeometry.EDGE_NONE;
        circlePendingEdge = CircleMenuGeometry.EDGE_NONE;
        updatePreviewPosition(lastX, lastY);
    }



    private void updateGestureMenuPosition(float x, float y) {
        final int edge;
        if (configuredSimpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_NEAR_HAND) {
            edge = GestureMath.nearHandMenuPosition(menuDragOriginX, x, dp(12), simpleMenuPosition);
        } else if (GestureMath.followsDragEdge(configuredSimpleMenuPosition)) {
            int trigger = isCircleStyle() ? circleTriggerPx()
                    : Math.max(dp(settings.edgeTriggerDp), dp(MENU_TRIGGER_DP));
            edge = GestureMath.nearestMenuEdge(x, y, screenWidth, topInset,
                    screenHeight - bottomInset, trigger, simpleMenuPosition);
        } else {
            return;
        }
        if (edge < 0 || edge == simpleMenuPosition) return;
        if (isCircleStyle()) hideCircleMenu();
        repositionMenu(edge);
    }

    private void repositionMenu(int nextPosition) {
        if (nextPosition == simpleMenuPosition) {
            return;
        }
        if (!targetsLoaded) {
            simpleMenuPosition = nextPosition;
            updateMenuGeometry();
            return;
        }
        if (isCircleStyle()) {
            simpleMenuPosition = nextPosition;
            updateCirclePointer(lastX, lastY);
            return;
        }
        boolean wasShown = menuShown;
        View previousMenuView = menuView;
        if (wasShown) {
            hideLinearMenu();
        }
        if (isModernStyle()) {
            // The old exit callback belongs to these references. Replacing them would
            // cancel that callback and strand its window and blur listener.
            cancelModernMenuDispose();
            removeOverlayView(previousMenuView, modernMenuView, modernMenuWindow);
        } else {
            // Leaving an edge may already have started its exit animation. Release
            // that window before replacing the reference, including while hidden.
            cancelLinearMenuFadeOut();
            removeLinearMenuImmediately(previousMenuView);
        }
        menuView = null;
        modernMenuView = null;
        modernMenuWindow = null;
        menuParams = null;
        menuScroll = null;
        menuVerticalScroll = null;
        menuRow = null;
        simpleMenuPosition = nextPosition;
        refreshDisplayGeometry();
        createMenu();
        if (wasShown) {
            showMenuOnMain();
        }
        updatePreviewPosition(lastX, lastY);
    }







    private long circleScrollIntervalMs() {
        float speed = Math.max(1f, settings.scrollSpeedDpPerSecond);
        return Math.max(120L, Math.min(420L, Math.round(300f * 560f / speed)));
    }

    private void showMenuOnMain() {
        if (menuShown) {
            return;
        }
        if (!targetsLoaded) {
            return;
        }
        if (isCircleStyle()) {
            if (circleMenuView == null || circlePendingEdge == CircleMenuGeometry.EDGE_NONE) {
                return;
            }
            menuShown = true;
            traceDiagnostic("MMGG_MENU_SHOW", "own_menu_only", null);

            circleEdge = circlePendingEdge;
            circleScrollDirection = 0;
            circleMenuView.expand(
                    circleEdge,
                    screenWidth / 2f,
                    (topInset + screenHeight - bottomInset) / 2f);
            updatePreviewPosition(lastX, lastY);
            startCirclePreviewAnimation();
            log("circle menu shown edge=" + circleEdge
                    + " pointer=" + Math.round(lastX) + "," + Math.round(lastY));
            mainHandler.post(() -> updateSelectedTarget(lastX, lastY));
            return;
        }
        if (isModernStyle()) {
            cancelModernMenuDispose();
            // A menu that completed its exit animation is removed to guarantee that the
            // blurred overlay cannot remain on screen. Recreate it when the same drag re-enters
            // the trigger zone, preserving the public "leave and return" behavior.
            if (menuView == null || modernMenuView == null) {
                createMenu();
            }
        }
        if (menuView == null) {
            return;
        }

        if (!isModernStyle() && menuView.isAttachedToWindow()) {
            cancelLinearMenuFadeOut(menuView);
            menuView.animate().cancel();
            menuShown = true;
            traceDiagnostic("MMGG_MENU_SHOW", "own_menu_only", null);
            menuView.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .translationY(0f)
                    .setDuration(LINEAR_MENU_EXIT_DURATION_MS)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
            updatePreviewPosition(lastX, lastY);
            if (isPortalStyle() && glowView != null) {
                glowView.setPullProgress(1f, glowPointerFraction(lastX, lastY));
                glowView.expandMenu();
            }
            log("linear menu restored pointerY=" + Math.round(lastY)
                    + " menuTop=" + menuTop);
            menuView.post(() -> updateSelectedTarget(lastX, lastY));
            return;
        }
        if (isModernStyle() && modernMenuView != null
                && modernMenuWindow.isShowing()) {
            menuShown = true;
            traceDiagnostic("MMGG_MENU_SHOW", "own_menu_only", null);
            modernMenuWindow.showAnimated();
            updatePreviewPosition(lastX, lastY);
            log("modern menu shown pointerY=" + Math.round(lastY) + " menuTop=" + menuTop);
            menuView.post(() -> updateSelectedTarget(lastX, lastY));
            return;
        }
        if (isModernStyle()) {
            modernMenuWindow.showAnimated();
        } else {
            windowManager.addView(menuView, menuParams);
        }
        menuShown = true;
        traceDiagnostic("MMGG_MENU_SHOW", "own_menu_only", null);
        updatePreviewPosition(lastX, lastY);
        log("menu shown style=" + settings.uiStyle + " anchoredAtCenter=true"
                + " effectivePosition=" + simpleMenuPosition + " bounds=" + menuLeft + "," + menuTop
                + "," + menuWidth + "," + menuHeight + " pointer=" + Math.round(lastX) + "," + Math.round(lastY));
        if (isPortalStyle()) {
            if (glowView != null) {
                glowView.setPullProgress(1f, glowPointerFraction(lastX, lastY));
                glowView.expandMenu();
            }
            if (!portalGlowExpandedLogged) {
                portalGlowExpandedLogged = true;
                log("portal glow expanded with share tray");
            }
            startPortalMenuEnterAnimation();
        } else {
            menuView.setAlpha(0f);
            menuView.setTranslationX(isVerticalSimpleMenu()
                    ? (simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_LEFT
                    ? -dp(12) : dp(12))
                    : 0f);
            menuView.setTranslationY(!isVerticalSimpleMenu()
                    ? (simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_TOP
                    ? -dp(12) : dp(12))
                    : 0f);
            menuView.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .translationY(0f)
                    .setDuration(120L)
                    .start();
        }
        menuView.post(() -> updateSelectedTarget(lastX, lastY));

    }



    private void startPortalMenuEnterAnimation() {
        menuView.setAlpha(1f);
        menuView.setTranslationX(0f);
        menuView.setTranslationY(0f);
        OvershootInterpolator springLike = new OvershootInterpolator(0.78f);
        for (int index = 0; index < menuItems.size(); index++) {
            View item = menuItems.get(index);
            item.animate().cancel();
            item.setAlpha(0f);
            boolean vertical = isVerticalSimpleMenu();
            float offset = dp(48) * (simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_LEFT
                    || simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_TOP ? -1 : 1);
            item.setTranslationX(vertical ? offset : 0f);
            item.setTranslationY(vertical ? 0f : offset);
            item.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .translationY(0f)
                    .setStartDelay(Math.min(180L, index * 22L))
                    .setDuration(430L)
                    .setInterpolator(springLike)
                    .start();
        }
    }

    private void startCirclePreviewAnimation() {
        if (previewView == null) {
            return;
        }
        previewView.animate().cancel();
        previewView.animate()
                .alpha(0.92f)
                .scaleX(0.88f)
                .scaleY(0.88f)
                .setDuration(500L)
                .start();
    }

    private void updateSelectedTarget(float x, float y) {
        if (islandHover) return;
        if (isCircleStyle()) {
            ShareTarget hit = circleMenuView == null ? null : circleMenuView.hitTest(x, y);
            selectedTarget = hit;
            if (circleMenuView != null) {
                circleMenuView.setSelectedTarget(hit);
            }
            return;
        }
        if (isModernStyle()) {
            ShareTarget hit = menuShown && isPointerInsideSimpleMenu(x, y)
                    && modernMenuView != null
                    ? modernMenuView.hitTest(x, y)
                    : null;
            selectedTarget = hit;
            if (modernMenuView != null) {
                modernMenuView.setSelectedTarget(hit);
            }
            return;
        }
        ShareTarget hit = null;
        if (menuShown && isPointerInsideSimpleMenu(x, y)) {
            for (int i = 0; i < menuItems.size(); i++) {
                View item = menuItems.get(i);
                int[] location = new int[2];
                item.getLocationOnScreen(location);
                boolean inside;
                if (isPortalStyle() && item.getWidth() > 0 && item.getHeight() > 0) {
                    float centerX = location[0] + item.getWidth() / 2f;
                    float centerY = location[1] + item.getHeight() / 2f;
                    float scale = GestureMath.portalItemScale(
                            x, centerX, item.getWidth());
                    inside = Math.abs(x - centerX) <= item.getWidth() * scale / 2f
                            && Math.abs(y - centerY) <= item.getHeight() * scale / 2f;
                } else {
                    inside = x >= location[0] && x < location[0] + item.getWidth()
                            && y >= location[1] && y < location[1] + item.getHeight();
                }
                if (inside) {
                    Object tag = item.getTag();
                    if (tag instanceof ShareTarget) {
                        hit = (ShareTarget) tag;
                    }
                    break;
                }
            }
        }
        boolean selectionChanged = hit != selectedTarget;
        selectedTarget = hit;
        if (isPortalStyle()) {
            boolean pointerInMenu = menuShown && isPointerInsideSimpleMenu(x, y);
            for (View item : menuItems) {
                int[] location = new int[2];
                item.getLocationOnScreen(location);
                float scale = pointerInMenu && item.getWidth() > 0
                        ? GestureMath.portalItemScale(
                                x,
                                location[0] + item.getWidth() / 2f,
                                item.getWidth())
                        : 1f;
                item.setScaleX(scale);
                item.setScaleY(scale);
                if (selectionChanged) {
                    item.setBackground(itemBackground(
                            (ShareTarget) item.getTag(),
                            item.getTag() == selectedTarget));
                }
            }
            return;
        }
        if (!selectionChanged) {
            return;
        }
        for (View item : menuItems) {
            boolean selected = item.getTag() == selectedTarget;
            item.setBackground(itemBackground((ShareTarget) item.getTag(), selected));
            item.animate().scaleX(selected ? 1.04f : 1f)
                    .scaleY(selected ? 1.04f : 1f).setDuration(80L).start();
        }
    }

    private void finishGestureOnMain(boolean allowShare) {
        finishGestureOnMain(allowShare, null, "legacy_finish");
    }

    private void finishGestureOnMain(boolean allowShare, Runnable afterDeactivate) {
        finishGestureOnMain(allowShare, afterDeactivate, "finish_request");
    }

    private void finishGestureOnMain(boolean allowShare, Runnable afterDeactivate, String reason) {
        finishGestureOnMain(allowShare, afterDeactivate, reason, false);
    }

    private void finishGestureOnMain(boolean allowShare, Runnable afterDeactivate, String reason, boolean islandDrop) {
        if (!active) {
            traceDiagnostic("TERMINAL_WITHOUT_DRAG", reason, null);
            if (afterDeactivate != null) afterDeactivate.run();
            return;
        }
        Session finished = session;
        ShareTarget target = islandDrop ? ShareTargetRepository.stashTarget(context) : selectedTarget;
        if (islandHover && !islandDrop) target = null;
        if (allowShare && !islandDrop && !islandHover && menuShown) {
            updateSelectedTarget(lastX, lastY);
            target = selectedTarget;
        }

        if (settings.blockBackgroundScroll && !backgroundBlockAttempted) {
            log("background scroll lock skipped because root input was not active");
        }
        active = false;
        cancelPreviewLayout();
        traceDiagnostic("DRAG_STOP", reason, allowShare ? "FINISHED" : "CANCELLED");
        cancelStaleInputWatchdog();
        stopEdgeScroll();
        backgroundTouchBlocker.stop();
        if (afterDeactivate != null) {
            afterDeactivate.run();
        }

        // HyperOS can silently reject an AccessibilityService activity start after its last
        // accessibility overlay has been removed. Keep the passive overlay attached through
        // the user-selected launch, then clean it up in the same main-thread turn.
        boolean restorePendingImage = activeImageDragStartedFromPreview
                && finished != null && finished.payload.isImage()
                && (!allowShare || target == null);
        activeImageDragStartedFromPreview = false;
        if (allowShare && target != null && finished != null) {
            OperationTrace.event(finished.operationId, "target", "selected");
            if (!finished.payload.isImage() || finished.stagedUri != null) {
                launchShare(finished, target);
            } else {
                finished.pendingTarget = target;
                if (finished.stagingFailed) launchPendingShare(finished);
                else showToast("正在准备图片");
            }
        } else if (!restorePendingImage && finished != null && finished.pendingTarget == null) {
            OperationTrace.event(finished.operationId, "target", allowShare ? "rejected" : "cancelled");
            finished.discard();
        }
        if (restorePendingImage) {
            finished.discard();
            removeGestureViews();
            showPendingImagePreview(finished.payload, lastX, lastY, settings,
                    finished.rootDownTime);
        } else {
            removeGestureViews(true, allowShare && target != null);
        }
    }

    private void cancelGestureOnMain() {
        cancelGestureOnMain("cancel_request");
    }

    private void cancelGestureOnMain(String reason) {
        if (!active) {
            return;
        }
        Session cancelled = session;
        boolean restorePendingImage = activeImageDragStartedFromPreview
                && cancelled != null && cancelled.payload.isImage();
        activeImageDragStartedFromPreview = false;
        active = false;
        cancelPreviewLayout();
        traceDiagnostic("DRAG_STOP", reason, "CANCELLED");
        if (session != null) OperationTrace.event(session.operationId, "gesture", "cancelled");
        cancelStaleInputWatchdog();
        stopEdgeScroll();
        backgroundTouchBlocker.stop();
        if (cancelled != null && cancelled.pendingTarget == null) {
            cancelled.discard();
        }
        if (restorePendingImage) {
            removeGestureViews();
            showPendingImagePreview(cancelled.payload, lastX, lastY, settings,
                    cancelled.rootDownTime);
        } else {
            removeGestureViews(true);
        }
    }

    private void failOverlay(String message, RuntimeException error) {
        log(message, error);
        traceAccessibility("overlay failed=" + error.getClass().getSimpleName() + ":" + error.getMessage());
        pendingPortalHostFloatWindowSuppression = false;
        if (active) cancelGestureOnMain("overlay_failure_" + error.getClass().getSimpleName());
        else {
            if (session != null && session.pendingTarget == null) session.discard();
            removeGestureViews();
        }
        showToast(message + "，已取消本次拖拽；详情见诊断日志", Toast.LENGTH_LONG);
    }

    private void refreshStaleInputWatchdog() {
        cancelStaleInputWatchdog();
        Session observedSession = session;
        if (!active || observedSession == null || destroyed) return;
        Runnable watchdog = new Runnable() {
            @Override
            public void run() {
                if (staleInputWatchdog != this) return;
                staleInputWatchdog = null;
                if (!active || destroyed || session != observedSession) return;
                log("gesture cancelled after root input became stale");
                cancelGestureOnMain("stale_input_watchdog_30000ms");
            }
        };
        staleInputWatchdog = watchdog;
        mainHandler.postDelayed(watchdog, STALE_INPUT_TIMEOUT_MS);
    }

    private void cancelStaleInputWatchdog() {
        Runnable watchdog = staleInputWatchdog;
        staleInputWatchdog = null;
        if (watchdog != null) mainHandler.removeCallbacks(watchdog);
    }

    private void launchPendingShare(Session pendingSession) {
        ShareTarget target = pendingSession.pendingTarget;
        if (target == null) return;
        pendingSession.pendingTarget = null;
        if (pendingSession.stagedUri != null || (target.isSaveToLocal() && !pendingSession.payload.hasSourceFile())) {
            launchShare(pendingSession, target);
        } else {
            pendingSession.cancelled = true;
            showToast("图片准备失败，请重新拖拽");
        }
    }

    private void launchShare(Session shareSession, ShareTarget target) {
        actions.execute(
                shareSession.payload,
                target,
                shareSession.stagedUri,
                lastX,
                lastY,
                shareSession.operationId);
        shareSession.cancelled = true;
    }

    private void updatePreviewPosition(float x, float y) {
        updatePreviewPosition(x, y, true);
    }

    private void updatePreviewPosition(float x, float y, boolean attached) {
        if (previewParams == null || previewView == null) {
            return;
        }
        if (isCircleStyle() && menuShown && circleMenuView != null) {
            Rect avoid = circleMenuView.getAvoidRect();
            int margin = dp(12);
            int left = GestureMath.previewLeft(x, previewWidth, screenWidth, dp(8));
            int top = GestureMath.previewTop(
                    y,
                    previewHeight,
                    dp(20),
                    topInset + dp(8),
                    screenHeight - bottomInset - previewHeight - dp(8));
            switch (circleEdge) {
                case CircleMenuGeometry.EDGE_LEFT:
                    left = avoid.right + margin;
                    break;
                case CircleMenuGeometry.EDGE_RIGHT:
                    left = avoid.left - previewWidth - margin;
                    break;
                case CircleMenuGeometry.EDGE_TOP:
                    top = avoid.bottom + margin;
                    break;
                case CircleMenuGeometry.EDGE_BOTTOM:
                    top = avoid.top - previewHeight - margin;
                    break;
                default:
                    break;
            }
            int nextX = GestureMath.clamp(
                    left,
                    dp(8),
                    Math.max(dp(8), screenWidth - previewWidth - dp(8)));
            int nextY = GestureMath.clamp(
                    top,
                    topInset + dp(8),
                    Math.max(topInset + dp(8),
                            screenHeight - bottomInset - previewHeight - dp(8)));
            placePreview(nextX, nextY, attached);
            return;
        }
        int margin = dp(settings.simpleMenuEdgeDistanceDp);
        int minLeft = dp(8);
        int maxLeft = Math.max(minLeft, screenWidth - previewWidth - dp(8));
        int minTop = topInset + dp(8);
        int maxTop = Math.max(minTop, screenHeight - bottomInset - previewHeight - dp(8));
        if (menuShown) {
            if (isVerticalSimpleMenu()) {
                if (simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_LEFT) {
                    minLeft = Math.min(maxLeft, menuLeft + menuWidth + margin);
                } else if (simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_RIGHT) {
                    maxLeft = Math.max(minLeft, menuLeft - previewWidth - margin);
                }
            } else if (simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_TOP) {
                minTop = Math.min(maxTop, menuTop + menuHeight + margin);
            } else {
                maxTop = Math.max(minTop, menuTop - previewHeight - margin);
            }
        }
        int nextX = GestureMath.clamp(
                Math.round(x - previewWidth / 2f), minLeft, maxLeft);
        int nextY = GestureMath.clamp(
                Math.round(y - previewHeight - dp(20)), minTop, maxTop);
        placePreview(nextX, nextY, attached);
    }

    private void placePreview(int nextX, int nextY, boolean attached) {
        if (islandHover) nextY = Math.max(nextY, island.bottom() + dp(8));
        if (GestureMath.samePosition(previewParams.x, previewParams.y, nextX, nextY)) return;
        previewParams.x = nextX;
        previewParams.y = nextY;
        if (attached && !previewLayoutScheduled) {
            previewLayoutScheduled = true;
            Choreographer.getInstance().postFrameCallback(previewLayoutFrame);
        }
    }

    private void cancelPreviewLayout() {
        if (!previewLayoutScheduled) return;
        Choreographer.getInstance().removeFrameCallback(previewLayoutFrame);
        previewLayoutScheduled = false;
    }

    private void applyPreviewLayout() {
        previewLayoutScheduled = false;
        if (!active || destroyed || previewView == null) return;
        try {
            updateOverlayLayout(previewView, modernPreviewWindow, previewParams);
        } catch (RuntimeException error) {
            failOverlay("拖拽预览移动失败", error);
        }
    }

    private void updateOverlayLayout(
            View view,
            ModernOverlayWindow modernWindow,
            WindowManager.LayoutParams params) {
        if (view == null || params == null) {
            return;
        }
        if (modernWindow != null) modernWindow.updateLayout();
        else windowManager.updateViewLayout(view, params);
    }

    private void updatePortalPullEffect(float x, float y) {
        if (glowView == null || !isPortalStyle()) {
            return;
        }
        float progress = menuShown
                ? 1f
                : GestureMath.clamp01(1f - distanceFromMenuEdge(x, y) / dp(180));
        if (progress > 0.02f && !portalGlowStartedLogged) {
            portalGlowStartedLogged = true;
            log("portal glow progress started");
        }
        glowView.setPullProgress(progress, glowPointerFraction(x, y));
    }

    private void refreshDisplayGeometry() {
        WindowMetrics metrics = windowManager.getCurrentWindowMetrics();
        screenWidth = metrics.getBounds().width();
        screenHeight = metrics.getBounds().height();
        Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        topInset = insets.top;
        bottomInset = insets.bottom;
        updateMenuGeometry();
    }

    private void updateMenuGeometry() {

        if (isCircleStyle()) {
            menuWidth = screenWidth;
            menuHeight = dp(CircleMenuOverlayView.CONTAINER_SIZE_DP);
            menuLeft = 0;
            menuTop = Math.max(topInset, screenHeight - bottomInset - menuHeight);
            menuTriggerTop = menuTop;
            return;
        }
        int menuMargin = dp(settings.simpleMenuEdgeDistanceDp);
        int[] bounds = LinearMenuGeometry.bounds(simpleMenuPosition, screenWidth, screenHeight,
                topInset, bottomInset, menuMargin, shareTargets.size(),
                context.getResources().getDisplayMetrics().density);
        menuLeft = bounds[0];
        menuTop = bounds[1];
        menuWidth = bounds[2];
        menuHeight = bounds[3];
        menuTriggerTop = screenHeight - bottomInset - menuMargin - dp(MENU_TRIGGER_DP);
        if (glowView != null) {
            int inset = simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_TOP ? topInset
                    : simpleMenuPosition == DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM ? bottomInset : 0;
            glowView.setEdge(simpleMenuPosition, inset);
        }
    }

    private WindowManager.LayoutParams overlayParams(int width, int height, String title) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.type = windowPolicy.windowType;
        params.format = PixelFormat.TRANSLUCENT;
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        params.gravity = Gravity.TOP | Gravity.START;
        params.width = width;
        params.height = height;
        params.x = 0;
        params.y = 0;
        params.setTitle(title);
        params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return params;
    }

    private void removeGestureViews() {
        removeGestureViews(false);
    }

    private void removeGestureViews(boolean animatePreviewExit) {
        removeGestureViews(animatePreviewExit, true);
    }

    private void removeGestureViews(boolean animatePreviewExit, boolean acceptedTarget) {
        if (island != null) {
            island.close();
            island = null;
        }
        islandHover = false;
        traceDiagnostic("WINDOW_CLEANUP", animatePreviewExit ? "preview_exit_animation" : "remove_views",
                active ? "DRAGGING" : "CLEANUP");
        cancelStaleInputWatchdog();
        cancelPreviewLayout();
        cancelTargetQuery();
        cancelPreviewTargetLoad();
        cancelModernMenuDispose();
        cancelLinearMenuFadeOut();
        if (!animatePreviewExit) {
            removePendingPreviewExitImmediately();
        }
        if (previewView != null && !animatePreviewExit) {
            previewView.animate().cancel();
        }
        if (menuView != null) {
            menuView.animate().cancel();
        }
        for (View item : menuItems) {
            item.animate().cancel();
        }
        if (animatePreviewExit && previewView != null) {
            startPreviewExit(previewView, modernPreviewView, modernPreviewWindow, acceptedTarget);
        } else {
            removeOverlayView(previewView, modernPreviewView, modernPreviewWindow);
        }
        removeOverlayView(menuView, modernMenuView, modernMenuWindow);
        if (glowView != null) {
            glowView.stop();
            try {
                windowManager.removeViewImmediate(glowView);
            } catch (Throwable error) {
                // Already removed or never attached.
                log("overlay cleanup failed layer=glow", error);
            }
        }
        mainHandler.removeCallbacks(circleExpandRunnable);
        if (circleMenuView != null) {
            circleMenuView.collapse();
            try {
                windowManager.removeViewImmediate(circleMenuView);
            } catch (Throwable error) {
                // Already removed or never attached.
                log("overlay cleanup failed layer=circle_menu", error);
            }
        }
        previewView = null;
        modernPreviewView = null;
        modernPreviewWindow = null;
        previewParams = null;
        glowView = null;
        glowParams = null;
        menuView = null;
        modernMenuView = null;
        modernMenuWindow = null;
        modernMenuDisposeRunnable = null;
        fadingLinearMenuView = null;
        modernPreviewEnterStarted = false;
        menuParams = null;
        menuScroll = null;
        menuVerticalScroll = null;
        menuRow = null;
        circleMenuView = null;
        circleMenuParams = null;
        menuItems.clear();
        selectedTarget = null;
        menuShown = false;
        edgeDirection = 0;
        edgeScrollRemainderPx = 0f;
        circleEdge = CircleMenuGeometry.EDGE_NONE;
        circlePendingEdge = CircleMenuGeometry.EDGE_NONE;
        circleScrollDirection = 0;
        menuLeft = 0;
        menuWidth = 0;
    }

    private void removeOverlayView(
            View view,
            ModernOverlayComposeView modernOverlay,
            ModernOverlayWindow modernWindow) {
        if (modernWindow != null) {
            try {
                modernWindow.dispose();
            } catch (RuntimeException error) {
                log("overlay cleanup failed layer=modern_window", error);
            }
            return;
        }
        if (view != null) {
            try {
                windowManager.removeViewImmediate(view);
            } catch (Throwable error) {
                // Already removed or never attached.
                log("overlay cleanup failed layer=view", error);
            }
        }
        if (modernOverlay != null) {
            try {
                modernOverlay.disposeOverlay();
            } catch (RuntimeException error) {
                log("overlay cleanup failed layer=compose_view", error);
            }
        }
    }

    private void startPreviewExit(
            View previewToFade,
            ModernPreviewOverlayView modernPreviewToFade,
            ModernOverlayWindow modernWindowToFade) {
        startPreviewExit(previewToFade, modernPreviewToFade, modernWindowToFade, true);
    }

    private void startPreviewExit(
            View previewToFade,
            ModernPreviewOverlayView modernPreviewToFade,
            ModernOverlayWindow modernWindowToFade,
            boolean acceptedTarget) {
        removePendingPreviewExitImmediately();
        final int generation = ++previewExitGeneration;
        final DragShareLifecycle.PreviewExitToken exitToken = lifecycle.beginPreviewExit();
        exitingPreviewView = previewToFade;
        exitingModernPreviewView = modernPreviewToFade;
        exitingModernPreviewWindow = modernWindowToFade;

        if (modernWindowToFade != null) {
            modernWindowToFade.hideAnimated(
                    acceptedTarget ? MODERN_OVERLAY_EXIT_DURATION_MS : 190L,
                    acceptedTarget ? 0.96f : 0.985f,
                    () -> finishPreviewExit(
                             exitToken,
                            previewToFade,
                            modernPreviewToFade,
                            modernWindowToFade));
            return;
        }
        if (modernPreviewToFade != null) {
            modernPreviewToFade.hideAnimated(acceptedTarget);
            mainHandler.postDelayed(
                    () -> finishPreviewExit(
                             exitToken,
                            previewToFade,
                            modernPreviewToFade,
                            null),
                    acceptedTarget ? MODERN_OVERLAY_EXIT_DURATION_MS : 190L);
            return;
        }

        previewToFade.animate().cancel();
        previewToFade.animate()
                .alpha(0f)
                .scaleX(Math.max(0f, previewToFade.getScaleX() * (acceptedTarget ? 0.96f : 0.985f)))
                .scaleY(Math.max(0f, previewToFade.getScaleY() * (acceptedTarget ? 0.96f : 0.985f)))
                .setDuration(acceptedTarget ? PREVIEW_EXIT_DURATION_MS : 190L)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .withEndAction(() -> finishPreviewExit(
                         exitToken,
                        previewToFade,
                        null,
                        null))
                .start();
    }

    private void finishPreviewExit(
            DragShareLifecycle.PreviewExitToken exitToken,
            View previewToRemove,
            ModernPreviewOverlayView modernPreviewToRemove,
            ModernOverlayWindow modernWindowToRemove) {
        if (!lifecycle.isCurrent(exitToken)
                || exitingPreviewView != previewToRemove
                || exitingModernPreviewView != modernPreviewToRemove
                || exitingModernPreviewWindow != modernWindowToRemove) {
            return;
        }
        exitingPreviewView = null;
        exitingModernPreviewView = null;
        exitingModernPreviewWindow = null;
        removeOverlayView(previewToRemove, modernPreviewToRemove, modernWindowToRemove);
    }

    // Kept for existing lifecycle probes that inspect the controller's legacy generation.
    private void finishPreviewExit(
            int generation,
            View previewToRemove,
            ModernPreviewOverlayView modernPreviewToRemove,
            ModernOverlayWindow modernWindowToRemove) {
        if (generation != previewExitGeneration
                || exitingPreviewView != previewToRemove
                || exitingModernPreviewView != modernPreviewToRemove
                || exitingModernPreviewWindow != modernWindowToRemove) {
            return;
        }
        exitingPreviewView = null;
        exitingModernPreviewView = null;
        exitingModernPreviewWindow = null;
        lifecycle.cancelPreviewExit();
        removeOverlayView(previewToRemove, modernPreviewToRemove, modernWindowToRemove);
    }

    private boolean isPreviewExitPending() {
        return exitingPreviewView != null;
    }

    private void removePendingPreviewExitImmediately() {
        previewExitGeneration++;
        lifecycle.cancelPreviewExit();
        View previewToRemove = exitingPreviewView;
        ModernPreviewOverlayView modernPreviewToRemove = exitingModernPreviewView;
        ModernOverlayWindow modernWindowToRemove = exitingModernPreviewWindow;
        exitingPreviewView = null;
        exitingModernPreviewView = null;
        exitingModernPreviewWindow = null;
        if (previewToRemove != null) {
            previewToRemove.animate().cancel();
        }
        removeOverlayView(previewToRemove, modernPreviewToRemove, modernWindowToRemove);
    }

    private void scheduleModernMenuDispose(
            ModernMenuOverlayView menuToDispose,
            ModernOverlayWindow windowToDispose) {
        cancelModernMenuDispose();
        Runnable disposeRunnable = () -> {
            if (menuShown || modernMenuView != menuToDispose) {
                return;
            }
            if (windowToDispose != null) {
                windowToDispose.dispose();
            } else {
                try {
                    windowManager.removeViewImmediate(menuToDispose);
                } catch (Throwable ignored) {
                    // The overlay can already be gone while the host tears down its window.
                }
                menuToDispose.disposeOverlay();
            }
            if (menuView == menuToDispose) {
                menuView = null;
                modernMenuView = null;
                modernMenuWindow = null;
                menuParams = null;
            }
        };
        modernMenuDisposeRunnable = disposeRunnable;
        if (windowToDispose != null) {
            windowToDispose.hideAnimated(
                    MODERN_OVERLAY_EXIT_DURATION_MS,
                    () -> {
                        if (modernMenuDisposeRunnable == disposeRunnable) {
                            disposeRunnable.run();
                        }
                    });
        } else {
            menuToDispose.hideAnimated();
            mainHandler.postDelayed(disposeRunnable, MODERN_OVERLAY_EXIT_DURATION_MS);
        }
    }

    private void cancelModernMenuDispose() {
        if (modernMenuDisposeRunnable != null) {
            mainHandler.removeCallbacks(modernMenuDisposeRunnable);
            modernMenuDisposeRunnable = null;
        }
    }

    private void fadeOutLinearMenu(View menuToFade) {
        if (menuToFade == null) {
            return;
        }
        cancelLinearMenuFadeOut();
        final int generation = ++linearMenuFadeGeneration;
        fadingLinearMenuView = menuToFade;
        menuToFade.animate().cancel();
        menuToFade.animate()
                .alpha(0f)
                .setDuration(LINEAR_MENU_EXIT_DURATION_MS)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .withEndAction(() -> {
                    if (generation != linearMenuFadeGeneration
                            || fadingLinearMenuView != menuToFade) {
                        return;
                    }
                    fadingLinearMenuView = null;
                    if (menuView == menuToFade && menuShown) {
                        return;
                    }
                    removeLinearMenuImmediately(menuToFade);
                })
                .start();
    }

    private void cancelLinearMenuFadeOut(View menuToRestore) {
        if (fadingLinearMenuView == menuToRestore) {
            cancelLinearMenuFadeOut();
        }
    }

    private void cancelLinearMenuFadeOut() {
        linearMenuFadeGeneration++;
        View fading = fadingLinearMenuView;
        fadingLinearMenuView = null;
        if (fading != null) {
            fading.animate().cancel();
        }
    }

    private void removeLinearMenuImmediately(View menuToRemove) {
        if (menuToRemove == null) {
            return;
        }
        menuToRemove.animate().cancel();
        try {
            windowManager.removeViewImmediate(menuToRemove);
        } catch (Throwable ignored) {
            // The overlay may already have been removed by the host.
        }
    }

    private void stopEdgeScroll() {
        edgeDirection = 0;
        circleScrollDirection = 0;
        lastEdgeScrollUptime = 0L;
        edgeScrollRemainderPx = 0f;
        mainHandler.removeCallbacks(edgeScrollRunnable);
    }

    private boolean isPortalStyle() {
        return settings != null && settings.uiStyle == DragShareSettings.STYLE_PORTAL;
    }

    private boolean isCircleStyle() {
        return settings != null && settings.uiStyle == DragShareSettings.STYLE_CIRCLE;
    }

    private boolean isModernStyle() {
        return settings != null && settings.uiStyle == DragShareSettings.STYLE_MODERN;
    }

    private void startBackgroundBlockerIfEnabled() {
        if (!settings.blockBackgroundScroll || backgroundBlockAttempted) {
            return;
        }
        backgroundBlockAttempted = true;
        traceDiagnostic("BACKGROUND_BLOCK_REQUEST", "existing_block_background_scroll_enabled", null);
        if (!backgroundTouchBlocker.start()) {
            log("background scroll lock unavailable; continuing without it");
        }
    }

    private GradientDrawable itemBackground(ShareTarget target, boolean selected) {
        if (!selected) {
            return roundDrawable(Color.TRANSPARENT, isPortalStyle() ? 28 : 8);
        }
        GradientDrawable drawable = roundDrawable(
                palette.selectedItemBackground,
                isPortalStyle() ? 28 : 8);
        if (isPortalStyle()) {
            drawable.setStroke(dp(1), palette.selectedItemBorder);
        }
        return drawable;
    }

    private Drawable iconForTarget(ShareTarget target) {
        return ShareTargetRepository.iconForDisplay(target);
    }

    private static int applyAbsoluteOpacity(int color, int percent) {
        int alpha = Math.round(255f * (Math.max(0, Math.min(100, percent)) / 100f));
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    static float simpleMenuBackgroundOpacityFraction(int percent) {
        return Math.max(0, Math.min(100, percent)) / 100f;
    }

    private GradientDrawable roundDrawable(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()));
    }

    private float dpFloat(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics());
    }

    private void showToast(String message) {
        dragShareToast.show(message);
    }

    private void showToast(String message, int duration) {
        dragShareToast.show(message, duration);
    }

    private void runOnMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            mainHandler.post(runnable);
        }
    }

    private static void log(String message) {
        DragShareLog.i(TAG, message);
    }

    private static long elapsedFromPressDown(long downTime) {
        return downTime < 0L
                ? -1L : Math.max(0L, SystemClock.uptimeMillis() - downTime);
    }

    private static void log(String message, Throwable error) {
        DragShareLog.w(TAG, message, error);
    }

    private void traceAccessibility(String message) {
        if ("accessibility".equals(windowPolicy.sourceName)) {
            AccessibilityTrace.record(context, message);
        }
    }

    private static final class Session {
        CapturedContent payload;
        final long rootDownTime;
        final String operationId;
        final DragShareLifecycle.SessionToken lifecycleToken;
        Uri stagedUri;
        Future<?> stagingTask;
        boolean stagingFailed;
        ShareTarget pendingTarget;
        boolean cancelled;
        int stagingGeneration;

        void discard() {
            cancelled = true;
            // Leave an active provider transfer intact; its late result is ignored.
            if (stagingTask != null) stagingTask.cancel(false);
        }

        Session(
                CapturedContent payload,
                long rootDownTime,
                String operationId,
                DragShareLifecycle.SessionToken lifecycleToken) {
            this.payload = payload;
            this.rootDownTime = rootDownTime;
            this.operationId = operationId;
            this.lifecycleToken = lifecycleToken;
        }

        Session(CapturedContent payload, long rootDownTime, String operationId) {
            this(payload, rootDownTime, operationId, null);
        }
    }

    private static final class OverlayColors {
        final int previewBackground;
        final int menuBackground;
        final int primaryText;
        final int secondaryText;
        final int selectedItemBackground;
        final int selectedItemBorder;
        final int accent;

        private OverlayColors(
                int previewBackground,
                int menuBackground,
                int primaryText,
                int secondaryText,
                int selectedItemBackground,
                int selectedItemBorder,
                int accent) {
            this.previewBackground = previewBackground;
            this.menuBackground = menuBackground;
            this.primaryText = primaryText;
            this.secondaryText = secondaryText;
            this.selectedItemBackground = selectedItemBackground;
            this.selectedItemBorder = selectedItemBorder;
            this.accent = accent;
        }

        static OverlayColors light() {
            return from(false);
        }

        static OverlayColors from(boolean dark) {
            int[] colors = OverlayThemeColors.colors(dark);
            return new OverlayColors(colors[0], colors[0], colors[1], colors[2], colors[4], colors[5], colors[3]);
        }
    }
}
