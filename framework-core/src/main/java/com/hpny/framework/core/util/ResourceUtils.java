package com.hpny.framework.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.Objects;

/**
 * classpath 资源读取。
 *
 * <p>用于读取随 jar 打包的模板、配置片段、静态文案等。查找顺序为：
 * 线程上下文 ClassLoader → 本类的 ClassLoader → 系统 ClassLoader，
 * 因此无论是普通应用、Spring Boot fat jar 还是被其他框架加载，都能找到资源。</p>
 *
 * <p>路径写法与 {@link Class#getResource} 略有不同：<b>不区分前导斜杠</b>，
 * {@code "templates/a.txt"} 与 {@code "/templates/a.txt"} 等价，避免最常见的写错。</p>
 */
public final class ResourceUtils {

    private ResourceUtils() {
    }

    /**
     * 判断 classpath 上是否存在该资源。
     *
     * @param classpath 资源路径，前导斜杠可有可无
     * @return 存在返回 {@code true}
     */
    public static boolean exists(String classpath) {
        return resolve(classpath) != null;
    }

    /**
     * 打开资源流。<b>调用方负责关闭</b>。
     *
     * @param classpath 资源路径，前导斜杠可有可无
     * @return 资源输入流
     * @throws IllegalArgumentException 资源不存在
     */
    public static InputStream openStream(String classpath) {
        URL url = resolve(classpath);
        if (url == null) {
            throw new IllegalArgumentException("classpath 上找不到资源: " + classpath);
        }
        try {
            return url.openStream();
        } catch (IOException ex) {
            throw new IllegalStateException("无法打开 classpath 资源: " + classpath, ex);
        }
    }

    /**
     * 读取资源全部字节。
     *
     * @param classpath 资源路径，前导斜杠可有可无
     * @return 资源内容
     * @throws IllegalArgumentException 资源不存在
     * @throws IllegalStateException    读取失败
     */
    public static byte[] readBytes(String classpath) {
        InputStream in = openStream(classpath);
        try {
            return IOUtils.readBytes(in);
        } catch (IOException ex) {
            throw new IllegalStateException("读取 classpath 资源失败: " + classpath, ex);
        } finally {
            IOUtils.closeQuietly(in);
        }
    }

    /**
     * 按 UTF-8 读取资源文本。
     *
     * @param classpath 资源路径，前导斜杠可有可无
     * @return 文本内容
     * @throws IllegalArgumentException 资源不存在
     * @throws IllegalStateException    读取失败
     */
    public static String readText(String classpath) {
        return new String(readBytes(classpath), java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * 取资源的 URI，便于交给其它 API（例如 {@code Files}、图片库）。
     *
     * @param classpath 资源路径，前导斜杠可有可无
     * @return 资源 URI
     * @throws IllegalArgumentException 资源不存在或 URI 不合法
     */
    public static URI toUri(String classpath) {
        URL url = resolve(classpath);
        if (url == null) {
            throw new IllegalArgumentException("classpath 上找不到资源: " + classpath);
        }
        try {
            return url.toURI();
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("资源路径不是合法 URI: " + classpath, ex);
        }
    }

    private static URL resolve(String classpath) {
        Objects.requireNonNull(classpath, "classpath 不能为 null");
        String normalized = classpath.startsWith("/") ? classpath.substring(1) : classpath;
        if (normalized.isEmpty()) {
            return null;
        }
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        if (contextLoader != null) {
            URL url = contextLoader.getResource(normalized);
            if (url != null) {
                return url;
            }
        }
        ClassLoader ownLoader = ResourceUtils.class.getClassLoader();
        if (ownLoader != null) {
            URL url = ownLoader.getResource(normalized);
            if (url != null) {
                return url;
            }
        }
        return ClassLoader.getSystemResource(normalized);
    }
}
