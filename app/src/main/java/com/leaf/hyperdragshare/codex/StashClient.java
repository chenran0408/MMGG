package com.leaf.hyperdragshare.codex;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.os.ResultReceiver;

import java.io.IOException;

/** Only the cross-UID store operation; persistent files remain owned by the module app. */
final class StashClient {
    static final String METHOD_PUT = "stash_put";
    static final String METHOD_ISLAND = "stash_island_visibility";
    static final String EXTRA_TEXT = "text";
    static final String EXTRA_IMAGE = "image_uri";
    static final String EXTRA_NODE_THUMBNAIL = "node_thumbnail";
    static final String RESULT_ID = "id";

    private StashClient() {}

    static void islandChanged(Context context, IBinder owner, ResultReceiver ready) {
        Bundle input = new Bundle();
        input.putBinder("owner", owner);
        input.putParcelable("ready", ready);
        // Preserve show/close ordering without blocking Portal pointer dispatch on provider IPC.
        android.os.AsyncTask.SERIAL_EXECUTOR.execute(() -> {
            try {
                Bundle result = context.getContentResolver().call(ImageStagingClient.BASE_URI, METHOD_ISLAND, null, input);
                if (result != null) return;
            } catch (IllegalArgumentException | SecurityException error) {
                DragShareLog.w("DragShare/Island", "Unable to notify module of Portal island", error);
            }
            // An unavailable module cannot acknowledge the handoff. Keep Portal's drop hint usable.
            if (ready != null) ready.send(0, null);
        });
    }

    static String put(Context context, CapturedContent content, Uri stagedImage) throws IOException {
        Bundle input = new Bundle();
        if (content.isImage()) {
            if (stagedImage == null) throw new IOException("图片尚未准备完成");
            input.putParcelable(EXTRA_IMAGE, stagedImage);
            if (content.imageOrigin == CapturedContent.ImageOrigin.NODE_THUMBNAIL) {
                input.putBoolean(EXTRA_NODE_THUMBNAIL, true);
            }
        } else {
            input.putString(EXTRA_TEXT, content.text);
        }
        Bundle result = context.getContentResolver().call(ImageStagingClient.BASE_URI, METHOD_PUT, null, input);
        String id = result == null ? null : result.getString(RESULT_ID);
        if (id == null) throw new IOException("中转站未返回存入结果");
        return id;
    }
}
