package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE)
public final class RootLeaseFailureTest {
    @Test public void repeatedConnectionReleaseClosesTheLeaseOnlyOnce() {
        AtomicInteger closes = new AtomicInteger();
        IRootNodeLease lease = new IRootNodeLease.Stub() {
            @Override public Bundle capture(float x, float y, String[] blocked, boolean text, boolean images,
                                            boolean press, boolean early, boolean singleFingerPress, IRootNodeCandidate callback) { return null; }
            @Override public Bundle verifyWindow(String source, int windowId, Bundle bounds) { return null; }
            @Override public Bundle captureOcrRegion(String source, int windowId, Bundle bounds) { return null; }
            @Override public Bundle captureImage(String source, int windowId, Bundle bounds) { return null; }
            @Override public boolean startedMicRecording(String source, long downTime) { return false; }
            @Override public boolean verifySource(String source) { return false; }
            @Override public Bundle insertTextAt(float x, float y, String text) { return null; }
            @Override public boolean isOpen() { return true; }
            @Override public void close() { closes.incrementAndGet(); }
        };
        SharedRootNodeCapture.Connection connection = new SharedRootNodeCapture.Connection(
                RuntimeEnvironment.getApplication(), new Binder(), 10000, lease);

        connection.close();
        connection.close();

        org.junit.Assert.assertEquals(1, closes.get());
    }

    @Test public void connectionRegistersAndUnlinksItsLeaseDeathRecipient() {
        AtomicReference<IBinder.DeathRecipient> linkedRecipient = new AtomicReference<>();
        IBinder binder = (IBinder) Proxy.newProxyInstance(IBinder.class.getClassLoader(),
                new Class<?>[]{IBinder.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "linkToDeath": linkedRecipient.set((IBinder.DeathRecipient) args[0]); return null;
                        case "unlinkToDeath": return linkedRecipient.compareAndSet(
                                (IBinder.DeathRecipient) args[0], null);
                        case "isBinderAlive":
                        case "pingBinder": return linkedRecipient.get() != null;
                        case "toString": return "FakeRootLeaseBinder";
                        default: throw new AssertionError("Unexpected Binder call: " + method.getName());
                    }
                });
        IRootNodeLease lease = (IRootNodeLease) Proxy.newProxyInstance(IRootNodeLease.class.getClassLoader(),
                new Class<?>[]{IRootNodeLease.class}, (proxy, method, args) -> {
                    if ("asBinder".equals(method.getName())) return binder;
                    if ("close".equals(method.getName())) return null;
                    throw new AssertionError("Unexpected lease call: " + method.getName());
                });
        SharedRootNodeCapture.Connection connection = new SharedRootNodeCapture.Connection(
                RuntimeEnvironment.getApplication(), new Binder(), 10000, lease);
        AtomicInteger deaths = new AtomicInteger();
        android.os.IBinder.DeathRecipient recipient = deaths::incrementAndGet;

        assertTrue(connection.linkToDeath(recipient));
        assertTrue(linkedRecipient.get() == recipient);
        linkedRecipient.get().binderDied();
        connection.unlinkFromDeath(recipient);

