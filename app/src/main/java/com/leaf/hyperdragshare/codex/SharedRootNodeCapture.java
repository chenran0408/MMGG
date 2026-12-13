package com.leaf.hyperdragshare.codex;

import android.app.KeyguardManager;
import android.content.ContentProviderClient;
import android.content.Context;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/** The module process owns one Root connection. Portal and point capture borrow separate leases. */
final class SharedRootNodeCapture {
    static final String METHOD_OPEN = "open_root_node_lease";
    private static final Set<Lease> leases = new HashSet<>();
    private static final ReentrantLock io = new ReentrantLock();
    // Application context only; the last lease closes and clears this process-owned connection.
    @android.annotation.SuppressLint("StaticFieldLeak")
    private static RootNodeCaptureClient.Session session;

    private SharedRootNodeCapture() {}

    /** Opens the lease through a short-lived unstable Provider handshake. */
    static Connection open(Context context, boolean manual) throws IOException {
        return open(context, manual, RootConnectionDiagnostics.newAttempt());
    }

    static Connection open(Context context, boolean manual, String attemptId) throws IOException {
        ContentProviderClient provider = context.getContentResolver()
                .acquireUnstableContentProviderClient(ImageStagingClient.BASE_URI);
        if (provider == null) throw new IOException("无法连接模块取词服务");
        Binder owner = new Binder();
        try {
            Bundle request = new Bundle();
            request.putBinder("owner", owner);
            request.putBoolean("manual", manual);
            request.putString("attempt_id", RootConnectionDiagnostics.validAttempt(attemptId)
                    ? attemptId : RootConnectionDiagnostics.newAttempt());
            int moduleUid = context.getPackageManager().getApplicationInfo(BuildConfig.APPLICATION_ID, 0).uid;
            Bundle response = provider.call(METHOD_OPEN, null, request);
            if (response == null) throw new IOException("取词服务未返回租赁句柄");
            IBinder leaseBinder = response.getBinder("lease");
            if (leaseBinder == null) throw new IOException("取词服务未返回租赁句柄");
            return new Connection(context, owner, moduleUid, IRootNodeLease.Stub.asInterface(leaseBinder),
                    response.getString("attempt_id"));
        } catch (android.content.pm.PackageManager.NameNotFoundException error) {
            throw new IOException("模块已不可用", error);
        } catch (RemoteException | IllegalStateException error) {
            // Keep the module's own reason: "already registered" needs to reach the caller.
            String reason = error.getMessage();
            throw new IOException(reason == null || reason.isEmpty()
                    ? "无法连接取词服务，请稍后重试" : reason);
        } finally {
            releaseProvider(provider);
        }
    }

    /** Releases the handshake client, logging an unexpected close failure at the boundary. */
    private static void releaseProvider(ContentProviderClient provider) {
        try {
            provider.close();
        } catch (RuntimeException ignored) {
            DragShareLog.w("DragShare/SharedNodes", "Unable to release unstable Provider handshake");
        }
    }

    // Called only after the Provider verifies the module/Portal caller and clears Binder identity.
    static synchronized Bundle acquire(Context context, IBinder owner, int uid, boolean manual) {
        return acquire(context, owner, uid, manual, RootConnectionDiagnostics.newAttempt());
    }

    static synchronized Bundle acquire(Context context, IBinder owner, int uid, boolean manual, String attemptId) {
        if (owner == null) throw new IllegalArgumentException("Missing capture lease owner");
        try {
            if (session == null) session = RootNodeCaptureClient.open(context.getApplicationContext(), attemptId);
            Lease lease = new Lease(session, owner, uid, manual);
            owner.linkToDeath(lease, 0);
            leases.add(lease);
            DragShareLog.i("DragShare/SharedNodes", "lease acquired manual=" + manual + " clients=" + leases.size());
            Bundle response = new Bundle();
            response.putBinder("lease", lease);
            response.putString("attempt_id", session.connectionAttemptId());
            return response;
        } catch (IOException | InterruptedException | RemoteException error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            if (leases.isEmpty() && session != null) { session.close(); session = null; }
            String reason = error.getMessage();
            DragShareLog.w("DragShare/SharedNodes", "Unable to acquire Root lease"
                    + (reason == null || reason.isEmpty() ? "" : " reason=" + reason));
            throw new IllegalStateException(reason == null || reason.isEmpty()
                    ? "无法连接取词服务，请稍后重试" : reason);
        }
    }

