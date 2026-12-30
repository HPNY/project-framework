package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceUtilsTest {

    private static final String RESOURCE = "sample.txt";
    private static final String CONTENT = "classpath-resource-content";

    @Test
    void readsTextResource() {
        assertEquals(CONTENT, ResourceUtils.readText(RESOURCE).trim());
    }

    @Test
    void leadingSlashIsAccepted() {
        assertEquals(CONTENT, ResourceUtils.readText("/" + RESOURCE).trim());
    }

    @Test
    void readsBytesResource() {
        assertEquals(CONTENT, new String(ResourceUtils.readBytes(RESOURCE), StandardCharsets.UTF_8).trim());
    }

    @Test
    void existsReportsPresence() {
        assertTrue(ResourceUtils.exists(RESOURCE));
        assertFalse(ResourceUtils.exists("no-such-resource.txt"));
    }

    @Test
    void missingResourceFailsClearly() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ResourceUtils.readText("no-such-resource.txt"));
        if (!ex.getMessage().contains("no-such-resource.txt")) {
            throw new AssertionError("异常信息应包含资源路径，实际为: " + ex.getMessage());
        }
    }

    @Test
    void openStreamMustBeClosedByCaller() throws Exception {
        try (InputStream in = ResourceUtils.openStream(RESOURCE)) {
            assertNotNull(in);
            assertEquals(CONTENT, new String(IOUtils.readBytes(in), StandardCharsets.UTF_8).trim());
        }
    }

    @Test
    void toUriPointsAtExistingResource() throws Exception {
        URI uri = ResourceUtils.toUri(RESOURCE);
        assertNotNull(uri);
        assertTrue(uri.getSchemeSpecificPart().endsWith(RESOURCE), "URI 应以资源名结尾: " + uri);
    }

    @Test
    void toUriFailsForMissingResource() {
        assertThrows(IllegalArgumentException.class, () -> ResourceUtils.toUri("no-such-resource.txt"));
    }
}
