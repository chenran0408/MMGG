package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExportFileNamesTest {
    @Test
    public void runtimeLogContainsProductVersionTypeTimestampAndLogExtension() {
        String timestamp = "20261023-035206-123";

        assertEquals(
                "MMGG-" + BuildConfig.VERSION_NAME + "-runtime-log-"
                        + timestamp + ".log",
                ExportFileNames.runtimeLog(timestamp));
    }

    @Test
    public void generatedTimestampIncludesMilliseconds() {
        assertTrue(ExportFileNames.timestampNow().matches("\\d{8}-\\d{6}-\\d{3}"));
    }
}
