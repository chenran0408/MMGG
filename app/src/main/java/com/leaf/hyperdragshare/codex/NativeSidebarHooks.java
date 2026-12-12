package com.leaf.hyperdragshare.codex;

import android.content.ContentProviderClient;
import android.content.ClipData;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Binder;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceControlViewHost;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.leaf.hyperdragshare.compat.xposed.XC_MethodHook;
import com.leaf.hyperdragshare.compat.xposed.XposedHelpers;
import com.leaf.hyperdragshare.compat.xposed.XposedBridge;

/** Extends SecurityCenter's sidebar only when its expected host interface is present. */
final class NativeSidebarHooks {
    private static final String TAG = "DragShare/Sidebar";
    private static final Map<Object, Panel> panels = new IdentityHashMap<>();
    private static final Map<Object, View[]> watched = new IdentityHashMap<>();
    private static final Map<View, android.view.ViewTreeObserver.OnGlobalLayoutListener> listeners = new IdentityHashMap<>();
    private static final java.util.Set<Object> unavailable = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Binder reporter = new Binder();
    private static int[] lastRegions = new int[0];
    private static boolean extensionFailed;
    private static final ExecutorService ipc = Executors.newSingleThreadExecutor(r -> new Thread(r, "sidebar-stash"));

    static void install(ClassLoader loader, long hostVersion) {
        install(loader, true, hostVersion);
    }

    static void observeRegions(ClassLoader loader, long hostVersion) {
        install(loader, false, hostVersion);
    }