    private static synchronized boolean manualActive() {
        return leases.stream().anyMatch(lease -> lease.manual);
    }

    private static synchronized void invalidate(RootNodeCaptureClient.Session failed) {
        if (session != failed) return;
        for (Lease lease : leases) {
            lease.closed = true;
            lease.owner.unlinkToDeath(lease, 0);
        }
        leases.clear();
        failed.close();
        session = null;
        DragShareLog.w("DragShare/SharedNodes", "Root connection failed; its leases are now closed");
    }

    private static final class Lease extends IRootNodeLease.Stub implements IBinder.DeathRecipient {
        private final RootNodeCaptureClient.Session root;
        private final IBinder owner;
        private final int uid;
        private final boolean manual;
        private volatile boolean closed;

        Lease(RootNodeCaptureClient.Session root, IBinder owner, int uid, boolean manual) {
            this.root = root; this.owner = owner; this.uid = uid; this.manual = manual;
        }

        private void enforceOwner() {
            if (Binder.getCallingUid() != uid) throw new SecurityException("Capture lease belongs to another UID");
            if (closed) throw new IllegalStateException("取词连接已关闭，请重载作用域");
        }

        @Override public Bundle capture(float x, float y, String[] blocked, boolean text, boolean images, boolean pressLookup,
                                         boolean earlyCapture, boolean singleFingerPress,
                                         IRootNodeCandidate callback) {
            enforceOwner();
            if (!manual && manualActive()) return null;
            if (!io.tryLock()) throw new IllegalStateException("取词服务正在处理另一次请求，请稍后点取");
            long identity = Binder.clearCallingIdentity();
            try {
                Bundle result = root.captureNode(x, y, new HashSet<>(Arrays.asList(blocked)), text, images,
                        pressLookup, earlyCapture, singleFingerPress, source -> {
                    if (closed || (!manual && manualActive())) return false;
                    try { return callback.onCandidate(source); }
                    catch (RemoteException | IllegalStateException | SecurityException error) {
                        throw new IOException("取词候选回调失败：" + error.getMessage(), error);
                    }
                });
                return closed || (!manual && manualActive()) ? null : result;
            } catch (IOException | InterruptedException error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                invalidate(root);
                DragShareLog.w("DragShare/SharedNodes", "Root lookup failed");
                throw new IllegalStateException(error.getMessage());
            } finally { Binder.restoreCallingIdentity(identity); io.unlock(); }
        }

        @Override public Bundle insertTextAt(float x, float y, String text) {
            enforceOwner();
            if (!io.tryLock()) throw new IllegalStateException("输入服务正在处理另一次请求，请稍后重试");
            long identity = Binder.clearCallingIdentity();
            try {
                if (closed) throw new IllegalStateException("输入连接已关闭");
                return root.insertTextAt(x, y, text);
            } catch (IOException | InterruptedException error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                invalidate(root);
                DragShareLog.w("DragShare/SharedNodes", "Root text insertion transport failed");
                throw new IllegalStateException(error.getMessage());
            } finally { Binder.restoreCallingIdentity(identity); io.unlock(); }
        }

        @Override public Bundle verifyWindow(String source, int windowId, Bundle requestedBounds) {
            enforceOwner();
            if (!io.tryLock()) throw new IllegalStateException("取词服务正忙，本次图片读取已取消");
            long identity = Binder.clearCallingIdentity();
            try {
                Rect bounds = requestedBounds.getParcelable("bounds", Rect.class);
                Rect current = root.currentBounds(source, windowId, bounds);
                if (current == null) return null;
                Bundle result = new Bundle();
                result.putParcelable("bounds", current);
                return result;
            }
            catch (IOException | InterruptedException error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                invalidate(root);
                DragShareLog.w("DragShare/SharedNodes", "Root window check failed");
                throw new IllegalStateException(error.getMessage());
            } finally { Binder.restoreCallingIdentity(identity); io.unlock(); }
        }

