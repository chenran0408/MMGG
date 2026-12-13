package com.leaf.hyperdragshare.codex;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** A warmed Root process. Nodes are traversed only during explicit capture requests. */
final class RootNodeCaptureClient {
    private static final String TAG = "DragShare/RootNodes";
    private static final long RESPONSE_TIMEOUT_MILLIS = 4500L;
    static boolean rejectsPress(String reason) {
        return reason != null && switch (reason) {
            case "excluded_app", "excluded_input_method", "excluded_window_type",
                    "excluded_hold_control", "excluded_single_finger_control", "outside_window",
                    "excluded_password" -> true;
            default -> false;
        };
    }
    static final String KEY_CAPTURE_REASON = "capture_rejection_reason";

    private RootNodeCaptureClient() {}

    interface CandidateHandler {
        boolean onCandidate(String sourcePackage) throws IOException;
    }

    interface WindowVerifier {
        Rect currentBounds(String source, int windowId, Rect requestedBounds) throws IOException, InterruptedException;
    }

    interface PressRegionCapture {
        Bundle capture(String source, int windowId, Rect requestedBounds) throws IOException, InterruptedException;
    }

    interface ImageRegionCapture {
        Bundle capture(String source, int windowId, Rect requestedBounds) throws IOException, InterruptedException;
    }

    interface HelperProcessLauncher {
        Process start(String command) throws IOException;
    }

    static Session open(Context context) throws IOException, InterruptedException {
        return open(context, RootConnectionDiagnostics.newAttempt(), command ->
                new ProcessBuilder("su", "-c", command).start());
    }

    static Session open(Context context, String attemptId) throws IOException, InterruptedException {
        return open(context, attemptId, command -> new ProcessBuilder("su", "-c", command).start());
    }

    static Session open(Context context, String attemptId, HelperProcessLauncher launcher)
            throws IOException, InterruptedException {
        return open(context, attemptId, launcher, true);
    }

    private static Session open(Context context, String attemptId, HelperProcessLauncher launcher,
                                boolean allowReclaim)
            throws IOException, InterruptedException {
        long started = android.os.SystemClock.elapsedRealtime();
        String operation = RootConnectionDiagnostics.validAttempt(attemptId)
                ? attemptId : RootConnectionDiagnostics.newAttempt();
        RootConnectionDiagnostics.event(operation, "request");
        OperationTrace.event(operation, "uiautomation_connect", "requested");
        boolean outcomeLogged = false;
        String apk;
        try {
            apk = context.getPackageManager().getApplicationInfo(BuildConfig.APPLICATION_ID, 0).sourceDir;
        } catch (PackageManager.NameNotFoundException error) {
            RootConnectionDiagnostics.event(operation, "connect_failed");
            OperationTrace.event(operation, "uiautomation_connect", "module_apk_unavailable");
            throw new IOException("Module APK unavailable for Root node capture", error);
        }
        try {
            String command = "CLASSPATH='" + apk.replace("'", "'\\''")
                    + "' /system/bin/app_process /system/bin " + RootNodeCaptureMain.class.getName() + " --serve";
            RootConnectionDiagnostics.event(operation, "helper_start");
            Process process;
            try {
                process = launcher.start(command);
            } catch (IOException | SecurityException error) {
                RootConnectionDiagnostics.event(operation, "helper_start_failed");
                OperationTrace.event(operation, "uiautomation_connect", "helper_start_failed");
                outcomeLogged = true;
                throw error;
            }
            Session session = new Session(context, process, operation);
            try {
                JSONObject startup = session.awaitResponse();
                if (!startup.getBoolean("ready")) {
                    String failureCode = startupFailureCode(startup);
                    if ("already_registered".equals(failureCode) && allowReclaim) {
                        // A helper orphaned by an earlier process keeps the single UiAutomation slot.
                        // Only our own helper class is reclaimed, never another app's session.
                        RootConnectionDiagnostics.event(operation, "slot_reclaim");
                        OperationTrace.event(operation, "uiautomation_connect", "slot_reclaim");
                        session.close();
                        reclaimStaleHelper(launcher);
                        return open(context, attemptId, launcher, false);
                    }
                    RootConnectionDiagnostics.event(operation, failureCode);
                    OperationTrace.event(operation, "uiautomation_connect", failureCode);
                    outcomeLogged = true;
                    throw new IOException(startupFailureMessage(failureCode));
                }
                DragShareLog.i(TAG, "connection ready elapsed_ms="
                        + (android.os.SystemClock.elapsedRealtime() - started));
                OperationTrace.event(operation, "uiautomation_connect", "ready");
                RootConnectionDiagnostics.event(operation, "connect_success");
                outcomeLogged = true;
                return session;
            } catch (JSONException error) {
                RootConnectionDiagnostics.event(operation, "startup_rejected");
                OperationTrace.event(operation, "uiautomation_connect", "invalid_helper_response");
                outcomeLogged = true;
                session.close();
                throw new IOException("Invalid Root node startup response", error);
            } catch (IOException | InterruptedException error) {
                session.close();
                throw error;
            } catch (RuntimeException error) {
                session.close();
                throw error;
            }
        } catch (IOException | InterruptedException | RuntimeException error) {
            if (!outcomeLogged) {
                RootConnectionDiagnostics.event(operation, "connect_failed");
                OperationTrace.event(operation, "uiautomation_connect", "connect_failed");
            }
            throw error;
        }
    }

