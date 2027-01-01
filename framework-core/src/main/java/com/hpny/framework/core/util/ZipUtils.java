package com.hpny.framework.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 目录与 zip 的流式压缩/解包，服务于上传与下载场景。
 *
 * <p>压缩按目录递归写入条目并跳过符号链接；解包时拒绝任何解析后落在目标目录之外的条目（Zip Slip 防护）、
 * 拒绝绝对路径，并拒绝目标目录及条目路径上已存在的符号链接。文件内容通过流复制，不会整包载入内存；
 * 解包默认施加条目数量、单条目大小与总大小上限（见 {@link ZipLimits#DEFAULT}），
 * 每个文件先写入目标目录内的临时文件，完整写完后替换，超限或失败不会留下半成品。</p>
 */
public final class ZipUtils {

    private static final int COPY_BUFFER_SIZE = 8 * 1024;

    private ZipUtils() {
    }

    /**
     * 解包限额。
     *
     * @param maxEntries   条目数量上限（含目录条目），必须大于 0
     * @param maxEntrySize 单个条目解压后字节数上限，必须大于 0
     * @param maxTotalSize 全部条目解压后字节数总上限，必须大于 0
     */
    public record ZipLimits(int maxEntries, long maxEntrySize, long maxTotalSize) {

        /** 默认限额：10000 个条目、单条目 100 MiB、总量 1 GiB。 */
        public static final ZipLimits DEFAULT = new ZipLimits(10_000, 100L * 1024 * 1024, 1024L * 1024 * 1024);

        public ZipLimits {
            if (maxEntries <= 0) {
                throw new IllegalArgumentException("maxEntries 必须大于 0");
            }
            if (maxEntrySize <= 0) {
                throw new IllegalArgumentException("maxEntrySize 必须大于 0");
            }
            if (maxTotalSize <= 0) {
                throw new IllegalArgumentException("maxTotalSize 必须大于 0");
            }
        }
    }

    /**
     * 把目录递归压缩为 zip 文件（UTF-8 条目名）；已存在则覆盖。
     *
     * <p>源目录内的符号链接会被跳过（不跟随、不打包）。如果 {@code zipFile} 位于 {@code sourceDirectory} 内，
     * 会跳过自身（按同一文件判定，兼容大小写不敏感文件系统），避免把正在写的压缩包打进去。</p>
     *
     * @param sourceDirectory 源目录，必须是已存在的目录
     * @param zipFile         目标 zip 文件
     * @throws IllegalArgumentException 源路径不是目录
     * @throws IOException             读写失败
     */
    public static void zipDirectory(Path sourceDirectory, Path zipFile) throws IOException {
        Objects.requireNonNull(sourceDirectory, "sourceDirectory 不能为 null");
        Objects.requireNonNull(zipFile, "zipFile 不能为 null");
        if (!Files.isDirectory(sourceDirectory)) {
            throw new IllegalArgumentException("sourceDirectory 不是目录: " + sourceDirectory);
        }
        Path sourceRoot = sourceDirectory.toAbsolutePath().normalize();
        Path zipAbsolute = zipFile.toAbsolutePath().normalize();
        Path parent = zipAbsolute.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(sourceRoot)) {
            paths = walk.sorted().collect(Collectors.toList());
        }
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zipAbsolute), StandardCharsets.UTF_8)) {
            for (Path path : paths) {
                if (path.equals(sourceRoot) || Files.isSymbolicLink(path) || isSameFile(path, zipAbsolute)) {
                    continue;
                }
                String entryName = sourceRoot.relativize(path).toString().replace('\\', '/');
                if (Files.isDirectory(path)) {
                    out.putNextEntry(new ZipEntry(entryName + "/"));
                    out.closeEntry();
                } else {
                    out.putNextEntry(new ZipEntry(entryName));
                    Files.copy(path, out);
                    out.closeEntry();
                }
            }
        }
    }

    /**
     * 按默认限额（{@link ZipLimits#DEFAULT}）把 zip 文件流式解包到目标目录；已存在文件会被覆盖。
     *
     * @param zipFile         源 zip 文件
     * @param targetDirectory 目标目录，不存在时自动创建；不能是符号链接
     * @throws IOException 读取失败、超过限额、条目路径解析失败，或路径上存在符号链接
     * @see #unzip(Path, Path, ZipLimits)
     */
    public static void unzip(Path zipFile, Path targetDirectory) throws IOException {
        unzip(zipFile, targetDirectory, ZipLimits.DEFAULT);
    }

    /**
     * 把 zip 文件流式解包到目标目录；已存在文件会被覆盖。
     *
     * <p>条目路径解析后必须位于目标目录之内；条目名称解析失败（{@link InvalidPathException}）按非法路径处理。
     * 目标目录自身、以及目标目录内已存在的条目路径（文件或其父目录）为符号链接时一律拒绝。
     * 文件条目先写入目标目录内的临时文件，完整写完后原子替换目标文件；
     * 超过限额或复制失败时临时文件会被清理，不会留下半成品（此前已完整写入的条目保留）。</p>
     *
     * @param zipFile         源 zip 文件
     * @param targetDirectory 目标目录，不存在时自动创建；不能是符号链接
     * @param limits          解包限额
     * @throws IOException 读取失败、超过限额、条目路径非法/越界，或路径上存在符号链接
     */
    public static void unzip(Path zipFile, Path targetDirectory, ZipLimits limits) throws IOException {
        Objects.requireNonNull(zipFile, "zipFile 不能为 null");
        Objects.requireNonNull(targetDirectory, "targetDirectory 不能为 null");
        Objects.requireNonNull(limits, "limits 不能为 null");
        Path targetRoot = targetDirectory.toAbsolutePath().normalize();
        rejectSymbolicLink(targetRoot, "目标目录不能是符号链接");
        Files.createDirectories(targetRoot);
        rejectSymbolicLink(targetRoot, "目标目录不能是符号链接");

        int entryCount = 0;
        long totalSize = 0;
        try (InputStream fileIn = Files.newInputStream(zipFile);
             ZipInputStream in = new ZipInputStream(fileIn, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > limits.maxEntries()) {
                    throw new IOException("zip 条目数量超过上限（" + limits.maxEntries() + "）");
                }
                String name = entry.getName().replace('\\', '/');
                if (name.isEmpty()) {
                    in.closeEntry();
                    continue;
                }
                Path target;
                try {
                    target = targetRoot.resolve(name).normalize();
                } catch (InvalidPathException ex) {
                    throw new IOException("非法的 zip 条目路径: " + entry.getName(), ex);
                }
                if (!target.startsWith(targetRoot)) {
                    throw new IOException("非法的 zip 条目路径（Zip Slip）: " + entry.getName());
                }
                if (target.equals(targetRoot)) {
                    if (entry.isDirectory()) {
                        in.closeEntry();
                        continue;
                    }
                    throw new IOException("非法的 zip 条目路径: " + entry.getName());
                }
                rejectSymbolicLinksOnPath(targetRoot, target);
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    totalSize = extractEntry(in, targetRoot, target, name, limits, totalSize);
                }
                in.closeEntry();
            }
        }
    }

    /**
     * 写入单个文件条目：先落到目标目录内的临时文件，完整写出后再替换目标。
     *
     * <p>在最终 {@code move} 之前会<b>重新</b>校验目标路径上没有符号链接：条目遍历与落盘之间
     * 存在时间窗，若期间有人把父目录替换成符号链接，移动就会写到目标目录之外。二次校验
     * 把这个窗口压到「最后一次校验与 move 之间」的极短区间；要彻底消除需要操作系统级的
     * {@code openat} 语义，{@code java.nio.file} 无法提供，因此本方法同时要求调用方不要
     * 把解压目标目录暴露给不可信并发写入。</p>
     */
    private static long extractEntry(ZipInputStream in, Path targetRoot, Path target, String entryName,
                                     ZipLimits limits, long totalSize) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), ".zip-", ".tmp");
        try {
            long entrySize = 0;
            try (OutputStream out = Files.newOutputStream(temp, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                byte[] buffer = new byte[COPY_BUFFER_SIZE];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    entrySize += read;
                    totalSize += read;
                    if (entrySize > limits.maxEntrySize()) {
                        throw new IOException("zip 单个条目大小超过上限（" + limits.maxEntrySize()
                                + " 字节）: " + entryName);
                    }
                    if (totalSize > limits.maxTotalSize()) {
                        throw new IOException("zip 解压总大小超过上限（" + limits.maxTotalSize() + " 字节）");
                    }
                    out.write(buffer, 0, read);
                }
            }
            // 落盘前二次校验，避免遍历后父目录被替换为符号链接导致写到目标目录之外
            rejectSymbolicLinksOnPath(targetRoot, target);
            moveReplacing(temp, target);
            return totalSize;
        } finally {
            deleteQuietly(temp);
        }
    }

    private static void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * 校验已存在路径不是符号链接。
     */
    private static void rejectSymbolicLink(Path path, String message) throws IOException {
        if (Files.isSymbolicLink(path)) {
            throw new IOException(message + ": " + path);
        }
    }

    /**
     * 校验从目标根目录到条目目标路径（含已存在的每一级）都不是符号链接。
     */
    private static void rejectSymbolicLinksOnPath(Path targetRoot, Path target) throws IOException {
        Path current = targetRoot;
        for (Path component : targetRoot.relativize(target)) {
            current = current.resolve(component);
            if (Files.isSymbolicLink(current)) {
                throw new IOException("目标路径包含符号链接，拒绝解包: " + current);
            }
        }
    }

    private static boolean isSameFile(Path first, Path second) throws IOException {
        if (first.equals(second)) {
            return true;
        }
        return Files.exists(first) && Files.exists(second) && Files.isSameFile(first, second);
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 临时文件清理失败不应覆盖主流程的异常或结果
        }
    }
}
