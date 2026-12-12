package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class PortalMediaLoaderUrlTest {
    @Test public void upgradesProtocolRelativeMediaUrlsToHttps() {
        assertEquals("https://cdn.example/image.jpg",
                PortalMediaLoader.normalizeReference("//cdn.example/image.jpg"));
    }
}
