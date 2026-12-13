package com.leaf.hyperdragshare.codex;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Consistent, user-visible names for exported MMGG diagnostics. */
public final class ExportFileNames {
    private static final String STAMP_PATTERN = "yyyyMMdd-HHmmss-SSS";

    private ExportFileNames() {}

    public static String runtimeLog() {
        return runtimeLog(timestampNow());
    }

    static String runtimeLog(String timestamp) {
        return "MMGG-" + BuildConfig.VERSION_NAME + "-runtime-log-" + timestamp + ".log";
    }

    static String timestampNow() {
        return new SimpleDateFormat(STAMP_PATTERN, Locale.US).format(new Date());
    }
}