    /** Kill only this module's leftover app_process helper, then let the slot clear. */
    private static void reclaimStaleHelper(HelperProcessLauncher launcher) {
        try {
            launcher.start(staleHelperCommand()).waitFor();
            // The framework drops the UiAutomation registration as soon as the helper exits.
            Thread.sleep(300L);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException error) {
            DragShareLog.w(TAG, "Cannot reclaim a stale Root helper: " + error.getClass().getSimpleName());
        }
    }

    static String staleHelperCommand() {
        String name = RootNodeCaptureMain.class.getName();
        // The bracket stops pkill from matching the su -c command line that carries the pattern.
        return "pkill -f '[" + name.charAt(0) + "]" + name.substring(1) + "'";
    }

    static String startupFailureCode(JSONObject startup) {
        return switch (startup.optString("error_code", "")) {
            case "uiautomation_already_registered" -> "already_registered";
            case "uiautomation_permission_denied" -> "permission_denied";
            case "uiautomation_connect_failed" -> "connect_failed";
            default -> "startup_rejected";
        };
    }

    private static String startupFailureMessage(String code) {
        return switch (code) {
            case "already_registered" -> "界面取词服务正被其他自动化会话占用，请结束该会话后重试";
            case "permission_denied" -> "系统拒绝界面取词连接，请检查 Root 授权";
            default -> "无法连接界面取词服务，请稍后重试";
        };
    }

    static final class Session implements AutoCloseable {
        private final Context context;
        private final Process process;
        private final String connectionAttemptId;
        private final LinkedBlockingQueue<Reply> responses = new LinkedBlockingQueue<>();
        private final RootRecordingActivity.Timeline recordings = new RootRecordingActivity.Timeline();
        private float lastTouchX, lastTouchY;
        private int lastUserId;
        private volatile boolean closed;

        private Session(Context context, Process process, String connectionAttemptId) {
            this.context = context;
            this.process = process;
            this.connectionAttemptId = connectionAttemptId;
            Thread errors = new Thread(() -> readErrors(process.getErrorStream()), "root-node-errors");
            errors.setDaemon(true);
            errors.start();
            Thread reader = new Thread(() -> readResponses(process.getInputStream()), "root-node-output");
            reader.setDaemon(true);
            reader.start();
        }

        String connectionAttemptId() { return connectionAttemptId; }

        synchronized CapturedContent capture(float x, float y, Set<String> blockedPackages,
                                             boolean allowText, boolean allowImages,
                                             CandidateHandler handler)
                throws IOException, InterruptedException {
            return contentFromNode(context, captureNode(x, y, blockedPackages, allowText, allowImages, handler),
                    this::currentBounds, this::captureOcrRegion, this::captureImage);
        }

        synchronized Bundle captureNode(float x, float y, Set<String> blockedPackages,
                                        boolean allowText, boolean allowImages, CandidateHandler handler)
                throws IOException, InterruptedException {
            return captureNode(x, y, blockedPackages, allowText, allowImages, false, false, false, handler);
        }