        @Override public Bundle captureOcrRegion(String source, int windowId, Bundle requestedBounds) {
            enforceOwner();
            if (!io.tryLock()) throw new IllegalStateException("取词服务正忙，本次图片读取已取消");
            long identity = Binder.clearCallingIdentity();
            try {
                Rect bounds = requestedBounds.getParcelable("bounds", Rect.class);
                return root.captureOcrRegion(source, windowId, bounds);
            } catch (IOException | InterruptedException error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                invalidate(root);
                DragShareLog.w("DragShare/SharedNodes", "Root screenshot failed");
                throw new IllegalStateException(error.getMessage());
            } finally { Binder.restoreCallingIdentity(identity); io.unlock(); }
        }

        @Override public Bundle captureImage(String source, int windowId, Bundle requestedBounds) {
            enforceOwner();
            if (!io.tryLock()) throw new IllegalStateException("取词服务正忙，本次图片读取已取消");
            long identity = Binder.clearCallingIdentity();
            try {
                Rect bounds = requestedBounds.getParcelable("bounds", Rect.class);
                return root.captureImage(source, windowId, bounds);
            } catch (IOException | InterruptedException error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                invalidate(root);
                DragShareLog.w("DragShare/SharedNodes", "Root image capture failed");
                throw new IllegalStateException(error.getMessage());
            } finally { Binder.restoreCallingIdentity(identity); io.unlock(); }
        }

        @Override public boolean verifySource(String source) {
            enforceOwner();
            if (!manual && manualActive()) return false;
            if (!io.tryLock()) throw new IllegalStateException("取词服务正忙，本次按压已取消");
            long identity = Binder.clearCallingIdentity();
            try { return root.isCurrentSource(source); }
            catch (IOException | InterruptedException error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                invalidate(root);
                DragShareLog.w("DragShare/SharedNodes", "Root source check failed");
                throw new IllegalStateException(error.getMessage());
            } finally { Binder.restoreCallingIdentity(identity); io.unlock(); }
        }

        @Override public boolean startedMicRecording(String source, long downTime) {
            enforceOwner();
            // This snapshot is updated by helper events, independently of screenshot requests.
            return root.startedMicRecording(source, downTime, uid / 100000);
        }

        @Override public boolean isOpen() {
            if (Binder.getCallingUid() != uid) throw new SecurityException("Capture lease belongs to another UID");
            return !closed;
        }

        @Override public void close() {
            if (Binder.getCallingUid() != uid) throw new SecurityException("Capture lease belongs to another UID");
            release();
        }

        @Override public void binderDied() { release(); }

        private void release() {
            synchronized (SharedRootNodeCapture.class) {
                if (closed) return;
                closed = true;
                owner.unlinkToDeath(this, 0);
                leases.remove(this);
                DragShareLog.i("DragShare/SharedNodes", "lease released clients=" + leases.size());
                if (leases.isEmpty()) { session.close(); session = null; }
            }
        }
    }

    static final class Connection implements AutoCloseable {
        static final class PressResult {
            final CapturedContent content;
            final String rejectionReason;
            final String source;

            PressResult(CapturedContent content, String rejectionReason, String source) {
                this.content = content;
                this.source = source;
                this.rejectionReason = rejectionReason;
            }
        }

        private final Context context;
        // Retain this Binder until close so the server can observe a remote client's death.
        private final IBinder owner;
        private final int moduleUid;
        private final IRootNodeLease lease;
        private final String attemptId;
        private volatile boolean closed;