    private static void install(ClassLoader loader, boolean stashEnabled, long hostVersion) {
        var hooks = new java.util.ArrayList<XC_MethodHook.Unhook>();
        try {
            SidebarHostContract host = SidebarHostContract.resolve(loader);
            // Native layout and animation must reserve the same space before either measures the dock.
            if (stashEnabled) hooks.add(XposedBridge.hookMethod(host.measure(), new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || extensionFailed || !unavailable.isEmpty() || watched.isEmpty()) return;
                    Context context = watched.values().iterator().next()[0].getContext();
                    int header = Math.round(48 * context.getResources().getDisplayMetrics().density);
                    param.setResult((int) param.getResult() + header);
                }
            }));
            var observe = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    Object owner = param.thisObject;
                    try {
                        View cover = (View) XposedHelpers.callMethod(owner, "w");
                        View body = (View) XposedHelpers.callMethod(owner, "B");
                        if (cover == null || body == null) return;
                        watched.put(owner, new View[]{cover, body});
                        for (View view : new View[]{cover, body}) {
                            android.view.ViewTreeObserver observer = view.getViewTreeObserver();
                            android.view.ViewTreeObserver.OnGlobalLayoutListener previous = listeners.remove(view);
                            if (previous != null && observer.isAlive()) observer.removeOnGlobalLayoutListener(previous);
                            android.view.ViewTreeObserver.OnGlobalLayoutListener listener = () -> reportRegions(cover.getContext());
                            listeners.put(view, listener);
                            observer.addOnGlobalLayoutListener(listener);
                        }
                    } catch (RuntimeException error) {
                        DragShareLog.w(TAG, "Cannot observe native sidebar handle", error);
                    }
                }
            };
            for (var constructor : host.wrapper().getDeclaredConstructors()) {
                hooks.add(XposedBridge.hookMethod(constructor, observe));
            }
            hooks.add(XposedBridge.hookMethod(host.destroy(), new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    for (Panel panel : panels.values()) panel.dispose();
                    panels.clear();
                    listeners.forEach((view, listener) -> {
                        if (view.getViewTreeObserver().isAlive()) view.getViewTreeObserver().removeOnGlobalLayoutListener(listener);
                    });
                    listeners.clear(); watched.clear(); unavailable.clear();
                    reportRegions((Context) param.thisObject);
                }
            }));
            hooks.add(XposedBridge.hookMethod(host.open(), new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    if (!(boolean) param.args[0]) {
                        Panel panel = panels.remove(param.thisObject);
                        if (panel != null) panel.dispose();
                        unavailable.remove(param.thisObject);
                        View view = (View) XposedHelpers.callMethod(param.thisObject, "B");
                        if (view != null) view.post(() -> reportRegions(view.getContext()));
                        return;
                    }
                    Object owner = param.thisObject;
                    View view = (View) XposedHelpers.callMethod(owner, "C");
                    if (view == null) return;
                    if (!stashEnabled) {
                        view.post(() -> reportRegions(view.getContext()));
                        return;
                    }
                    // The open callback is already on the sidebar UI thread. Attach before its next
                    // frame when the native container is ready; only queue when it is not attached yet.
                    if (view.isAttachedToWindow()) attach(owner);
                    else view.post(() -> attach(owner));
                }
            }));
            if (stashEnabled) hooks.add(XposedBridge.hookMethod(host.search(), new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    Object owner = XposedHelpers.callMethod(param.thisObject, "getSidebarWrapper");
                    Panel panel = panels.get(owner);
                    if (panel != null && !panel.switching) {
                        try { panel.nativeSearchChanged(); }
                        catch (RuntimeException error) { extensionFailed = true; panel.fail(error); }
                    }
                }
            }));
            DragShareLog.i(TAG, "sidebar interface matched version=" + hostVersion + " build=" + BuildConfig.VERSION_CODE);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            hooks.forEach(XC_MethodHook.Unhook::unhook);
            DragShareLog.w(TAG, "Sidebar interface unavailable version=" + hostVersion, error);
        }
    }

    private static void reportRegions(Context context) {
        java.util.ArrayList<Integer> coordinates = new java.util.ArrayList<>();
        java.util.Set<View> candidates = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        // sidebar.p.B is the full window container. Only w() is the real edge handle.
        for (View[] views : watched.values()) candidates.add(views[0]);
        for (Panel panel : panels.values()) {
            candidates.add(panel.dock);
            View nativeApps = (View) XposedHelpers.callMethod(panel.turbo, "getAppsLayout");
            if (nativeApps != null) candidates.add(nativeApps);
            View active = panel.activeRegion();
            if (active != null) candidates.add(active);
        }
        for (View view : candidates) {
            Rect local = new Rect();
            if (view.isEnabled() && view.isShown() && view.isAttachedToWindow() && view.getLocalVisibleRect(local) && !local.isEmpty()) {
                // Hyper's raw input coordinates are display/screen coordinates, not root-view coordinates.
                int[] screen = new int[2]; view.getLocationOnScreen(screen);
                coordinates.add(screen[0] + local.left); coordinates.add(screen[1] + local.top);
                coordinates.add(screen[0] + local.right); coordinates.add(screen[1] + local.bottom);
            }
        }
        int[] regions = coordinates.stream().mapToInt(Integer::intValue).toArray();
        if (java.util.Arrays.equals(regions, lastRegions)) return;
        lastRegions = regions;
        ipc.execute(() -> {
            Bundle input = new Bundle(); input.putBinder("owner", reporter); input.putIntArray("regions", regions);
            try { context.getContentResolver().call(ImageStagingClient.BASE_URI, NativeSidebarState.REPORT, null, input); }
            catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
                DragShareLog.w(TAG, "Cannot publish sidebar input ownership", error);
            }
        });
    }

    private static void attach(Object owner) {
        if (extensionFailed || panels.containsKey(owner) || unavailable.contains(owner)) return;
        long started = SystemClock.elapsedRealtime();
        try {
            if (!(boolean) XposedHelpers.callMethod(owner, "H")) return;
            RelativeLayout turbo = (RelativeLayout) XposedHelpers.callMethod(owner, "C");
            if (!(boolean) XposedHelpers.callMethod(turbo, "F")) return;
            Panel panel = new Panel(owner, turbo);
            panels.put(owner, panel);
            panel.attach();
            DragShareLog.i(TAG, "native sidebar attached scene=" + panel.scene
                    + " elapsed_ms=" + (SystemClock.elapsedRealtime() - started));
        } catch (RuntimeException error) {
            unavailable.add(owner);
            Panel panel = panels.remove(owner);
            if (panel != null) panel.dispose();
            DragShareLog.w(TAG, "Unable to attach sidebar rail; native behavior restored", error);
        }
    }

    private enum Section { APPS, SEARCH, STASH, TOOLS }

    private static final class Panel implements View.OnAttachStateChangeListener {
        final Object owner;
        final RelativeLayout turbo;
        final Context context;
        final View dock;
        final View dockApps;
        final FrameLayout.LayoutParams dockAppsLayoutParams;
        final View apps;
        final View tools;
        final int scene;
        final boolean left;
        final LinearLayout rail;
        final FrameLayout pane;
        final Map<View, Integer> hidden = new IdentityHashMap<>();
        ImageButton stashButton;
        Section selected;
        boolean switching, disposed;
        int generation;
        final int railHeight;
        ISidebarContent content;
        IBinder.DeathRecipient contentDeath;
        SurfaceView surface;
        ISidebarDragCallback dragCallback;
        StashDragShadowBuilder dragShadow;
        String dragOperation = "-";
        View dragWindowRoot;
        boolean dragWindowWasNotTouchable;
        final ISidebarHost host = new ISidebarHost.Stub() {
            @Override public void requestClose() {
                turbo.post(() -> {
                    if (!disposed) {
                        try { XposedHelpers.callMethod(XposedHelpers.callMethod(owner, "o"), "O0", false); }
                        catch (RuntimeException error) { fail(error); }
                    }
                });
            }

            @Override public void startDrag(ClipData clip, int flags, ISidebarDragCallback callback) {
                enforceModuleCaller();
                if (callback == null) return;
                turbo.post(() -> startEmbeddedDrag(clip, flags, null, 0, 0, 0, 0, 0, 0, false, callback));
            }

            @Override public void startDragWithShadow(ClipData clip, int flags, byte[] shadowPng,
                    int bitmapWidthPx, int bitmapHeightPx, int shadowWidthPx, int shadowHeightPx,
                    int scaledHotspotX, int scaledHotspotY, ISidebarDragCallback callback) {
                enforceModuleCaller();
                if (callback == null) return;
                turbo.post(() -> startEmbeddedDrag(clip, flags, shadowPng, bitmapWidthPx, bitmapHeightPx,
                        shadowWidthPx, shadowHeightPx, scaledHotspotX, scaledHotspotY, true, callback));
            }
        };

        Panel(Object owner, RelativeLayout turbo) {
            this.owner = owner; this.turbo = turbo; context = turbo.getContext();
            dock = (View) XposedHelpers.callMethod(turbo, "getDockLayout");
            apps = (View) XposedHelpers.callMethod(turbo, "getAppsLayout");
            if (!(dock instanceof FrameLayout) || dock.getParent() != turbo)
                throw new IllegalStateException("Native dock is not ready");
            dockApps = findDockApps((FrameLayout) dock);
            if (dockApps == null || !(dockApps.getLayoutParams() instanceof FrameLayout.LayoutParams))
                throw new IllegalStateException("Native dock app strip is not ready");
            dockAppsLayoutParams = new FrameLayout.LayoutParams((FrameLayout.LayoutParams) dockApps.getLayoutParams());
            tools = (View) XposedHelpers.callMethod(turbo, "getBoxView");
            scene = (int) XposedHelpers.callMethod(XposedHelpers.getObjectField(turbo, "j"), "c");
            if (scene != 1 && scene != 3 && scene != 4 && scene != 5)
                throw new IllegalStateException("Unverified sidebar scene " + scene);
            left = (boolean) XposedHelpers.callMethod(turbo, "G");
            railHeight = dp(48);
            rail = new LinearLayout(context); rail.setOrientation(LinearLayout.VERTICAL);
            rail.setGravity(Gravity.CENTER); rail.setElevation(0);
            pane = new FrameLayout(context);
            pane.setBackground(background(color(android.R.attr.colorBackground), 20));
        }

        void attach() {
            applyDockLayout();
            addButton(Section.STASH, "中转站");
            XposedHelpers.callMethod(dock, "J");
            turbo.addOnAttachStateChangeListener(this);
            selected = nativeSearchOpen() ? Section.SEARCH : scene == 4 ? Section.APPS : Section.TOOLS;
            apply();
            DragShareLog.i(TAG, "native stash entry attached scene=" + scene + " build=" + BuildConfig.VERSION_CODE);
        }

        void addButton(Section section, String label) {
            stashButton = new ImageButton(context);
            stashButton.setImageDrawable(new RailIcon(dp(28)));
            stashButton.setScaleType(ImageView.ScaleType.CENTER);
            stashButton.setPadding(0, 0, 0, 0);
            stashButton.setContentDescription(label);
            stashButton.setTooltipText(label);
            stashButton.setOnClickListener(v -> select(section));
            rail.addView(stashButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }

        void select(Section section) {
            if (disposed || switching || dragCallback != null || XposedHelpers.getBooleanField(turbo, "s")) return;
            if (section == selected) section = scene == 4 ? Section.APPS : Section.TOOLS;
            try {
                releaseContent(); restoreVisibility();
                selected = section;
                boolean shouldSearch = section == Section.SEARCH;
                if (nativeSearchOpen() != shouldSearch) {
                    switching = true;
                    XposedHelpers.callMethod(turbo, "e0");
                    awaitNativeTransition(SystemClock.uptimeMillis() + 2000);
                } else apply();
            } catch (RuntimeException error) { fail(error); }
        }

        void nativeSearchChanged() {
            releaseContent(); restoreVisibility();
            selected = nativeSearchOpen() ? Section.SEARCH : scene == 4 ? Section.APPS : Section.TOOLS;
            switching = true;
            awaitNativeTransition(SystemClock.uptimeMillis() + 2000);
        }

        void awaitNativeTransition(long deadline) {
            turbo.postDelayed(() -> {
                if (disposed) return;
                if (XposedHelpers.getBooleanField(turbo, "s")) {
                    if (SystemClock.uptimeMillis() < deadline) awaitNativeTransition(deadline);
                    else fail(new IllegalStateException("Native app search transition did not finish"));
                } else {
                    switching = false;
                    try { apply(); } catch (RuntimeException error) { fail(error); }
                }
            }, 50);
        }

        boolean nativeSearchOpen() { return (boolean) XposedHelpers.callMethod(turbo, "D"); }

        void apply() {
            if (disposed) return;
            restoreVisibility();
            if (selected != Section.TOOLS && tools != null) hide(tools);
            // Keep the original app strip and its launch/edit/drag handlers in the native hierarchy.
            if (selected == Section.STASH || selected == Section.TOOLS && tools == null) {
                android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
                RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
                        Math.min(dp(200), Math.max(1, (int) (metrics.widthPixels * 0.4f))),
                        Math.min(dp(320), Math.max(1, (int) (metrics.heightPixels * 0.4f))));
                params.addRule(left ? RelativeLayout.RIGHT_OF : RelativeLayout.LEFT_OF, dock.getId());
                if (left) params.leftMargin = dp(8); else params.rightMargin = dp(8);
                if (pane.getParent() == null) turbo.addView(pane, params);
                if (selected == Section.STASH) openStash();
                else message("当前应用没有原生场景工具");
            } else if (pane.getParent() == turbo) turbo.removeView(pane);
            boolean stashActive = selected == Section.STASH;
            GradientDrawable tile = background(SidebarStashIconStyle.surface(stashActive), 12);
            if (stashActive) tile.setStroke(dp(1), color(android.R.attr.colorAccent));
            stashButton.setBackground(new RippleDrawable(ColorStateList.valueOf(SidebarStashIconStyle.RIPPLE_COLOR), tile,
                    background(android.graphics.Color.WHITE, 12)));
            reportRegions(context);
        }

        View activeRegion() {
            if (selected == Section.STASH || selected == Section.TOOLS && tools == null) return pane;
            return switch (selected) {
                case APPS -> dock;
                case SEARCH -> apps;
                case TOOLS -> tools;
                case STASH -> pane;
            };
        }

        void hide(View view) { hidden.putIfAbsent(view, view.getVisibility()); view.setVisibility(View.GONE); }
        void restoreVisibility() { hidden.forEach(View::setVisibility); hidden.clear(); }

        void openStash() {
            if (surface != null) return;
            message("正在连接中转站…");
            int current = ++generation;
            surface = new SurfaceView(context);
            SurfaceView target = surface;
            // Above the native window's background, below other windows and drag shadows.
            surface.setZOrderOnTop(true);
            pane.addView(surface, new FrameLayout.LayoutParams(-1, -1));
            surface.getHolder().addCallback(new SurfaceHolder.Callback() {
                @Override public void surfaceCreated(SurfaceHolder holder) {
                    target.post(() -> connect(target, current));
                }
                @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                    ISidebarContent lease = content;
                    if (current == generation && lease != null && width > 0 && height > 0) ipc.execute(() -> {
                        try { lease.resize(width, height); }
                        catch (RemoteException error) {
                            turbo.post(() -> { if (current == generation && content == lease) fail(error); });
                        }
                    });
                }
                @Override public void surfaceDestroyed(SurfaceHolder holder) {
                    if (current == generation) releaseContent();
                }
            });
        }

        void connect(SurfaceView target, int current) {
            if (disposed || current != generation || !target.isAttachedToWindow()) return;
            Bundle input = new Bundle();
            input.putBinder("host_token", target.getHostToken()); input.putBinder("owner", host.asBinder());
            input.putInt("display_id", target.getDisplay().getDisplayId());
            input.putInt("width", target.getWidth()); input.putInt("height", target.getHeight());
            input.putBoolean(StashSurfaceHost.SIDEBAR_SHADOW_V1_CAPABILITY, true);
            ipc.execute(() -> {
                try (ContentProviderClient provider = context.getContentResolver().acquireUnstableContentProviderClient(ImageStagingClient.BASE_URI)) {
                    if (provider == null) throw new IllegalStateException("Module provider is unavailable");
                    Bundle response = provider.call(StashSurfaceHost.METHOD_OPEN, null, input);
                    if (response == null) throw new IllegalStateException("Module returned no sidebar surface");
                    response.setClassLoader(SurfaceControlViewHost.SurfacePackage.class.getClassLoader());
                    SurfaceControlViewHost.SurfacePackage pack = response.getParcelable("surface", SurfaceControlViewHost.SurfacePackage.class);
                    ISidebarContent lease = ISidebarContent.Stub.asInterface(response.getBinder("content"));
                    if (pack == null || lease == null) throw new IllegalStateException("Module returned an incomplete sidebar surface");
                    turbo.post(() -> mount(target, current, pack, lease));
                } catch (RemoteException | RuntimeException error) { turbo.post(() -> { if (current == generation) fail(error); }); }
            });
        }

        void mount(SurfaceView target, int current, SurfaceControlViewHost.SurfacePackage pack, ISidebarContent lease) {
            boolean transferred = false;
            try {
                if (disposed || current != generation || !target.isAttachedToWindow()) { lease.close(); return; }
                content = lease;
                IBinder.DeathRecipient death = () -> turbo.post(() -> { if (!disposed && content == lease) fail(new IllegalStateException("Module stash process exited")); });
                lease.asBinder().linkToDeath(death, 0);
                contentDeath = death;
                target.setChildSurfacePackage(pack);
                transferred = true;
                // Dragging makes the embedded content transparent. Do not expose an obsolete
                // connection message underneath a successfully mounted surface.
                for (int i = pane.getChildCount() - 1; i >= 0; i--) {
                    if (pane.getChildAt(i) != target) pane.removeViewAt(i);
                }
                DragShareLog.i(TAG, "stash surface mounted scene=" + scene);
            } catch (RemoteException | RuntimeException error) { fail(error); }
            finally { if (!transferred) pack.release(); }
        }

        void releaseContent() {
            ++generation;
            cancelEmbeddedDrag();
            finishEmbeddedDrag(false, false);
            ISidebarContent lease = content; content = null;
            if (lease != null) {
                if (contentDeath != null) lease.asBinder().unlinkToDeath(contentDeath, 0);
                ipc.execute(() -> {
                    try { lease.close(); }
                    catch (RemoteException error) { DragShareLog.w(TAG, "Stash lease already disconnected", error); }
                });
            }
            contentDeath = null; surface = null;
            pane.removeAllViews();
            if (pane.getParent() == turbo) turbo.removeView(pane);
        }

        void cancelEmbeddedDrag() {
            SurfaceView source = surface;
            if (dragCallback == null || source == null) return;
            try { source.cancelDragAndDrop(); }
            catch (RuntimeException error) {
                DragShareLog.w(TAG, "Unable to cancel native sidebar drag during release", error);
            }
        }

        void startEmbeddedDrag(ClipData clip, int flags, byte[] shadowPng,
                int bitmapWidthPx, int bitmapHeightPx, int shadowWidthPx, int shadowHeightPx,
                int scaledHotspotX, int scaledHotspotY, boolean shadowV1, ISidebarDragCallback callback) {
            SurfaceView source = surface;
            String operation = OperationTrace.read(clip);
            String stashSession = clip == null ? null : StashDragContract.session(clip.getDescription());
            int allowedFlags = View.DRAG_FLAG_GLOBAL | View.DRAG_FLAG_GLOBAL_URI_READ;
            if (disposed || selected != Section.STASH || content == null || dragCallback != null
                    || source == null || !source.isAttachedToWindow() || stashSession == null || clip.getItemCount() == 0
                    || (flags & View.DRAG_FLAG_GLOBAL) == 0 || (flags & ~allowedFlags) != 0) {
                DragShareLog.w(TAG, "stash drag rejected disposed=" + disposed
                        + " mounted=" + (content != null) + " active=" + (dragCallback != null)
                        + " attached=" + (source != null && source.isAttachedToWindow())
                        + " flags=" + flags);
                OperationTrace.event(operation, "native_drag_start", "rejected_validation");
                notifyDragStarted(callback, false);
                return;
            }
            StashDragShadowBuilder activeShadow = shadowV1 ? StashDragShadowBuilder.decode(shadowPng,
                    bitmapWidthPx, bitmapHeightPx, shadowWidthPx, shadowHeightPx,
                    scaledHotspotX, scaledHotspotY) : null;
            if (shadowV1 && activeShadow == null) {
                OperationTrace.event(operation, "native_drag_start", "rejected_shadow");
                notifyDragStarted(callback, false);
                return;
            }
            dragCallback = callback;
            dragShadow = activeShadow;
            dragOperation = operation;
            final ISidebarDragCallback session = callback;
            source.setOnDragListener((view, event) -> {
                if (event.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED) {
                    if (dragCallback != session || !StashDragContract.matches(stashSession, event.getClipDescription()))
                        return false;
                    setDragWindowPassThrough(true);
                    return true;
                }
                if (event.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED) {
                    if (dragCallback == session) finishEmbeddedDrag(event.getResult());
                    return true;
                }
                return event.getAction() != android.view.DragEvent.ACTION_DROP;
            });
            boolean started;
            try {
                started = source.startDragAndDrop(clip,
                        activeShadow == null ? new View.DragShadowBuilder(source) : activeShadow, null, flags);
            } catch (RuntimeException error) {
                DragShareLog.w(TAG, "Native sidebar could not start stash drag error=" + error.getClass().getSimpleName());
                started = false;
            }
            OperationTrace.event(operation, "native_drag_start", started ? "started" : "rejected");
            if (!started) {
                DragShareLog.w(TAG, "Native sidebar window declined stash drag startup");
                source.setOnDragListener(null);
                if (dragCallback == session) {
                    dragCallback = null;
                    dragOperation = "-";
                    if (dragShadow == activeShadow) dragShadow = null;
                    if (activeShadow != null) activeShadow.recycle();
                }
                setDragWindowPassThrough(false);
            }
            notifyDragStarted(session, started);
        }

        /** Let the target app under the SecurityCenter sidebar receive the global drop. */
        void setDragWindowPassThrough(boolean active) {
            if (active) {
                if (dragWindowRoot != null) return;
                View root = turbo.getRootView();
                if (root == null || !(root.getLayoutParams() instanceof WindowManager.LayoutParams)) {
                    DragShareLog.w(TAG, "Cannot make sidebar window pass through during stash drag");
                    return;
                }
                WindowManager.LayoutParams params = (WindowManager.LayoutParams) root.getLayoutParams();
                dragWindowRoot = root;
                dragWindowWasNotTouchable = (params.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0;
                params.flags = SidebarDragWindowFlags.allowDropThrough(params.flags);
                try {
                    context.getSystemService(WindowManager.class).updateViewLayout(root, params);
                    DragShareLog.i(TAG, "sidebar window allows drag drop to underlying target");
                } catch (RuntimeException error) {
                    dragWindowRoot = null;
                    DragShareLog.w(TAG, "Unable to pass through sidebar window during stash drag", error);
                }
                return;
            }
            View root = dragWindowRoot;
            dragWindowRoot = null;
            if (root == null || !(root.getLayoutParams() instanceof WindowManager.LayoutParams)) return;
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) root.getLayoutParams();
            params.flags = SidebarDragWindowFlags.restoreTouchability(params.flags, dragWindowWasNotTouchable);
            try {
                context.getSystemService(WindowManager.class).updateViewLayout(root, params);
                DragShareLog.i(TAG, "sidebar window drag pass-through restored");
            } catch (RuntimeException error) {
                DragShareLog.w(TAG, "Unable to restore sidebar window after stash drag", error);
            }
        }

        void notifyDragStarted(ISidebarDragCallback callback, boolean started) {
            try { callback.onStarted(started); }
            catch (RemoteException error) { DragShareLog.w(TAG, "Stash drag requester exited before start result error=" + error.getClass().getSimpleName()); }
        }

        void enforceModuleCaller() {
            final int callingUid = Binder.getCallingUid();
            final int moduleUid;
            try {
                moduleUid = context.getPackageManager()
                        .getApplicationInfo(BuildConfig.APPLICATION_ID, 0).uid;
            } catch (PackageManager.NameNotFoundException error) {
                throw new SecurityException("Sidebar drag module is not installed", error);
            }
            if (callingUid != moduleUid)
                throw new SecurityException("Sidebar drag request came from an untrusted UID");
        }

        void finishEmbeddedDrag(boolean accepted) { finishEmbeddedDrag(accepted, true); }

        void finishEmbeddedDrag(boolean accepted, boolean observedEnd) {
            ISidebarDragCallback callback = dragCallback;
            dragCallback = null;
            String operation = dragOperation;
            dragOperation = "-";
            setDragWindowPassThrough(false);
            SurfaceView source = surface;
            if (source != null) source.setOnDragListener(null);
            StashDragShadowBuilder shadow = dragShadow;
            dragShadow = null;
            if (shadow != null) shadow.recycle();
            if (callback == null) return;
            OperationTrace.event(operation, "native_drag_end", observedEnd
                    ? accepted ? "drop_accepted" : "drop_not_accepted"
                    : "end_not_observed_abort");
            try { callback.onEnded(accepted); }
            catch (RemoteException error) { DragShareLog.w(TAG, "Stash drag requester exited before end result error=" + error.getClass().getSimpleName()); }
        }

        void message(String message) {
            pane.removeAllViews();
            TextView text = new TextView(context); text.setText(message); text.setGravity(Gravity.CENTER);
            text.setTextColor(color(android.R.attr.textColorPrimary));
            pane.addView(text, new FrameLayout.LayoutParams(-1, -1));
        }

        void fail(Exception error) {
            if (disposed) { DragShareLog.w(TAG, "Previous sidebar session failed after closing error=" + error.getClass().getSimpleName()); return; }
            DragShareLog.w(TAG, "Sidebar integration failed; restoring native UI error=" + error.getClass().getSimpleName());
            unavailable.add(owner);
            panels.remove(owner); dispose();
            Toast.makeText(context, "侧边栏中转站暂不可用，可从 MMGG 或中转站磁贴打开", Toast.LENGTH_LONG).show();
        }

        void dispose() {
            if (disposed) return;
            disposed = true; releaseContent(); restoreVisibility();
            turbo.removeOnAttachStateChangeListener(this);
            if (rail.getParent() == dock) ((FrameLayout) dock).removeView(rail);
            dockApps.setLayoutParams(new FrameLayout.LayoutParams(dockAppsLayoutParams));
            XposedHelpers.callMethod(dock, "J");
            reportRegions(context);
        }

        void applyDockLayout() {
            FrameLayout.LayoutParams railParams = rail.getLayoutParams() instanceof FrameLayout.LayoutParams
                    ? (FrameLayout.LayoutParams) rail.getLayoutParams()
                    : new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, railHeight,
                            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            railParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            railParams.height = railHeight;
            rail.setLayoutParams(railParams);
            FrameLayout.LayoutParams appsParams = new FrameLayout.LayoutParams(dockAppsLayoutParams);
            appsParams.topMargin += railHeight;
            dockApps.setLayoutParams(appsParams);
            if (rail.getParent() != dock) ((FrameLayout) dock).addView(rail, railParams);
        }

        private View findDockApps(FrameLayout nativeDock) {
            for (int i = 0; i < nativeDock.getChildCount(); i++) {
                View child = nativeDock.getChildAt(i);
                if ("com.miui.dock.base.FadingEdgeRecyclerView".equals(child.getClass().getName())) return child;
            }
            return null;
        }

        @Override public void onViewAttachedToWindow(View view) {}
        @Override public void onViewDetachedFromWindow(View view) { panels.remove(owner); dispose(); }
        int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
        int color(int attribute) {
            TypedValue value = new TypedValue(); context.getTheme().resolveAttribute(attribute, value, true);
            return value.resourceId != 0 ? context.getColor(value.resourceId) : value.data;
        }
        GradientDrawable background(int color, int radius) {
            GradientDrawable drawable = new GradientDrawable(); drawable.setColor(color); drawable.setCornerRadius(dp(radius)); return drawable;
        }
    }

    /** Small stroke icons use the native theme; no module resource IDs are resolved in the host. */
    private static final class RailIcon extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int size;
        RailIcon(int size) {
            this.size = size;
            paint.setColor(SidebarStashIconStyle.ICON_COLOR);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f); paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void draw(android.graphics.Canvas canvas) {
            canvas.save(); canvas.translate(getBounds().left, getBounds().top);
            canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
            canvas.drawRoundRect(3, 7, 21, 20, 2, 2, paint);
            canvas.drawLine(7, 4, 17, 4, paint); canvas.drawLine(3, 12, 21, 12, paint);
            canvas.drawLine(9, 15, 15, 15, paint);
            canvas.restore();
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