        synchronized Bundle captureNode(float x, float y, Set<String> blockedPackages,
                                        boolean allowText, boolean allowImages, boolean pressLookup, boolean earlyCapture,
                                        boolean singleFingerPress,
                                        CandidateHandler handler)
                throws IOException, InterruptedException {
            if (closed) throw new IOException("Root node process has stopped; reload the Portal scope");
            lastTouchX = x;
            lastTouchY = y;
            lastUserId = android.os.Process.myUid() / 100000;
            KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
            if (keyguard.isKeyguardLocked()) return null;
            DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            Rect display = context.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
            int expectedWidth = display.width(), expectedHeight = display.height();
            String source, text, before, after;
            Rect bounds;
            int windowId;
            boolean image;
            boolean pressOcrRegion;
            try {
                JSONObject request = new JSONObject().put("x", x).put("y", y)
                        .put("density", metrics.density).put("width", expectedWidth)
                        .put("height", expectedHeight).put("blocked", new JSONArray(blockedPackages))
                        .put("early_candidate", !pressLookup).put("press_lookup", pressLookup)
                        .put("press_early", earlyCapture).put("single_finger_press", singleFingerPress)
                        .put("user_id", android.os.Process.myUid() / 100000)
                        .put("allow_text", allowText)
                        .put("allow_images", allowImages);
                process.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
                process.getOutputStream().flush();
                JSONObject result = awaitResponse();
                boolean notified = "candidate".equals(result.optString("stage"));
                boolean accepted = notified && handler.onCandidate(result.getString("package"));
                if (notified) result = awaitResponse();
                DragShareLog.i(TAG, "semantic lookup elapsedMs=" + result.getLong("elapsed_ms"));
                if (!result.getBoolean("found")) {
                    String reason = result.optString("reason", "unknown");
                    DragShareLog.i(TAG, "no content candidate reason=" + reason);
                    if (pressLookup) {
                        Bundle rejection = new Bundle();
                        rejection.putString(KEY_CAPTURE_REASON, reason);
                        if ("no_text".equals(reason) && result.has("package")) {
                            String checkedSource = result.getString("package");
                            if (handler.onCandidate(checkedSource)) {
                                rejection.putString("package", checkedSource);
                            } else {
                                rejection.putString(KEY_CAPTURE_REASON, "excluded_app");
                            }
                        }
                        return rejection;
                    }
                    return null;
                }
                if (!notified) accepted = handler.onCandidate(result.getString("package"));
                if (!accepted) return null;
                source = result.getString("package");
                if (blockedPackages.contains(source)) {
                    if (pressLookup) {
                        Bundle excluded = new Bundle();
                        excluded.putString(KEY_CAPTURE_REASON, "excluded_app");
                        return excluded;
                    }
                    return null;
                }
                String kind = result.getString("kind");
                if (!"text".equals(kind) && !"image".equals(kind)
                        && !(pressLookup && "ocr_region".equals(kind))) throw new JSONException("Unknown node kind");
                pressOcrRegion = pressLookup && "ocr_region".equals(kind);
                image = !"text".equals(kind);
                if (pressLookup && "ocr_region".equals(kind)) {
                    DragShareLog.i(TAG, "press capture source=" + source + " kind=ocr_region");
                }
                text = image ? null : result.getString("text");
                before = result.optString("before", null);
                after = result.optString("after", null);
                bounds = new Rect(result.getInt("left"), result.getInt("top"),
                        result.getInt("right"), result.getInt("bottom"));
                windowId = result.getInt("window_id");
            } catch (JSONException error) {
                close();
                throw new IOException("Invalid Root node response", error);
            } catch (IOException | InterruptedException error) {
                close();
                throw error;
            }
            Bundle node = new Bundle();
            node.putString("package", source);
            node.putString("text", text);
            node.putString("before", before);
            node.putString("after", after);
            node.putParcelable("bounds", bounds);
            node.putInt("window_id", windowId);
            node.putInt("width", expectedWidth);
            node.putInt("height", expectedHeight);
            node.putBoolean("image", image);
            node.putBoolean("press_ocr_region", pressOcrRegion);
            return node;
        }

        synchronized Bundle insertTextAt(float x, float y, String text) throws IOException, InterruptedException {
            if (closed) throw new IOException("Root 输入连接已关闭");
            Bundle reply = new Bundle();
            if (context.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
                reply.putString("reason", "请先解锁手机再拖入文字");
                return reply;
            }
            try {
                JSONObject request = new JSONObject().put("operation", "insert_text")
                        .put("x", x).put("y", y).put("text", text);
                process.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
                process.getOutputStream().flush();
                JSONObject result = awaitResponse();
                reply.putBoolean("inserted", result.getBoolean("inserted"));
                reply.putString("reason", result.optString("reason", ""));
                return reply;
            } catch (JSONException error) {
                close();
                throw new IOException("Root 输入返回格式无效", error);
            } catch (IOException | InterruptedException error) {
                close();
                throw error;
            }
        }

