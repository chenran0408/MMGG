package com.leaf.hyperdragshare.codex;

import android.content.Context;
import com.leaf.hyperdragshare.compat.xposed.XC_MethodHook.MethodHookParam;
import org.robolectric.util.ReflectionHelpers;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.IBinder;
import android.os.ResultReceiver;
import org.robolectric.shadows.ShadowLooper;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;
import android.view.WindowMetrics;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import static org.junit.Assert.*;


@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 33, qualifiers = "w400dp-h800dp-mdpi")
public class StashIslandDropTest {
    private DragShareController controller;
    private Object owner;
    private StashIslandOverlay island;
    private LayoutParams params;
    private int removes;
    private long time = 100;
    private WindowMetrics metrics;

    @Before public void start() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        controller = new DragShareController(context, OverlayWindowPolicy.portal());
        WindowManager real = context.getSystemService(WindowManager.class);
        metrics = StashIslandGeometryTest.metrics(400, 800, 24, null);
        WindowManager windows = (WindowManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class[]{WindowManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getCurrentWindowMetrics")) return metrics;
                    if (method.getName().equals("addView") && args[0] instanceof StashIslandOverlay view) {
                        assertNull(island);
                        island = view;
                        island.setOnApplyWindowInsetsListener((v, insets) -> v.onApplyWindowInsets(metrics.getWindowInsets()));
                        params = (LayoutParams) args[1];
                    }
                    if (method.getName().equals("removeViewImmediate") && args[0] == island) removes++;
                    return method.invoke(real, args);
                });
        set("windowManager", windows);
        set("screenWidth", 400);
        set("screenHeight", 800);
        set("settings", DragShareSettings.builder().setBlockBackgroundScroll(false).build());
        send(MotionEvent.ACTION_DOWN, 200, 500);
        owner = session(100);
        set("session", owner);
        set("active", true);
    }

    private Object session(long down) throws Exception {
        var constructor = Class.forName(DragShareController.class.getName() + "$Session")
                .getDeclaredConstructor(CapturedContent.class, long.class, String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(CapturedContent.nodeThumbnailImage(
                Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888), "example.app", new Rect(0, 0, 2, 2)), down, "test");
    }

    @After public void cleanup() { controller.destroy(); }

    private void send(int action, int x, int y) {
        controller.acceptPointerEvent(action, x, y, time++, "root");
        ShadowLooper.shadowMainLooper().idle();
    }

    private void move(int y) {
        send(MotionEvent.ACTION_MOVE, 210, y);
        assertNotNull(island);
        ShadowLooper.shadowMainLooper().idleFor(java.time.Duration.ofMillis(32));
        island.layout(0, 0, params.width, params.height);
        // Robolectric leaves non-activity windows GONE even after layout.
        Object info = org.robolectric.util.ReflectionHelpers.getField(island, "mAttachInfo");
        org.robolectric.util.ReflectionHelpers.setField(info, "mWindowVisibility", android.view.View.VISIBLE);
        send(MotionEvent.ACTION_MOVE, 210, y);
    }

    @Implements(value = StashClient.class, isInAndroidSdk = false)
    public static class DelayedHandoff {
        static ResultReceiver pending;

        @Implementation protected static void islandChanged(Context context, IBinder owner, ResultReceiver ready) {
            pending = ready;
        }
    }

    @Test @Config(shadows = DelayedHandoff.class)
    public void transparentIslandIgnoresCenterAndWarmZoneUntilReady() {
        move(350);
        StashIslandGeometry geometry = ReflectionHelpers.getField(island, "geometry");
        int x = geometry.target.centerX();
        int center = geometry.target.centerY();
        int warm = geometry.target.bottom + 8;
        assertEquals(0f, island.getAlpha(), 0f);
        assertFalse(island.update(x, center));
        assertFalse(island.accepts(x, center));
        assertFalse(island.update(x, warm));
        assertFalse(island.accepts(x, warm));

        DelayedHandoff.pending.send(1, null);
        ShadowLooper.shadowMainLooper().idle();
        assertTrue(island.getAlpha() > 0f);
        assertTrue(island.update(x, warm));
        assertFalse(island.accepts(x, warm));
        assertTrue(island.update(x, center));
        assertTrue(island.accepts(x, center));
    }

    @Test public void moveOutsideUpInsideQueuesExactlyOneImageAfterDeactivation() throws Exception {
        move(350);
        assertEquals(LayoutParams.TYPE_SYSTEM_DIALOG, params.type);
        int flags = LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCHABLE | LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        assertEquals(flags, params.flags & flags);
        assertEquals(LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, params.layoutInDisplayCutoutMode);
        controller.acceptPointerEvent(MotionEvent.ACTION_UP, 210, 74, time++, "root", () -> assertFalse(controller.isActive()));
        ShadowLooper.shadowMainLooper().idle();
        assertTrue(((ShareTarget) get(owner, "pendingTarget")).isStash());
        send(MotionEvent.ACTION_UP, 210, 74);
        assertEquals(1, removes);
    }

    @Test public void movingIntoIslandStopsEdgeScrollAndUpOutsideDoesNotStore() throws Exception {
        set("edgeDirection", 1);
        set("circleScrollDirection", -1);
        set("selectedTarget", ShareTarget.stash(null));
        move(74);
        assertEquals(0, get(controller, "edgeDirection"));
        assertEquals(0, get(controller, "circleScrollDirection"));
        assertNull(get(controller, "selectedTarget"));
        send(MotionEvent.ACTION_UP, 210, 300);
        assertNull(get(owner, "pendingTarget"));
    }

    @Test public void warmUpDoesNotStore() throws Exception {
        move(74);
        send(MotionEvent.ACTION_UP, 210, 100);
        assertNull(get(owner, "pendingTarget"));
    }

    @Test public void cancelDoesNotStore() throws Exception {
        move(74);
        send(MotionEvent.ACTION_CANCEL, 210, 74);
        assertNull(get(owner, "pendingTarget"));
        assertEquals(1, removes);
    }

    @Test public void stationaryUpDoesNotAttach() throws Exception {
        send(MotionEvent.ACTION_UP, 210, 74);
        assertNull(island);
        assertNull(get(owner, "pendingTarget"));
    }

    @Test public void oldQueuedUpCannotFinishReplacement() throws Exception {
        move(74);
        controller.acceptPointerEvent(MotionEvent.ACTION_UP, 210, 74, time++, "root");
        Object replacement = session(200);
        set("session", replacement);
        set("rootDownTime", 200L);
        ShadowLooper.shadowMainLooper().idle();
        assertTrue(controller.isActive());
        assertNull(get(owner, "pendingTarget"));
        assertNull(get(replacement, "pendingTarget"));
    }

    @Test public void hiddenStatusBarRevokesDrop() throws Exception {
        move(74);
        metrics = StashIslandGeometryTest.metrics(400, 800, 0, null);
        island.onDisplayChanged(0);
        assertEquals(1, removes);
        send(MotionEvent.ACTION_UP, 210, 74);
        assertNull(get(owner, "pendingTarget"));
    }

    @Test public void control257CannotSelectIsland() throws Exception {
        move(74);
        controller.finishFromControlEvent();
        ShadowLooper.shadowMainLooper().idle();
        assertNull(get(owner, "pendingTarget"));
    }

    public record Control(String code) {
        public java.util.Map<String, String> getPropertyMap() {
            return java.util.Map.of("observe_control_event", code);
        }
    }

    private final java.util.List<String> replayed = new java.util.ArrayList<>();

    public void hostCallback(Control control) {
        assertFalse(controller.isActive());
        replayed.add(control.code());
    }

    @Test public void portalDefers257AndCancelTaskAndSuppresses258UntilRootRelease() throws Exception {
        move(74);
        RootTouchSource input = new RootTouchSource(RuntimeEnvironment.getApplication(), null, null);
        ReflectionHelpers.setField(input, "ready", true);
        ReflectionHelpers.setStaticField(PortalHooks.class, "controller", controller);
        ReflectionHelpers.setStaticField(PortalHooks.class, "rootTouchSource", input);
        try {
            var callback = PortalHooks.class.getDeclaredMethod("handleCallback", MethodHookParam.class);
            callback.setAccessible(true);
            var defer = PortalHooks.class.getDeclaredMethod("deferHostCallIfRootDragActive", MethodHookParam.class, String.class);
            defer.setAccessible(true);
            for (String code : java.util.List.of("257", "258", "cancelTask")) {
                MethodHookParam param = new MethodHookParam();
                param.thisObject = this;
                param.method = getClass().getMethod("hostCallback", Control.class);
                param.args = new Object[]{new Control(code)};
                if (code.equals("cancelTask")) assertEquals(true, defer.invoke(null, param, code));
                else {
                    callback.invoke(null, param);
                    assertTrue(param.isReturnEarly());
                }
            }
            ShadowLooper.shadowMainLooper().idle();
            assertTrue(controller.isActive());
            assertTrue(replayed.isEmpty());
            assertNull(get(owner, "pendingTarget"));
            controller.acceptPointerEvent(MotionEvent.ACTION_UP, 210, 74, time++, "root",
                    () -> ReflectionHelpers.callStaticMethod(PortalHooks.class, "replayDeferredHostCalls"));
            ShadowLooper.shadowMainLooper().idle();
            assertEquals(java.util.List.of("257", "cancelTask"), replayed);
            assertTrue(((ShareTarget) get(owner, "pendingTarget")).isStash());
        } finally {
            ReflectionHelpers.setStaticField(PortalHooks.class, "controller", null);
            ReflectionHelpers.setStaticField(PortalHooks.class, "rootTouchSource", null);
        }
    }

    @Test public void disabledIslandKeepsOrdinaryDrag() throws Exception {
        set("settings", DragShareSettings.builder().setStashIslandEnabled(false).setBlockBackgroundScroll(false).build());
        send(MotionEvent.ACTION_MOVE, 210, 74);
        assertNull(island);
        assertTrue(controller.isActive());
    }

    private void set(String name, Object value) throws Exception {
        Field field = DragShareController.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(controller, value);
    }

    private static Object get(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }
}