        org.junit.Assert.assertEquals(1, deaths.get());
        org.junit.Assert.assertTrue(linkedRecipient.get() == null);
    }

    @Test public void policyExclusionSurvivesLeaseWithoutBecomingAnEmptyCapture() throws Exception {
        IRootNodeLease lease = new IRootNodeLease.Stub() {
            @Override public Bundle capture(float x, float y, String[] blocked, boolean text, boolean images,
                                            boolean press, boolean early, boolean singleFingerPress, IRootNodeCandidate callback) {
                Bundle result = new Bundle();
                result.putString(RootNodeCaptureClient.KEY_CAPTURE_REASON, "excluded_app");
                return result;
            }
            @Override public Bundle verifyWindow(String source, int windowId, Bundle requestedBounds) {
                throw new AssertionError("Excluded content must not be converted or verified");
            }
            @Override public Bundle captureOcrRegion(String source, int windowId, Bundle requestedBounds) {
                throw new AssertionError("Excluded content must not be captured");
            }
            @Override public Bundle captureImage(String source, int windowId, Bundle requestedBounds) {
                throw new AssertionError("Excluded content must not be captured");
            }
            @Override public boolean startedMicRecording(String source, long downTime) { return false; }
            @Override public boolean verifySource(String source) { return true; }
            @Override public Bundle insertTextAt(float x, float y, String text) { return null; }
            @Override public boolean isOpen() { return true; }
            @Override public void close() {}
        };
        SharedRootNodeCapture.Connection connection = new SharedRootNodeCapture.Connection(
                RuntimeEnvironment.getApplication(), new Binder(), 10000, lease);
        SharedRootNodeCapture.Connection.PressResult result = connection.capturePress(
                10, 10, Set.of("test.excluded"), true, false, true, true, source -> true,
                owner -> { throw new AssertionError("Excluded content cannot claim a press"); });
        assertTrue(RootNodeCaptureClient.rejectsPress(result.rejectionReason));
        org.junit.Assert.assertNull(result.content);
    }

    @Test public void closedLeaseAndBusyRequestHaveDifferentLifecycles() throws InterruptedException {
        assertFailureKind(new IllegalStateException("process exited"), true);
        assertFailureKind(new IllegalStateException("another request is running"), false);
    }

    @Test public void semanticImageIsAnnouncedBeforeScreenshotButOcrRegionIsNot() throws Exception {
        for (boolean ocr : new boolean[]{false, true}) {
            java.util.concurrent.atomic.AtomicBoolean announced = new java.util.concurrent.atomic.AtomicBoolean();
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(2, 2,
                    android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Rect bounds = new android.graphics.Rect(10, 10, 12, 12);
            IRootNodeLease lease = new IRootNodeLease.Stub() {
                @Override public Bundle capture(float x, float y, String[] blocked, boolean text, boolean images,
                                                boolean press, boolean early, boolean singleFingerPress, IRootNodeCandidate callback) {
                    Bundle node = new Bundle();
                    node.putString("package", "test.reader");
                    node.putBoolean("image", true);
                    node.putBoolean("press_ocr_region", ocr);
                    node.putParcelable("bounds", bounds);
                    return node;
                }
                private Bundle pixels() {
                    org.junit.Assert.assertEquals(!ocr, announced.get());
                    Bundle result = new Bundle();
                    result.putParcelable("bounds", bounds);
                    result.putParcelable("bitmap", bitmap);
                    result.putBoolean("image_cropped", true);
                    return result;
                }
                @Override public Bundle captureImage(String s, int id, Bundle b) { return pixels(); }
                @Override public Bundle captureOcrRegion(String s, int id, Bundle b) { return pixels(); }
                @Override public Bundle verifyWindow(String s, int id, Bundle b) { throw new AssertionError(); }
                @Override public boolean startedMicRecording(String source, long downTime) { return false; }
                @Override public boolean verifySource(String s) { return true; }
                @Override public Bundle insertTextAt(float x, float y, String text) { return null; }
                @Override public boolean isOpen() { return true; }
                @Override public void close() {}
            };
            SharedRootNodeCapture.Connection connection = new SharedRootNodeCapture.Connection(
                    RuntimeEnvironment.getApplication(), new Binder(), 10000, lease);
            try {
                assertTrue(connection.capturePress(10, 10, Set.of(), true, true, true, true,
                        source -> true, owner -> announced.set(true)).content != null);
            } finally { connection.close(); bitmap.recycle(); }
        }
    }

    private void assertFailureKind(RuntimeException failure, boolean fatal) throws InterruptedException {
        IRootNodeLease lease = new IRootNodeLease.Stub() {
            @Override public Bundle capture(float x, float y, String[] blocked, boolean text, boolean images,
                                            boolean press, boolean early, boolean singleFingerPress, IRootNodeCandidate callback) { throw failure; }
            @Override public Bundle verifyWindow(String source, int windowId, Bundle requestedBounds) {
                return requestedBounds;
            }
            @Override public Bundle captureOcrRegion(String source, int windowId, Bundle requestedBounds) {
                return requestedBounds;
            }
            @Override public Bundle captureImage(String source, int windowId, Bundle requestedBounds) {
                return requestedBounds;
            }
            @Override public boolean startedMicRecording(String source, long downTime) { return false; }
            @Override public boolean verifySource(String source) { return true; }
            @Override public Bundle insertTextAt(float x, float y, String text) { throw failure; }
            @Override public boolean isOpen() { return !fatal; }
            @Override public void close() {}
        };
        SharedRootNodeCapture.Connection connection = new SharedRootNodeCapture.Connection(
                RuntimeEnvironment.getApplication(), new Binder(), 10000, lease);
        try {
            connection.capturePress(10, 10, Set.of(), true, false, true, true, source -> true,
                    owner -> { throw new AssertionError("Failed content cannot claim a press"); });
            fail("Expected a failed request");
        } catch (IOException error) {
            if (fatal) assertTrue(error instanceof SharedRootNodeCapture.ConnectionFailedException);
            else assertFalse(error instanceof SharedRootNodeCapture.ConnectionFailedException);
        }
    }
}
