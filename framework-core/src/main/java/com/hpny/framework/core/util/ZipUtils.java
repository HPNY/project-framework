package com.hpny.framework.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
 * <p>压缩按目录递归写入条目；解包时拒绝任何解析后落在目标目录之外的条目（Zip Slip 防护），
 * 并拒绝绝对路径。文件内容通过流复制，不会整包载入内存。</p>
 */
public final class ZipUtils {

    private ZipUtils() {
    }

    /**
     * 把目录递归压缩为 zip 文件（UTF-8 条目名）；已存在则覆盖。
     *
     * <p>如果 {@code zipFile} 位于 {@code sourceDirectory} 内，会跳过自身，避免把正在写的压缩包打进去。</p>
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
                if (path.equals(sourceRoot) || path.equals(zipAbsolute)) {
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
     * 把 zip 文件流式解包到目标目录；已存在文件会被覆盖。
     *
     * @param zipFile         源 zip 文件
     * @param targetDirectory 目标目录，不存在时自动创建
     * @throws IOException 读取失败，或 zip 条目解析后位于目标目录之外
     */
    public static void unzip(Path zipFile, Path targetDirectory) throws IOException {
        Objects.requireNonNull(zipFile, "zipFile 不能为 null");
        Objects.requireNonNull(targetDirectory, "targetDirectory 不能为 null");
        Path targetRoot = targetDirectory.toAbsolutePath().normalize();
        Files.createDirectories(targetRoot);
        try (InputStream fileIn = Files.newInputStream(zipFile);
             ZipInputStream in = new ZipInputStream(fileIn, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (name.isEmpty()) {
                    in.closeEntry();
                    continue;
                }
                Path target = targetRoot.resolve(name).normalize();
                if (!target.startsWith(targetRoot)) {
                    throw new IOException("非法的 zip 条目路径（Zip Slip）: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
                in.closeEntry();
            }
        }
    }
}
