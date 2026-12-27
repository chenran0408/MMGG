package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public final class DragSharePreviewLifecycleTest {
    @Test public void firstAttachUsesFinalBoundsAndMoveBurstsSubmitOnlyLatestFrame() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        WindowManager actual = app.getSystemService(WindowManager.class);
        List<Point> attached = new ArrayList<>();
        List<Point> updates = new ArrayList<>();
        WindowManager tracking = (WindowManager) Proxy.newProxyInstance(
                WindowManager.class.getClassLoader(), new Class<?>[]{WindowManager.class},
                (proxy, method, args) -> {
                    if (args != null && args.length == 2 && args[1] instanceof WindowManager.LayoutParams p
                            && "DragShare preview".contentEquals(p.getTitle())) {
                        if ("addView".equals(method.getName())) attached.add(new Point(p.x, p.y));
                        if ("updateViewLayout".equals(method.getName())) updates.add(new Point(p.x, p.y));
                    }
                    return method.invoke(actual, args);
                });
        Context context = new ContextWrapper(app) {
            @Override public Object getSystemService(String name) {
                return WINDOW_SERVICE.equals(name) ? tracking : super.getSystemService(name);
            }
        };
        DragShareController controller = new DragShareController(context, OverlayWindowPolicy.portal());
        DragShareSettings settings = DragShareSettings.defaults().toBuilder()
                .setUiStyle(DragShareSettings.STYLE_SIMPLE).build();
        boolean previousPaused = ShadowChoreographer.isPaused();
        Duration previousFrameDelay = ShadowChoreographer.getFrameDelay();
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        try {
            controller.acceptPointerEvent(MotionEvent.ACTION_DOWN, 160f, 400f, 100L, "root");
            ShadowLooper.shadowMainLooper().idle();
            controller.showPendingImagePreview(CapturedContent.text("preview", "test.app", null),
                    160f, 400f, settings, 100L, true);
            ShadowLooper.shadowMainLooper().idleFor(16, TimeUnit.MILLISECONDS);
            View held = (View) get(controller, "previewView");
            assertTrue(held.isAttachedToWindow());
            assertEquals(1, attached.size());
            assertTrue(attached.get(0).x > 0 && attached.get(0).y > 0);
            assertTrue(updates.isEmpty());

            // Start moving during entry. Promotion must keep the current visual state.
            held.setAlpha(.65f);
            held.setScaleX(.98f);
            controller.takeoverHoldingImagePreview(170f, 410f, 100L);
            assertSame(held, get(controller, "previewView"));
            assertEquals(.65f, held.getAlpha(), 0f);
            assertEquals(.98f, held.getScaleX(), 0f);
            for (int i = 0; i < 8; i++) {
                controller.acceptPointerEvent(MotionEvent.ACTION_MOVE, 175f + i * 6f, 410f,
                        200L + i, "root");
            }
            ShadowLooper.shadowMainLooper().idle();
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) get(controller, "previewParams");
            Point latest = new Point(params.x, params.y);
            assertTrue(updates.isEmpty());
            ShadowLooper.shadowMainLooper().idleFor(36, TimeUnit.MILLISECONDS);
            assertEquals(List.of(latest), updates);

            // Simulate a frame already dequeued when cancellation deactivates the session.
            android.view.Choreographer.FrameCallback frame =
                    (android.view.Choreographer.FrameCallback) get(controller, "previewLayoutFrame");
            controller.acceptPointerEvent(MotionEvent.ACTION_MOVE, 160f, 400f, 250L, "root");
            controller.acceptPointerEvent(MotionEvent.ACTION_CANCEL, 160f, 400f, 251L, "root",
                    () -> frame.doFrame(0L));
            ShadowLooper.shadowMainLooper().idle();
            assertFalse((Boolean) get(controller, "previewLayoutScheduled"));
            ShadowLooper.shadowMainLooper().idleFor(36, TimeUnit.MILLISECONDS);
            assertEquals("A cancelled session must not submit its pending layout", List.of(latest), updates);
            assertFalse(controller.isActive());
        } finally {
            controller.destroy();
            ShadowLooper.shadowMainLooper().idle();
            ShadowChoreographer.setFrameDelay(previousFrameDelay);
            ShadowChoreographer.setPaused(previousPaused);
        }
    }

    @Test public void heldPreviewOpensFirstTouchedEdgeWithoutAnotherMoveOrDraw() throws Exception {
        for (int edge : new int[]{DragShareSettings.SIMPLE_MENU_POSITION_LEFT,
                DragShareSettings.SIMPLE_MENU_POSITION_RIGHT, DragShareSettings.SIMPLE_MENU_POSITION_TOP}) {
            DragShareController controller = controller();
            try {
                takeOverAtEdge(controller, DragShareSettings.SIMPLE_MENU_POSITION_DRAG_EDGE, edge);
                finishBackgroundQuery(controller);
                ShadowLooper.shadowMainLooper().idle();
                assertEquals(edge, get(controller, "simpleMenuPosition"));
                assertTrue("First edge must open without re-entry: " + edge, (boolean) get(controller, "menuShown"));
                assertTrue(((View) get(controller, "menuView")).isAttachedToWindow());
            } finally {
                controller.destroy();
                ShadowLooper.shadowMainLooper().idle();
            }
        }
    }

    @Test public void originalImageUpgradeKeepsTheActivePreviewWindowAnchor() throws Exception {
        DragShareController controller = controller();
        controller.acceptPointerEvent(MotionEvent.ACTION_DOWN, 160f, 400f, 100L, "root");
        ShadowLooper.shadowMainLooper().idle();
        Bitmap thumbnail = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        Bitmap originalPreview = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        CapturedContent nodeImage = CapturedContent.nodeThumbnailImage(
                thumbnail, "test.app", new android.graphics.Rect(0, 0, 500, 800));
        CapturedContent original = CapturedContent.referencedMediaImage(
                EncodedMedia.decode(new byte[]{
                        0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
                        (byte) 0x80, 0x00, 0x00, 0x00, 0x00, 0x00, (byte) 0xff, (byte) 0xff,
                        (byte) 0xff, 0x21, (byte) 0xf9, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00,
                        0x2c, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x02,
                        0x02, 0x44, 0x01, 0x00, 0x3b,
                }), originalPreview, "test.app", new android.graphics.Rect(0, 0, 500, 800));
        try {
            controller.showPendingImagePreview(nodeImage, 160f, 400f,
                    DragShareSettings.defaults(), 100L, true);
            ShadowLooper.shadowMainLooper().idle();
            controller.takeoverHoldingImagePreview(170f, 410f, 100L);
            ShadowLooper.shadowMainLooper().idle();
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) get(controller, "previewParams");
            int x = params.x;
            int y = params.y;

            assertTrue(controller.replaceActiveImagePayload(original, 100L));
            assertEquals(x, params.x);
            assertEquals(y, params.y);
        } finally {
            controller.destroy();
            ShadowLooper.shadowMainLooper().idle();
            if (!thumbnail.isRecycled()) thumbnail.recycle();
            if (!originalPreview.isRecycled()) originalPreview.recycle();
        }
    }

    @Test public void heldPreviewAtLeftDoesNotOpenFixedRightMenu() throws Exception {
        DragShareController controller = controller();
        try {
            takeOverAtEdge(controller, DragShareSettings.SIMPLE_MENU_POSITION_RIGHT,
                    DragShareSettings.SIMPLE_MENU_POSITION_LEFT);
            finishBackgroundQuery(controller);
            ShadowLooper.shadowMainLooper().idle();
            assertTrue((boolean) get(controller, "targetsLoaded"));
            assertEquals(DragShareSettings.SIMPLE_MENU_POSITION_RIGHT, get(controller, "simpleMenuPosition"));
            assertFalse((boolean) get(controller, "menuShown"));
        } finally {
            controller.destroy();
            ShadowLooper.shadowMainLooper().idle();
        }
    }

    @Test public void twoRootMovesInSameMillisecondStillOpenMenuAtNewPosition() throws Exception {
        DragShareController controller = controller();
        try {
            takeOverAtEdge(controller, DragShareSettings.SIMPLE_MENU_POSITION_LEFT,
                    DragShareSettings.SIMPLE_MENU_POSITION_RIGHT);
            finishBackgroundQuery(controller);
            ShadowLooper.shadowMainLooper().idle();
            assertTrue((boolean) get(controller, "targetsLoaded"));
            assertFalse((boolean) get(controller, "menuShown"));

            float middleX = (int) get(controller, "screenWidth") / 2f;
            float middleY = (int) get(controller, "screenHeight") / 2f;
            long eventTime = 500L;
            controller.acceptPointerEvent(MotionEvent.ACTION_MOVE, middleX, middleY, eventTime, "root");
            ShadowLooper.shadowMainLooper().idle();
            assertFalse((boolean) get(controller, "menuShown"));
            controller.acceptPointerEvent(MotionEvent.ACTION_MOVE, 1f, middleY, eventTime, "root");
            ShadowLooper.shadowMainLooper().idle();

            assertTrue("The last sample crossed the edge", (boolean) get(controller, "menuShown"));
            assertTrue(((View) get(controller, "menuView")).isAttachedToWindow());
        } finally {
            controller.destroy();
            ShadowLooper.shadowMainLooper().idle();
        }
    }

    @Test public void cancelBeforeFirstEdgeQueryReplyDoesNotResurrectMenu() throws Exception {
        DragShareController controller = controller();
        try {
            takeOverAtEdge(controller, DragShareSettings.SIMPLE_MENU_POSITION_DRAG_EDGE,
                    DragShareSettings.SIMPLE_MENU_POSITION_LEFT);
            finishBackgroundQuery(controller);
            controller.cancelActiveSession();
            ShadowLooper.shadowMainLooper().idle();
            assertFalse(controller.isActive());
            assertFalse((boolean) get(controller, "menuShown"));
            assertNull(get(controller, "menuView"));
        } finally {
            controller.destroy();
            ShadowLooper.shadowMainLooper().idle();
        }
    }

    private static void takeOverAtEdge(DragShareController controller, int configuredEdge, int touchedEdge)
            throws Exception {
        long down = 100L;
        controller.acceptPointerEvent(MotionEvent.ACTION_DOWN, 150f, 200f, down, "root");
        ShadowLooper.shadowMainLooper().idle();
        DragShareSettings settings = DragShareSettings.defaults().toBuilder()
                .setSimpleMenuPosition(configuredEdge).build();
        Bitmap bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        CapturedContent image = CapturedContent.stagedMediaImage(bitmap, "test.app", null,
                Uri.parse("content://com.leaf.hyperdragshare.codex.share/image/first-edge"), "image/png");
        controller.showPendingImagePreview(image, 150f, 200f, settings, down, true);
        ShadowLooper.shadowMainLooper().idle();
        View heldPreview = (View) get(controller, "previewView");
        assertTrue(heldPreview.isAttachedToWindow());
        int width = (int) get(controller, "screenWidth");
        int height = (int) get(controller, "screenHeight");
        float x = touchedEdge == DragShareSettings.SIMPLE_MENU_POSITION_LEFT ? 1f
                : touchedEdge == DragShareSettings.SIMPLE_MENU_POSITION_RIGHT ? width - 1f : width / 2f;
        float y = touchedEdge == DragShareSettings.SIMPLE_MENU_POSITION_TOP ? 1f : height / 2f;
        controller.takeoverHoldingImagePreview(x, y, down);
        assertTrue(controller.isActive());
        assertSame(heldPreview, get(controller, "previewView"));
    }

    private static void finishBackgroundQuery(DragShareController controller) throws Exception {
        // Main is paused. The held window has no new draw, and no second pointer event is sent.
        Future<?> query = (Future<?>) task(controller);
        assertNotNull("An attached preview must start querying targets without another draw", query);
        query.get(5, TimeUnit.SECONDS);
    }

    @Test public void missingTerminalInputCancelsStaleSessionAndReleasesItsOwner() throws Exception {
        DragShareController controller = controller();
        Object session = session("stale", 100L);
        set(controller, "active", true);
        set(controller, "session", session);
        invoke(controller, "refreshStaleInputWatchdog", new Class<?>[0]);

        ShadowLooper.shadowMainLooper().idleFor(
                DragShareController.STALE_INPUT_TIMEOUT_MS - 1, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue(controller.isActive());
        ShadowLooper.shadowMainLooper().idleFor(1, java.util.concurrent.TimeUnit.MILLISECONDS);

        assertFalse(controller.isActive());
        assertTrue((boolean) get(session, "cancelled"));
        assertNull(get(controller, "staleInputWatchdog"));
        controller.destroy();
        ShadowLooper.shadowMainLooper().idle();
    }

    @Test public void oldWatchdogCannotCancelReplacementSession() throws Exception {
        DragShareController controller = controller();
        Object first = session("first", 100L);
        Object replacement = session("replacement", 200L);
        set(controller, "active", true);
        set(controller, "session", first);
        invoke(controller, "refreshStaleInputWatchdog", new Class<?>[0]);
        Runnable oldWatchdog = (Runnable) get(controller, "staleInputWatchdog");

        set(controller, "session", replacement);
        invoke(controller, "refreshStaleInputWatchdog", new Class<?>[0]);
        oldWatchdog.run();

        assertTrue(controller.isActive());
        assertFalse((boolean) get(replacement, "cancelled"));
        assertTrue(get(controller, "staleInputWatchdog") != oldWatchdog);
        controller.destroy();
        ShadowLooper.shadowMainLooper().idle();
    }

    @Test public void endingBeforePostedQueryStartCannotStartWorkLater() throws Exception {
        DragShareController controller = controller();
        View preview = new View(RuntimeEnvironment.getApplication());
        Object session = session("first", 100L);
        preparePreview(controller, preview, session);

        Runnable queuedStart = dispatchPreviewDraw(controller);
        set(controller, "active", false);
        invoke(controller, "removeGestureViews", new Class<?>[]{boolean.class}, false);
        queuedStart.run();

        assertNull(task(controller));
        assertNull(get(controller, "targetQueryPreviewView"));
        assertNull(get(controller, "targetQueryStartRunnable"));
        controller.destroy();
        ShadowLooper.shadowMainLooper().idle();
    }

    @Test public void oldPreviewCallbackCannotStartWorkForReplacementSession() throws Exception {
        DragShareController controller = controller();
        View firstPreview = new View(RuntimeEnvironment.getApplication());
        Object firstSession = session("first", 100L);
        preparePreview(controller, firstPreview, firstSession);
        Runnable oldStart = dispatchPreviewDraw(controller);

        View replacementPreview = new View(RuntimeEnvironment.getApplication());
        Object replacementSession = session("replacement", 200L);
        set(controller, "session", replacementSession);
        set(controller, "previewView", replacementPreview);
        set(controller, "targetQueryRequested", false);
        invoke(controller, "loadTargetsAndCreateMenu",
                new Class<?>[]{firstSession.getClass(), CapturedContent.class, float.class, float.class},
                replacementSession, CapturedContent.text("replacement", "test.app", null), 20f, 30f);
        Runnable replacementStart = dispatchPreviewDraw(controller);

        oldStart.run();

        assertNull(task(controller));
        if (replacementStart != null) {
            // The current operation remains owner of its own pending callback.
            assertSame(replacementStart, get(controller, "targetQueryStartRunnable"));
        }
        set(controller, "active", false);
        invoke(controller, "removeGestureViews", new Class<?>[]{boolean.class}, false);
        controller.destroy();
        ShadowLooper.shadowMainLooper().idle();
    }

    private static DragShareController controller() {
        return new DragShareController(RuntimeEnvironment.getApplication(), OverlayWindowPolicy.portal());
    }

    private static Object session(String text, long downTime) throws Exception {
        Class<?> type = Class.forName(DragShareController.class.getName() + "$Session");
        var constructor = type.getDeclaredConstructor(CapturedContent.class, long.class, String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(CapturedContent.text(text, "test.app", null), downTime, OperationTrace.id("press", downTime));
    }

    private static void preparePreview(DragShareController controller, View preview, Object session)
            throws Exception {
        set(controller, "active", true);
        set(controller, "session", session);
        set(controller, "previewView", preview);
        invoke(controller, "loadTargetsAndCreateMenu",
                new Class<?>[]{session.getClass(), CapturedContent.class, float.class, float.class},
                session, CapturedContent.text("private test text", "test.app", null), 10f, 20f);
    }

    private static Runnable dispatchPreviewDraw(DragShareController controller) throws Exception {
        ViewTreeObserver.OnDrawListener listener =
                (ViewTreeObserver.OnDrawListener) get(controller, "targetQueryDrawListener");
        listener.onDraw();
        return (Runnable) get(controller, "targetQueryStartRunnable");
    }

    private static Object task(DragShareController controller) throws Exception {
        Object slot = get(controller, "targetQueryTask");
        return get(slot, "task");
    }

    private static Object get(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static void set(Object object, String name, Object value) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    private static void invoke(Object object, String name, Class<?>[] parameterTypes, Object... args)
            throws Exception {
        Method method = object.getClass().getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        method.invoke(object, args);
    }

    private static void assertSame(Object expected, Object actual) {
        org.junit.Assert.assertSame(expected, actual);
    }
}