        Connection(Context context, IBinder owner, int moduleUid, IRootNodeLease lease, String attemptId) {
            this.context = context; this.owner = owner;
            this.moduleUid = moduleUid; this.lease = lease;
            this.attemptId = RootConnectionDiagnostics.validAttempt(attemptId)
                    ? attemptId : RootConnectionDiagnostics.newAttempt();
        }

        Connection(Context context, IBinder owner, int moduleUid, IRootNodeLease lease) {
            this(context, owner, moduleUid, lease, RootConnectionDiagnostics.newAttempt());
        }

        String connectionAttemptId() { return attemptId; }

        /** Reports when the module process hosting this lease disappears. */
        boolean linkToDeath(IBinder.DeathRecipient recipient) {
            if (closed) return false;
            try {
                lease.asBinder().linkToDeath(recipient, 0);
                return true;
            } catch (RemoteException error) {
                return false;
            }
        }

        void unlinkFromDeath(IBinder.DeathRecipient recipient) {
            try {
                lease.asBinder().unlinkToDeath(recipient, 0);
            } catch (NoSuchElementException error) {
                // The Binder already died or the recipient was never registered.
                DragShareLog.i("DragShare/SharedNodes", "Death recipient was already unlinked");
            }
        }

        CapturedContent capture(float x, float y, Set<String> blocked, boolean text, boolean images,
                                 RootNodeCaptureClient.CandidateHandler handler)
                throws IOException, InterruptedException {
            return capture(x, y, blocked, text, images, false, false, handler);
        }

        PressResult capturePress(float x, float y, Set<String> blocked, boolean text, boolean images, boolean earlyCapture,
                                 boolean singleFingerPress,
                                 RootNodeCaptureClient.CandidateHandler handler,
                                 java.util.function.Consumer<String> contentReady)
                throws IOException, InterruptedException {
            return captureResult(x, y, blocked, text, images, true, earlyCapture, singleFingerPress, handler, contentReady);
        }

        boolean startedMicRecording(String source, long downTime) {
            try {
                return lease.startedMicRecording(source, downTime);
            } catch (RemoteException | IllegalStateException | SecurityException error) {
                DragShareLog.w("DragShare/RecordingAvoidance", "Cannot check microphone activity", error);
                return false;
            }
        }

        private CapturedContent capture(float x, float y, Set<String> blocked, boolean text, boolean images,
                                        boolean pressLookup, boolean earlyCapture, RootNodeCaptureClient.CandidateHandler handler)
                throws IOException, InterruptedException {
            return captureResult(x, y, blocked, text, images, pressLookup, earlyCapture, false, handler, null).content;
        }