        synchronized Rect currentBounds(String source, int windowId, Rect requestedBounds) throws IOException, InterruptedException {
            try {
                JSONObject request = new JSONObject().put("operation", "verify_window")
                        .put("package", source).put("window_id", windowId)
                        .put("left", requestedBounds.left).put("top", requestedBounds.top)
                        .put("right", requestedBounds.right).put("bottom", requestedBounds.bottom);
                process.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
                process.getOutputStream().flush();
                JSONObject result = awaitResponse();
                if (!result.getBoolean("same_window")) return null;
                return new Rect(result.getInt("left"), result.getInt("top"),
                        result.getInt("right"), result.getInt("bottom"));
            } catch (JSONException error) {
                close();
                throw new IOException("Invalid Root window response", error);
            } catch (IOException | InterruptedException error) {
                close();
                throw error;
            }
        }

        synchronized Bundle captureOcrRegion(String source, int windowId, Rect requestedBounds)
                throws IOException, InterruptedException {
            try {
                JSONObject request = new JSONObject().put("operation", "capture_ocr_region")
                        .put("package", source).put("window_id", windowId)
                        .put("left", requestedBounds.left).put("top", requestedBounds.top)
                        .put("right", requestedBounds.right).put("bottom", requestedBounds.bottom);
                process.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
                process.getOutputStream().flush();
                JSONObject result = awaitResponse();
                if (!result.getBoolean("same_window")) {
                    String reason = result.optString("reason");
                    if (!reason.isEmpty()) DragShareLog.i(TAG, "press region rejected reason=" + reason);
                    return null;
                }
                byte[] encoded = Base64.decode(result.getString("image_base64"), Base64.DEFAULT);
                Bitmap bitmap = BitmapFactory.decodeByteArray(encoded, 0, encoded.length);
                if (bitmap == null) {
                    DragShareLog.w(TAG, "press region returned an undecodable image");
                    return null;
                }
                Bundle image = new Bundle();
                image.putParcelable("bitmap", bitmap);
                image.putParcelable("bounds", new Rect(result.getInt("left"), result.getInt("top"),
                        result.getInt("right"), result.getInt("bottom")));
                image.putBoolean("image_cropped", result.optBoolean("image_cropped"));
                image.putLong("screenshot_ms", result.optLong("screenshot_ms"));
                image.putLong("verify_ms", result.optLong("verify_ms"));
                return image;
            } catch (JSONException error) {
                close();
                throw new IOException("Invalid Root screenshot response", error);
            } catch (IOException | InterruptedException error) {
                close();
                throw error;
            }
        }

        synchronized Bundle captureImage(String source, int windowId, Rect requestedBounds)
                throws IOException, InterruptedException {
            try {
                JSONObject request = new JSONObject().put("operation", "capture_image")
                        .put("package", source).put("window_id", windowId)
                        .put("x", lastTouchX).put("y", lastTouchY).put("user_id", lastUserId)
                        .put("left", requestedBounds.left).put("top", requestedBounds.top)
                        .put("right", requestedBounds.right).put("bottom", requestedBounds.bottom)
                        .put("prefer_original", true);
                Reply reply = requestImage(request);
                JSONObject result = new JSONObject(reply.json);
                if (imageWindowRejected(result)) return null;
                Bitmap bitmap = null;
                android.net.Uri mediaUri = null;
                String mimeType = null;
                if (result.optBoolean("media_encoded") && reply.media != null) {
                    try {
                        EncodedMedia media = EncodedMedia.decode(reply.media);
                        bitmap = media.preview;
                        mediaUri = ImageStagingClient.stageEncoded(context, media.bytes);
                        mimeType = media.mimeType;
                    } catch (Throwable error) {
                        if (bitmap != null) bitmap.recycle();
                        bitmap = null;
                        DragShareLog.w(TAG, "original media unavailable error="
                                + error.getClass().getSimpleName());
                    }
                }
                if (bitmap == null) {
                    if (!result.has("image_base64") && result.optBoolean("media_encoded")) {
                        result = new JSONObject(requestImage(request.put("prefer_original", false)).json);
                        if (imageWindowRejected(result)) return null;
                    }
                    byte[] encoded = Base64.decode(result.getString("image_base64"), Base64.DEFAULT);
                    bitmap = BitmapFactory.decodeByteArray(encoded, 0, encoded.length);
                    if (bitmap == null) {
                        DragShareLog.w(TAG, "image capture returned an undecodable image");
                        return null;
                    }
                }
                Bundle image = new Bundle();
                image.putParcelable("bitmap", bitmap);
                image.putParcelable("bounds", new Rect(result.getInt("left"), result.getInt("top"),
                        result.getInt("right"), result.getInt("bottom")));
                if (mediaUri != null) {
                    image.putParcelable("media_uri", mediaUri);
                    image.putString("media_mime_type", mimeType);
                }
                image.putLong("screenshot_ms", result.optLong("screenshot_ms"));
                image.putLong("verify_ms", result.optLong("verify_ms"));
                return image;
            } catch (JSONException error) {
                close();
                throw new IOException("Invalid Root image response", error);
            } catch (IOException | InterruptedException error) {
                close();
                throw error;
            }
        }

