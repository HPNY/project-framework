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
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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

    @Test
    void zipDirectorySkipsAnExistingArchiveInsideTheSourceDirectory() throws IOException {
        Path source = tempDir.resolve("source3");
        Files.createDirectories(source);
        Files.writeString(source.resolve("keep.txt"), "keep");
        Path zipInside = Files.writeString(source.resolve("existing.zip"), "old-archive");

        ZipUtils.zipDirectory(source, zipInside);

        List<String> entries = entryNames(zipInside);
        assertTrue(entries.contains("keep.txt"), entries.toString());
        assertFalse(entries.contains("existing.zip"), entries.toString());
    }

    @Test
    void unzipRejectsBackslashTraversalEntry() throws IOException {
        Path evilZip = tempDir.resolve("evil-backslash.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(evilZip))) {
            out.putNextEntry(new ZipEntry("..\\evil-backslash.txt"));
            out.write("evil".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        Path target = tempDir.resolve("safe2/extract");

        IOException error = assertThrows(IOException.class, () -> ZipUtils.unzip(evilZip, target));

        assertTrue(error.getMessage().contains("Zip Slip"), error.getMessage());
        assertFalse(Files.exists(tempDir.resolve("safe2/evil-backslash.txt")));
        assertFalse(Files.exists(tempDir.resolve("evil-backslash.txt")));
    }

    @Test
    void unzipOverwritesExistingFilesAndCreatesNestedParents() throws IOException {
        Path zip = tempDir.resolve("bundle.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("nested/dir/file.txt"));
            out.write("new".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        Path target = tempDir.resolve("out2");
        Files.createDirectories(target.resolve("nested/dir"));
        Files.writeString(target.resolve("nested/dir/file.txt"), "old");

        ZipUtils.unzip(zip, target);

        assertEquals("new", Files.readString(target.resolve("nested/dir/file.txt")));
    }

    @Test
    void unzipRejectsZipWhenEntryCountExceedsLimit() throws IOException {
        Path zip = tempDir.resolve("many-entries.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (int i = 1; i <= 3; i++) {
                out.putNextEntry(new ZipEntry("file-" + i + ".txt"));
                out.write(("data-" + i).getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        Path target = tempDir.resolve("out-entries");

        IOException error = assertThrows(IOException.class,
                () -> ZipUtils.unzip(zip, target, new ZipUtils.ZipLimits(2, 1024, 1024)));

        assertTrue(error.getMessage().contains("条目数量"), error.getMessage());
        assertFalse(Files.exists(target.resolve("file-3.txt")));
    }

    @Test
    void unzipRejectsEntryLargerThanLimitWithoutLeavingPartialFile() throws IOException {
        Path zip = tempDir.resolve("large-entry.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("large.bin"));
            out.write(new byte[64]);
            out.closeEntry();
        }
        Path target = tempDir.resolve("out-large");

        IOException error = assertThrows(IOException.class,
                () -> ZipUtils.unzip(zip, target, new ZipUtils.ZipLimits(10, 32, 1024)));

        assertTrue(error.getMessage().contains("单个条目"), error.getMessage());
        assertFalse(Files.exists(target.resolve("large.bin")));
        assertEquals(0L, fileCount(target), "超限失败后不应残留临时文件或半成品");
    }

    @Test
    void unzipRejectsZipWhoseTotalUncompressedSizeExceedsLimit() throws IOException {
        Path zip = tempDir.resolve("total-size.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("first.bin"));
            out.write(new byte[20]);
            out.closeEntry();
            out.putNextEntry(new ZipEntry("second.bin"));
            out.write(new byte[20]);
            out.closeEntry();
        }
        Path target = tempDir.resolve("out-total");

        IOException error = assertThrows(IOException.class,
                () -> ZipUtils.unzip(zip, target, new ZipUtils.ZipLimits(10, 1024, 30)));

        assertTrue(error.getMessage().contains("总大小"), error.getMessage());
        assertFalse(Files.exists(target.resolve("second.bin")));
        assertEquals(20L, Files.size(target.resolve("first.bin")));
        assertEquals(1L, fileCount(target), "不应残留临时文件");
    }

    @Test
    void unzipAcceptsArchiveExactlyAtLimits() throws IOException {
        Path zip = tempDir.resolve("exact-limits.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("one.bin"));
            out.write(new byte[10]);
            out.closeEntry();
            out.putNextEntry(new ZipEntry("two.bin"));
            out.write(new byte[10]);
            out.closeEntry();
        }
        Path target = tempDir.resolve("out-exact");

        ZipUtils.unzip(zip, target, new ZipUtils.ZipLimits(2, 10, 20));

        assertEquals(10L, Files.size(target.resolve("one.bin")));
        assertEquals(10L, Files.size(target.resolve("two.bin")));
    }

    @Test
    void unzipConvertsInvalidEntryPathToIOException() throws IOException {
        Path zip = tempDir.resolve("invalid-name.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("bad\0name.txt"));
            out.write("evil".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        Path target = tempDir.resolve("out-invalid");

        IOException error = assertThrows(IOException.class, () -> ZipUtils.unzip(zip, target));

        assertTrue(error.getMessage().contains("非法"), error.getMessage());
        assertTrue(error.getCause() instanceof java.nio.file.InvalidPathException, String.valueOf(error.getCause()));
        assertEquals(0L, fileCount(target), "非法路径不应落盘任何文件");
    }

    @Test
    void unzipRejectsSymbolicLinkTargetDirectory() throws IOException {
        Path realTarget = Files.createDirectories(tempDir.resolve("real-target"));
        Path linkTarget = tempDir.resolve("link-target");
        assumeTrue(createSymbolicLinkOrFalse(linkTarget, realTarget), "当前环境不支持创建符号链接");
        Path zip = zipWithSingleEntry("plain.zip", "a.txt", "a");

        IOException error = assertThrows(IOException.class, () -> ZipUtils.unzip(zip, linkTarget));

        assertTrue(error.getMessage().contains("符号链接"), error.getMessage());
        assertFalse(Files.exists(realTarget.resolve("a.txt")));
    }

    @Test
    void unzipRejectsExistingSymbolicLinkInTargetDirectory() throws IOException {
        Path outside = Files.createDirectories(tempDir.resolve("outside-symlink-parent"));
        Path target = Files.createDirectories(tempDir.resolve("out-symlink"));
        assumeTrue(createSymbolicLinkOrFalse(target.resolve("linked"), outside), "当前环境不支持创建符号链接");
        Path zip = zipWithSingleEntry("through-link.zip", "linked/evil.txt", "evil");

        IOException error = assertThrows(IOException.class, () -> ZipUtils.unzip(zip, target));

        assertTrue(error.getMessage().contains("符号链接"), error.getMessage());
        assertFalse(Files.exists(outside.resolve("evil.txt")));
    }

    @Test
    void unzipRejectsExistingSymbolicLinkTargetFile() throws IOException {
        Path outsideFile = Files.writeString(tempDir.resolve("outside-file.txt"), "original");
        Path target = Files.createDirectories(tempDir.resolve("out-file-link"));
        assumeTrue(createSymbolicLinkOrFalse(target.resolve("a.txt"), outsideFile), "当前环境不支持创建符号链接");
        Path zip = zipWithSingleEntry("over-link.zip", "a.txt", "overwritten");

        IOException error = assertThrows(IOException.class, () -> ZipUtils.unzip(zip, target));

        assertTrue(error.getMessage().contains("符号链接"), error.getMessage());
        assertEquals("original", Files.readString(outsideFile));
    }

    @Test
    void zipDirectorySkipsSymbolicLinksInSourceDirectory() throws IOException {
        Path outsideDir = Files.createDirectories(tempDir.resolve("outside-source"));
        Files.writeString(outsideDir.resolve("secret.txt"), "secret");
        Path outsideFile = Files.writeString(tempDir.resolve("outside-source-file.txt"), "secret");
        Path source = Files.createDirectories(tempDir.resolve("source-links"));
        Files.writeString(source.resolve("keep.txt"), "keep");
        assumeTrue(createSymbolicLinkOrFalse(source.resolve("linked-dir"), outsideDir), "当前环境不支持创建符号链接");
        assumeTrue(createSymbolicLinkOrFalse(source.resolve("linked-file.txt"), outsideFile), "当前环境不支持创建符号链接");
        Path zip = tempDir.resolve("links.zip");

        ZipUtils.zipDirectory(source, zip);

        List<String> entries = entryNames(zip);
        assertEquals(Arrays.asList("keep.txt"), entries);
    }

    @Test
    void zipDirectorySkipsExistingArchiveReferencedWithDifferentCase() throws IOException {
        Path source = Files.createDirectories(tempDir.resolve("source-case"));
        Files.writeString(source.resolve("keep.txt"), "keep");
        Path existing = Files.writeString(source.resolve("existing.zip"), "old-archive");
        Path alternateCase = source.resolve("EXISTING.ZIP");
        assumeTrue(Files.exists(alternateCase) && Files.isSameFile(existing, alternateCase),
                "当前文件系统区分大小写，无法验证大小写别名");

        ZipUtils.zipDirectory(source, alternateCase);

        List<String> entries = entryNames(alternateCase);
        assertTrue(entries.contains("keep.txt"), entries.toString());
        assertFalse(entries.contains("existing.zip"), entries.toString());
    }

    @Test
    void zipLimitsRejectsNonPositiveValues() {
        assertThrows(IllegalArgumentException.class, () -> new ZipUtils.ZipLimits(0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new ZipUtils.ZipLimits(1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new ZipUtils.ZipLimits(1, 1, 0));
    }

    private Path zipWithSingleEntry(String zipName, String entryName, String content) throws IOException {
        Path zip = tempDir.resolve(zipName);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry(entryName));
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return zip;
    }

    private static boolean createSymbolicLinkOrFalse(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (UnsupportedOperationException | IOException | SecurityException ex) {
            return false;
        }
    }

    private static long fileCount(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.count();
        }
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