        private PressResult captureResult(float x, float y, Set<String> blocked, boolean text, boolean images,
                                          boolean pressLookup, boolean earlyCapture, boolean singleFingerPress,
                                          RootNodeCaptureClient.CandidateHandler handler,
                                          java.util.function.Consumer<String> contentReady)
                throws IOException, InterruptedException {
            if (closed) throw new ConnectionFailedException("取词连接已关闭", null);
            try {
                Bundle node = lease.capture(x, y, blocked.toArray(new String[0]), text, images, pressLookup, earlyCapture, singleFingerPress,
                        new IRootNodeCandidate.Stub() {
                            @Override public boolean onCandidate(String source) throws RemoteException {
                                if (Binder.getCallingUid() != moduleUid) throw new SecurityException("Invalid capture callback UID");
                                if (closed) return false;
                                long identity = Binder.clearCallingIdentity();
                                try { return handler.onCandidate(source); }
                                catch (IOException error) { throw new IllegalStateException(error.getMessage()); }
                                finally { Binder.restoreCallingIdentity(identity); }
                            }
                        });
                if (closed) return new PressResult(null, "connection_closed", null);
                String rejectionReason = pressLookup && node != null
                        ? node.getString(RootNodeCaptureClient.KEY_CAPTURE_REASON) : null;
                if (RootNodeCaptureClient.rejectsPress(rejectionReason) || "no_text".equals(rejectionReason)) {
                    return new PressResult(null, rejectionReason, node.getString("package"));
                }
                // Publish a validated semantic node before the slower screenshot. An OCR
                // region is not a drag candidate and must not consume the app's long press.
                if (contentReady != null && node != null && node.containsKey("package")
                        && !node.getBoolean("press_ocr_region")
                        && (node.getBoolean("image") ? images : text)) {
                    contentReady.accept(node.getString("package"));
                }
                CapturedContent content = RootNodeCaptureClient.contentFromNode(
                        context, node,
                        (source, windowId, bounds) -> {
                            try {
                                if (closed) return null;
                                Bundle requestBounds = new Bundle();
                                requestBounds.putParcelable("bounds", bounds);
                                Bundle result = lease.verifyWindow(source, windowId, requestBounds);
                                return result == null ? null : result.getParcelable("bounds", Rect.class);
                            } catch (RemoteException | IllegalStateException error) {
                                throw requestFailure("核验来源窗口失败", error);
                            }
                        },
                        (source, windowId, bounds) -> {
                            try {
                                if (closed) return null;
                                Bundle requestBounds = new Bundle();
                                requestBounds.putParcelable("bounds", bounds);
                                return lease.captureOcrRegion(source, windowId, requestBounds);
                            } catch (RemoteException | IllegalStateException error) {
                                throw requestFailure("截取按压区域失败", error);
                            }
                        },
                        (source, windowId, bounds) -> {
                            try {
                                if (closed) return null;
                                Bundle requestBounds = new Bundle();
                                requestBounds.putParcelable("bounds", bounds);
                                return lease.captureImage(source, windowId, requestBounds);
                            } catch (RemoteException error) {
                                throw requestFailure("读取图片失败", error);
                            } catch (IllegalStateException error) {
                                DragShareLog.w("DragShare/SharedNodes", "image capture unavailable");
                                return null;
                            }
                        });
                return new PressResult(content, content == null ? rejectionReason : null,
                        node == null ? null : node.getString("package"));
            } catch (RemoteException | IllegalStateException error) {
                throw requestFailure("读取当前页面失败", error);
            }
        }

        boolean isCurrentSource(String source) throws IOException, InterruptedException {
            KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
            if (closed || keyguard.isKeyguardLocked()) return false;
            try {
                return lease.verifySource(source) && !closed && !keyguard.isKeyguardLocked();
            } catch (RemoteException | IllegalStateException error) {
                throw requestFailure("核验按压来源失败", error);
            }
        }

        boolean insertTextAt(float x, float y, String text) throws IOException {
            if (closed) throw new ConnectionFailedException("输入连接已关闭", null);
            if (!Float.isFinite(x) || !Float.isFinite(y) || text == null || text.isEmpty())
                throw new IOException("拖入位置或文字无效");
            if (context.getSystemService(KeyguardManager.class).isKeyguardLocked())
                throw new IOException("请先解锁手机再拖入文字");
            final Bundle reply;
            try { reply = lease.insertTextAt(x, y, text); }
            catch (RemoteException | IllegalStateException | SecurityException error) {
                throw requestFailure("填入文字失败", error);
            }
            if (!reply.getBoolean("inserted")) throw new IOException(reply.getString("reason", "目标输入框未接受文字"));
            return true;
        }

        private IOException requestFailure(String operation, Exception error) {
            String reason = operation + "：" + error.getMessage();
            if (error instanceof RemoteException) return new ConnectionFailedException(reason, error);
            try {
                return lease.isOpen() ? new IOException(reason, error) : new ConnectionFailedException(reason, error);
            } catch (RemoteException disconnected) {
                return new ConnectionFailedException(reason, disconnected);
            }
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            try { lease.close(); }
            catch (RemoteException error) { DragShareLog.w("DragShare/SharedNodes", "Capture service disconnected during close"); }
        }
    }

    static final class ConnectionFailedException extends IOException {
        ConnectionFailedException(String message, Exception cause) { super(message, cause); }
    }
}