        private Reply requestImage(JSONObject request) throws IOException, InterruptedException {
            process.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
            process.getOutputStream().flush();
            return awaitReply();
        }

        private static boolean imageWindowRejected(JSONObject result) throws JSONException {
            if (result.getBoolean("same_window")) return false;
            DragShareLog.i(TAG, "image helper rejected reason=" + result.optString("reason")
                    + " screenshot_ms=" + result.optLong("screenshot_ms")
                    + " verify_ms=" + result.optLong("verify_ms"));
            return true;
        }

        synchronized boolean isCurrentSource(String source) throws IOException, InterruptedException {
            if (closed) throw new IOException("Root node process has stopped; reload the Portal scope");
            try {
                JSONObject request = new JSONObject().put("operation", "verify_source").put("package", source);
                process.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
                process.getOutputStream().flush();
                return awaitResponse().getBoolean("same_source");
            } catch (JSONException error) {
                close();
                throw new IOException("Invalid Root source response", error);
            } catch (IOException | InterruptedException error) {
                close();
                throw error;
            }
        }

        boolean startedMicRecording(String source, long downTime, int userId) {
            return !closed && recordings.startedSince(source, userId, downTime);
        }

        private JSONObject awaitResponse() throws IOException, InterruptedException, JSONException {
            return new JSONObject(awaitReply().json);
        }

