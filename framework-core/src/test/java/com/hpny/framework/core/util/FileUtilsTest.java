package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsText() throws IOException {
        Path file = tempDir.resolve("note.txt");
        FileUtils.writeText(file, "患者数据-机密");

        assertEquals("患者数据-机密", FileUtils.readText(file));
    }

    @Test
    void roundTripsBytes() throws IOException {
        byte[] data = {0x00, 0x01, (byte) 0xFF, 0x7F};
        Path file = FileUtils.writeBytes(tempDir.resolve("raw.bin"), data);

        assertArrayEquals(data, FileUtils.readBytes(file));
    }

    @Test
    void writeCreatesMissingParentDirectories() throws IOException {
        Path nested = tempDir.resolve("a/b/c/deep.txt");
        FileUtils.writeText(nested, "deep");

        assertTrue(Files.exists(nested));
        assertEquals("deep", FileUtils.readText(nested));
    }

    @Test
    void base64RoundTripsBinaryContent() throws IOException {
        byte[] data = "hello-world".getBytes(StandardCharsets.UTF_8);
        String encoded = FileUtils.toBase64(data);

        assertArrayEquals(data, FileUtils.fromBase64(encoded));
        assertEquals("aGVsbG8td29ybGQ=", encoded);
    }

    @Test
    void base64FromFileAndBackToFile() throws IOException {
        Path source = FileUtils.writeText(tempDir.resolve("src.txt"), "payload");
        String encoded = FileUtils.toBase64(source);

        Path target = tempDir.resolve("out/restored.txt");
        FileUtils.fromBase64ToFile(encoded, target);

        assertEquals("payload", FileUtils.readText(target));
    }

    @Test
    void fromBase64ToleratesSurroundingWhitespace() {
        assertEquals("payload", new String(FileUtils.fromBase64("  cGF5bG9hZA==  "), StandardCharsets.UTF_8));
    }

    @Test
    void rejectsInvalidBase64() {
        assertThrows(IllegalArgumentException.class, () -> FileUtils.fromBase64("not base64!!"));
        assertThrows(NullPointerException.class, () -> FileUtils.fromBase64(null));
    }

    @Test
    void rejectsNullArguments() {
        assertThrows(NullPointerException.class, () -> FileUtils.readBytes(null));
        assertThrows(NullPointerException.class, () -> FileUtils.writeBytes(tempDir.resolve("x"), null));
        assertThrows(NullPointerException.class, () -> FileUtils.toBase64((byte[]) null));
    }

    @Test
    void formatsReadableSizes() {
        assertEquals("0 B", FileUtils.humanReadableSize(0));
        assertEquals("1023 B", FileUtils.humanReadableSize(1023));
        assertEquals("1.0 KB", FileUtils.humanReadableSize(1024));
        assertEquals("1.5 MB", FileUtils.humanReadableSize(1024L * 1024L * 3 / 2));
        assertEquals("1.0 GB", FileUtils.humanReadableSize(1024L * 1024L * 1024L));
        assertEquals("0 B", FileUtils.humanReadableSize(-1));
    }

    @Test
    void readBytesOfMissingFileFailsWithIoException() {
        assertThrows(IOException.class, () -> FileUtils.readBytes(tempDir.resolve("missing.txt")));
    }

    @Test
    void writeBytesOverwritesExistingFile() throws IOException {
        Path file = tempDir.resolve("overwrite.txt");
        FileUtils.writeBytes(file, Arrays.copyOf("old".getBytes(StandardCharsets.UTF_8), 3));
        FileUtils.writeText(file, "new");

        assertEquals("new", FileUtils.readText(file));
    }
}
