package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IOUtilsTest {

    @Test
    void copyReturnsByteCount() throws IOException {
        byte[] data = "hello-stream".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        long copied = IOUtils.copy(new ByteArrayInputStream(data), out);

        assertEquals(data.length, copied);
        assertArrayEquals(data, out.toByteArray());
    }

    @Test
    void copyWithLimitStopsAtLimit() throws IOException {
        ByteArrayInputStream in = new ByteArrayInputStream("0123456789".getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        long copied = IOUtils.copy(in, out, 4);

        assertEquals(4, copied);
        assertEquals("0123", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void copyWithLimitLargerThanContentCopiesEverything() throws IOException {
        ByteArrayInputStream in = new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertEquals(3, IOUtils.copy(in, out, 1000));
        assertEquals("abc", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void copyWithLimitZeroCopiesNothing() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(0, IOUtils.copy(new ByteArrayInputStream(new byte[]{1, 2}), out, 0));
        assertEquals(0, out.size());
    }

    @Test
    void readBytesReadsWholeStream() throws IOException {
        byte[] data = {0x00, 0x01, (byte) 0xFF, 0x7F};
        assertArrayEquals(data, IOUtils.readBytes(new ByteArrayInputStream(data)));
    }

    @Test
    void readBytesWithinLimitSucceeds() throws IOException {
        byte[] data = "12345".getBytes(StandardCharsets.UTF_8);
        assertEquals(5, IOUtils.readBytes(new ByteArrayInputStream(data), 5).length);
    }

    @Test
    void readBytesOverLimitFailsFastInsteadOfGrowingMemory() {
        byte[] data = "12345".getBytes(StandardCharsets.UTF_8);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> IOUtils.readBytes(new ByteArrayInputStream(data), 4));
        assertTrueContains(ex.getMessage(), "上限 4");
    }

    @Test
    void readTextDecodesUtf8() throws IOException {
        String text = "患者数据-机密";
        assertEquals(text, IOUtils.readText(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void closeQuietlySwallowsCloseFailure() {
        Closeable failing = () -> {
            throw new IOException("close failed");
        };
        assertDoesNotThrow(() -> IOUtils.closeQuietly(failing));
    }

    @Test
    void closeQuietlyAcceptsNull() {
        assertDoesNotThrow(() -> IOUtils.closeQuietly(null));
    }

    @Test
    void rejectsNullStreams() {
        assertThrows(NullPointerException.class, () -> IOUtils.copy(null, new ByteArrayOutputStream()));
        assertThrows(NullPointerException.class, () -> IOUtils.copy(new ByteArrayInputStream(new byte[0]), null));
        assertThrows(NullPointerException.class, () -> IOUtils.copy(null, new ByteArrayOutputStream(), 1));
        assertThrows(NullPointerException.class, () -> IOUtils.readBytes(null));
        assertThrows(NullPointerException.class, () -> IOUtils.readText(null));
    }

    @Test
    void emptyStreamBoundaries() throws IOException {
        assertEquals(0, IOUtils.copy(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream()));
        assertEquals(0, IOUtils.copy(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream(), 8));
        assertEquals(0, IOUtils.readBytes(new ByteArrayInputStream(new byte[0]), 1).length);
    }

    @Test
    void rejectsNonPositiveLimits() {
        assertThrows(IllegalArgumentException.class,
                () -> IOUtils.readBytes(new ByteArrayInputStream(new byte[1]), 0));
        assertThrows(IllegalArgumentException.class,
                () -> IOUtils.copy(new ByteArrayInputStream(new byte[1]), new ByteArrayOutputStream(), -1));
    }

    private void assertTrueContains(String actual, String expected) {
        if (actual == null || !actual.contains(expected)) {
            throw new AssertionError("期望包含「" + expected + "」，实际为「" + actual + "」");
        }
    }
}