        private Reply awaitReply() throws IOException, InterruptedException {
            Reply reply = responses.poll(RESPONSE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            if (reply == null) throw new IOException("Root node response timed out");
            if (reply.error != null) throw reply.error;
            return reply;
        }

        private void updateRecordings(JSONObject frame) throws JSONException {
            JSONArray active = frame.getJSONArray("recordings");
            java.util.Set<RootRecordingActivity.Recording> owners = new java.util.HashSet<>();
            for (int i = 0; i < active.length(); i++) {
                JSONArray item = active.getJSONArray(i);
                owners.add(new RootRecordingActivity.Recording(
                        item.getString(0), item.getInt(1), item.getInt(2)));
            }
            recordings.update(owners, frame.getLong("observed_at"));
        }

        private void readResponses(InputStream stream) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                java.io.ByteArrayOutputStream media = new java.io.ByteArrayOutputStream();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.length() > 4 * 1024 * 1024) throw new IOException("Root node response exceeds limit");
                    JSONObject frame = new JSONObject(line);
                    if (frame.has("recordings")) {
                        updateRecordings(frame);
                    } else if (frame.has("media_chunk")) {
                        RootMediaPipe.append(media, frame.getString("media_chunk"));
                    } else {
                        byte[] bytes = frame.optBoolean("media_encoded") ? media.toByteArray() : null;
                        media.reset();
                        responses.offer(new Reply(line, null, bytes));
                    }
                }
                if (!closed) responses.offer(new Reply(null, new IOException("Root node process exited")));
            } catch (IOException | JSONException error) {
                IOException failure = error instanceof IOException ? (IOException) error
                        : new IOException("Invalid Root node media response", error);
                if (!closed) responses.offer(new Reply(null, failure));
            }
        }

        private void readErrors(InputStream stream) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                while (reader.readLine() != null) { /* Drain helper output without copying arbitrary text. */ }
            } catch (IOException ignored) { /* stderr is diagnostic-only. */ }
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            RootConnectionDiagnostics.event(connectionAttemptId, "session_release");
            responses.offer(new Reply(null, new IOException("Root node process closed")));
            try {
                // EOF lets an idle helper exit normally. Its own watchdog bounds a stuck capture.
                process.getOutputStream().close();
            } catch (IOException error) {
                DragShareLog.w(TAG, "cannot close Root node request pipe");
            }
            process.destroy();
        }
    }

    static CapturedContent contentFromNode(Context context, Bundle node, WindowVerifier verifier,
                                           PressRegionCapture pressRegionCapture,
                                           ImageRegionCapture imageCapture)
            throws IOException, InterruptedException {
        if (node == null || context.getSystemService(KeyguardManager.class).isKeyguardLocked()) return null;
        String source = node.getString("package");
        Rect bounds = node.getParcelable("bounds", Rect.class);
        if (!node.getBoolean("image")) {
            return CapturedContent.text(node.getString("text"), source, bounds,
                    node.getString("before"), node.getString("after"));
        }
        boolean pressOcrRegion = node.getBoolean("press_ocr_region");
        Bitmap screen = null;
        try {
            Rect verifiedBounds;
            boolean imageCropped = false;
            android.net.Uri mediaUri = null;
            String mediaMimeType = null;
            if (pressOcrRegion) {
                Bundle captured = pressRegionCapture.capture(source, node.getInt("window_id"), bounds);
                if (captured == null) return null;
                screen = captured.getParcelable("bitmap", Bitmap.class);
                verifiedBounds = captured.getParcelable("bounds", Rect.class);
                imageCropped = captured.getBoolean("image_cropped");
                DragShareLog.i(TAG, "press OCR helper screenshot_ms="
                        + captured.getLong("screenshot_ms") + " verify_ms="
                        + captured.getLong("verify_ms"));
            } else {
                Bundle captured = imageCapture == null ? null
                        : imageCapture.capture(source, node.getInt("window_id"), bounds);
                if (captured != null) {
                    screen = captured.getParcelable("bitmap", Bitmap.class);
                    verifiedBounds = captured.getParcelable("bounds", Rect.class);
                    mediaUri = captured.getParcelable("media_uri", android.net.Uri.class);
                    mediaMimeType = captured.getString("media_mime_type");
                    imageCropped = true;
                    DragShareLog.i(TAG, "image helper screenshot_ms="
                            + captured.getLong("screenshot_ms") + " verify_ms="
                            + captured.getLong("verify_ms"));
                } else {
                    DragShareLog.i(TAG, "image helper unavailable; using Root screencap");
                    verifiedBounds = verifier.currentBounds(source, node.getInt("window_id"), bounds);
                    if (verifiedBounds != null) screen = new RootScreenshotter().capture();
                }
            }
            if (verifiedBounds == null || screen == null) {
                DragShareLog.i(TAG, "image capture rejected source=" + source + " reason=window_or_region_changed");
                return null;
            }
            if (context.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
                DragShareLog.i(TAG, "image capture rejected source=" + source + " reason=screen_locked");
                return null;
            }
            if (mediaUri != null) {
                Bitmap image = screen;
                screen = null;
                return CapturedContent.stagedMediaImage(image, source, verifiedBounds, mediaUri, mediaMimeType);
            }
            if (imageCropped) {
                Bitmap image = screen;
                screen = null;
                if (pressOcrRegion) {
                    return CapturedContent.pressOcrRegion(image, source, verifiedBounds);
                }
                return CapturedContent.nodeThumbnailImage(image, source, verifiedBounds);
            }
            int width = node.getInt("width"), height = node.getInt("height");
            if (screen.getWidth() != width || screen.getHeight() != height) {
                throw new IOException("画面尺寸已变化，请重新按压（" + width + "×" + height
                        + "→" + screen.getWidth() + "×" + screen.getHeight() + "）");
            }
            Rect crop = new Rect(verifiedBounds);
            if (!crop.intersect(0, 0, screen.getWidth(), screen.getHeight())) {
                throw new IOException("图片区域已移出屏幕");
            }
            Bitmap image = Bitmap.createBitmap(screen, crop.left, crop.top, crop.width(), crop.height());
            if (image == screen) screen = null;
            if (pressOcrRegion) {
                return CapturedContent.pressOcrRegion(image, source, crop);
            }
            return CapturedContent.nodeThumbnailImage(image, source, crop);
        } finally {
            if (screen != null) screen.recycle();
        }
    }

    private static final class Reply {
        final String json;
        final IOException error;
        final byte[] media;
        Reply(String json, IOException error) { this(json, error, null); }
        Reply(String json, IOException error, byte[] media) {
            this.json = json; this.error = error; this.media = media;
        }
    }
}
