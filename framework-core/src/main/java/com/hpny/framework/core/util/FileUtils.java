package com.hpny.framework.core.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;

/**
 * 文件读写与 Base64 编解码。
 *
 * <p>只覆盖业务服务里最常见的几件事：按字节/文本读写、转 Base64、把 Base64 还原成文件或字节。
 * 全部基于 {@link Files} 与 {@link Base64}（JDK 自带的 {@code java.util.Base64}），
 * <b>不使用</b> {@code sun.misc.BASE64Encoder} / {@code BASE64Decoder}——那是 JDK 内部 API，
 * 自 JDK 9 起已被移除，在 JDK 17 上根本无法编译。</p>
 *
 * <p>读取方法会把整个文件载入内存，适用于配置、图片、小报表这类文件；
 * 大文件请直接用 {@link Files#newInputStream(Path, java.nio.file.OpenOption...)} 流式处理。</p>
 */
public final class FileUtils {

    private FileUtils() {
    }

    /**
     * 读取文件全部字节。
     *
     * @param path 文件路径，不能为 {@code null}
     * @return 文件内容
     * @throws IOException 读取失败
     */
    public static byte[] readBytes(Path path) throws IOException {
        Objects.requireNonNull(path, "path 不能为 null");
        return Files.readAllBytes(path);
    }

    /**
     * 按 UTF-8 读取文本文件。
     *
     * @param path 文件路径，不能为 {@code null}
     * @return 文件内容
     * @throws IOException 读取失败
     */
    public static String readText(Path path) throws IOException {
        Objects.requireNonNull(path, "path 不能为 null");
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    /**
     * 写入字节；父目录不存在时自动创建，已存在则覆盖。
     *
     * @param path 目标路径，不能为 {@code null}
     * @param data 内容，不能为 {@code null}
     * @return 实际写入的路径
     * @throws IOException 写入失败
     */
    public static Path writeBytes(Path path, byte[] data) throws IOException {
        Objects.requireNonNull(path, "path 不能为 null");
        Objects.requireNonNull(data, "data 不能为 null");
        createParentIfNeeded(path);
        Files.write(path, data);
        return path;
    }

    /**
     * 按 UTF-8 写入文本；父目录不存在时自动创建，已存在则覆盖。
     *
     * @param path 目标路径，不能为 {@code null}
     * @param text 内容，不能为 {@code null}
     * @return 实际写入的路径
     * @throws IOException 写入失败
     */
    public static Path writeText(Path path, String text) throws IOException {
        Objects.requireNonNull(text, "text 不能为 null");
        return writeBytes(path, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 把字节编码成标准 Base64（不带换行）。
     *
     * @param data 原始字节，不能为 {@code null}
     * @return Base64 文本
     */
    public static String toBase64(byte[] data) {
        Objects.requireNonNull(data, "data 不能为 null");
        return Base64.getEncoder().encodeToString(data);
    }

    /**
     * 把文件内容编码成标准 Base64。
     *
     * @param path 文件路径，不能为 {@code null}
     * @return Base64 文本
     * @throws IOException 读取失败
     */
    public static String toBase64(Path path) throws IOException {
        return toBase64(readBytes(path));
    }

    /**
     * 解码标准 Base64 文本，容忍首尾空白。
     *
     * @param base64 Base64 文本，不能为 {@code null}
     * @return 原始字节
     * @throws IllegalArgumentException 不是合法的 Base64
     */
    public static byte[] fromBase64(String base64) {
        Objects.requireNonNull(base64, "base64 不能为 null");
        try {
            return Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("不是合法的 Base64 文本", ex);
        }
    }

    /**
     * 把 Base64 文本解码后写入文件；父目录不存在时自动创建。
     *
     * @param base64 Base64 文本，不能为 {@code null}
     * @param target 目标文件路径，不能为 {@code null}
     * @return 实际写入的路径
     * @throws IOException 写入失败
     */
    public static Path fromBase64ToFile(String base64, Path target) throws IOException {
        return writeBytes(target, fromBase64(base64));
    }

    /**
     * 把字节数格式化成便于阅读的形式，例如 {@code 1.5 MB}；负数按 0 处理。
     *
     * @param bytes 字节数
     * @return 人类可读的大小
     */
    public static String humanReadableSize(long bytes) {
        long value = Math.max(bytes, 0L);
        if (value < 1024L) {
            return value + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB"};
        double size = value;
        int unitIndex = -1;
        while (size >= 1024.0 && unitIndex < units.length - 1) {
            size /= 1024.0;
            unitIndex++;
        }
        return String.format(Locale.ROOT, "%.1f %s", size, units[unitIndex]);
    }

    private static void createParentIfNeeded(Path path) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }
}
