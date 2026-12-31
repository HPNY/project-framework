package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZipUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    void zipDirectoryAndUnzipRoundTripNestedFilesAndEmptyDirectories() throws IOException {
        Path source = tempDir.resolve("source");
        Files.createDirectories(source.resolve("sub"));
        Files.createDirectories(source.resolve("empty"));
        Files.writeString(source.resolve("a.txt"), "文件一");
        Files.writeString(source.resolve("sub/b.txt"), "file-b");
        Path zip = tempDir.resolve("archive/out.zip");

        ZipUtils.zipDirectory(source, zip);

        assertTrue(Files.exists(zip));
        List<String> entries = entryNames(zip);
        assertTrue(entries.contains("a.txt"), entries.toString());
        assertTrue(entries.contains("sub/b.txt"), entries.toString());
        assertTrue(entries.contains("sub/"), entries.toString());
        assertTrue(entries.contains("empty/"), entries.toString());

        Path target = tempDir.resolve("extracted");
        ZipUtils.unzip(zip, target);

        assertEquals("文件一", Files.readString(target.resolve("a.txt")));
        assertEquals("file-b", Files.readString(target.resolve("sub/b.txt")));
        assertTrue(Files.isDirectory(target.resolve("empty")));
    }

    @Test
    void unzipRejectsZipSlipPathAndWritesNothingOutsideTarget() throws IOException {
        Path evilZip = tempDir.resolve("evil.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(evilZip))) {
            out.putNextEntry(new ZipEntry("../evil.txt"));
            out.write("evil".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        Path target = tempDir.resolve("safe/extract");

        IOException error = assertThrows(IOException.class, () -> ZipUtils.unzip(evilZip, target));

        assertTrue(error.getMessage().contains("Zip Slip"), error.getMessage());
        assertFalse(Files.exists(tempDir.resolve("safe/evil.txt")));
        assertFalse(Files.exists(tempDir.resolve("evil.txt")));
    }

    @Test
    void unzipRejectsAbsoluteEntryPath() throws IOException {
        Path evilZip = tempDir.resolve("absolute.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(evilZip))) {
            out.putNextEntry(new ZipEntry("/abs-evil.txt"));
            out.write("evil".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }

        assertThrows(IOException.class, () -> ZipUtils.unzip(evilZip, tempDir.resolve("out")));
        assertFalse(Files.exists(tempDir.resolve("out/abs-evil.txt")));
    }

    @Test
    void zipDirectoryRejectsNonDirectorySource() throws IOException {
        Path file = Files.writeString(tempDir.resolve("plain.txt"), "x");
        assertThrows(IllegalArgumentException.class,
                () -> ZipUtils.zipDirectory(file, tempDir.resolve("x.zip")));
    }

    @Test
    void zipFileInsideSourceDirectoryIsSkipped() throws IOException {
        Path source = tempDir.resolve("source2");
        Files.createDirectories(source);
        Files.writeString(source.resolve("a.txt"), "a");
        Path zipInside = source.resolve("inside.zip");

        ZipUtils.zipDirectory(source, zipInside);

        List<String> entries = entryNames(zipInside);
        assertEquals(Arrays.asList("a.txt"), entries);
    }

    private List<String> entryNames(Path zip) throws IOException {
        List<String> names = new java.util.ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                names.add(entry.getName());
                in.closeEntry();
            }
        }
        return names;
    }
}
