package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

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
    void fromBase64ToleratesUnicodeSurroundingWhitespace() {
        assertEquals("payload", new String(
                FileUtils.fromBase64("\u3000cGF5bG9hZA==\u00A0"), StandardCharsets.UTF_8));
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

    @Test
    void copyStreamsLargeBinaryFileAndCreatesParentDirectories() throws IOException {
        byte[] data = new byte[256 * 1024];
        new Random(42).nextBytes(data);
        Path source = tempDir.resolve("source.bin");
        FileUtils.writeBytes(source, data);
        Path target = tempDir.resolve("nested/copy.bin");

        long copied = FileUtils.copy(source, target);

        assertEquals(data.length, copied);
        assertArrayEquals(data, Files.readAllBytes(target));
    }

    @Test
    void copyingFileOntoItselfIsANoOpInsteadOfTruncating() throws IOException {
        Path file = FileUtils.writeText(tempDir.resolve("same.txt"), "keep-me");

        long copied = FileUtils.copy(file, file);

        assertEquals(0, copied);
        assertEquals("keep-me", FileUtils.readText(file));
    }

    @Test
    void formatsTerabyteBoundary() {
        assertEquals("1.0 TB", FileUtils.humanReadableSize(1024L * 1024L * 1024L * 1024L));
    }

    @Test
    void copySupportsOutputStreamAndInputStreamVariants() throws IOException {
        Path source = FileUtils.writeText(tempDir.resolve("a.txt"), "stream-content");
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        long copied = FileUtils.copy(source, out);

        assertEquals("stream-content".length(), copied);
        assertEquals("stream-content", out.toString(StandardCharsets.UTF_8));

        ByteArrayInputStream in = new ByteArrayInputStream("from-input".getBytes(StandardCharsets.UTF_8));
        Path target = tempDir.resolve("b.txt");
        FileUtils.copy(in, target);
        assertEquals("from-input", FileUtils.readText(target));
    }

    @Test
    void forEachLineStreamsUtf8Lines() throws IOException {
        Path file = tempDir.resolve("lines.txt");
        FileUtils.writeText(file, "一\r\n二\n三");
        List<String> lines = new ArrayList<>();

        FileUtils.forEachLine(file, lines::add);

        assertEquals(Arrays.asList("一", "二", "三"), lines);
        assertThrows(NullPointerException.class, () -> FileUtils.forEachLine(file, null));
    }
}
