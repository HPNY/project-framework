package com.hpny.framework.core.util;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * 输入输出流的基础操作。
 *
 * <p>只覆盖业务服务里反复出现的几件事：流拷贝、整个读取、带上限的安全读取、UTF-8 文本读取、
 * 静默关闭。方法<b>默认不关闭</b>传入的流——流的归属始终是调用方，只有 {@link #closeQuietly} 例外。</p>
 *
 * <p><b>限长读取的意义</b>：业务服务经常需要把整个请求体或上游响应读进内存（校验、签名、转发）。
 * 若不设上限，一个超大请求就能把堆打爆。{@link #readBytes(InputStream, int)} 与
 * {@link #copy(InputStream, OutputStream, long)} 提供这层护栏。</p>
 */
public final class IOUtils {

    private static final int BUFFER_SIZE = 8192;

    private IOUtils() {
    }

    /**
     * 把输入流全部拷贝到输出流；两个流都不会被关闭。
     *
     * @param in  输入流，不能为 {@code null}
     * @param out 输出流，不能为 {@code null}
     * @return 实际拷贝的字节数
     * @throws IOException 读写失败
     */
    public static long copy(InputStream in, OutputStream out) throws IOException {
        Objects.requireNonNull(in, "in 不能为 null");
        Objects.requireNonNull(out, "out 不能为 null");
        byte[] buffer = new byte[BUFFER_SIZE];
        long total = 0L;
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            total += read;
        }
        return total;
    }

    /**
     * 把输入流拷贝到输出流，但<b>最多只拷贝 {@code limit} 字节</b>，拷贝完即停止。
     *
     * <p>用于"只关心前 N 个字节"的场景（例如读取文件头判断类型、截断日志载荷），
     * 而不是用它做大小校验——需要校验请用 {@link #readBytes(InputStream, int)}。</p>
     *
     * @param in    输入流，不能为 {@code null}
     * @param out   输出流，不能为 {@code null}
     * @param limit 最多拷贝的字节数，必须大于等于 0
     * @return 实际拷贝的字节数，不会超过 {@code limit}
     * @throws IOException 读写失败
     */
    public static long copy(InputStream in, OutputStream out, long limit) throws IOException {
        Objects.requireNonNull(in, "in 不能为 null");
        Objects.requireNonNull(out, "out 不能为 null");
        if (limit < 0) {
            throw new IllegalArgumentException("limit 不能为负数");
        }
        byte[] buffer = new byte[BUFFER_SIZE];
        long remaining = limit;
        while (remaining > 0) {
            int toRead = (int) Math.min(buffer.length, remaining);
            int read = in.read(buffer, 0, toRead);
            if (read == -1) {
                break;
            }
            out.write(buffer, 0, read);
            remaining -= read;
        }
        return limit - remaining;
    }

    /**
     * 把输入流全部读入字节数组。
     *
     * <p><b>会把整个输入载入内存</b>。读取不可信来源（请求体、上游响应、上传文件）时
     * 请改用 {@link #readBytes(InputStream, int)} 设置上限。</p>
     *
     * @param in 输入流，不能为 {@code null}
     * @return 读取到的全部字节
     * @throws IOException 读取失败
     */
    public static byte[] readBytes(InputStream in) throws IOException {
        Objects.requireNonNull(in, "in 不能为 null");
        ByteArrayOutputStream out = new ByteArrayOutputStream(BUFFER_SIZE);
        copy(in, out);
        return out.toByteArray();
    }

    /**
     * 把输入流读入字节数组，但内容超过 {@code maxBytes} 时立即失败。
     *
     * <p>这是防止超大输入打爆堆的护栏：读取过程中一旦累计超过上限就抛异常，
     * 不会继续把数据堆进内存。</p>
     *
     * @param in      输入流，不能为 {@code null}
     * @param maxBytes 允许的最大字节数，必须大于 0
     * @return 读取到的字节，长度不超过 {@code maxBytes}
     * @throws IllegalStateException 输入长度超过 {@code maxBytes}
     * @throws IOException           读取失败
     */
    public static byte[] readBytes(InputStream in, int maxBytes) throws IOException {
        Objects.requireNonNull(in, "in 不能为 null");
        if (maxBytes < 1) {
            throw new IllegalArgumentException("maxBytes 必须大于 0");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, BUFFER_SIZE));
        byte[] buffer = new byte[BUFFER_SIZE];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IllegalStateException(
                        "输入长度超过上限 " + maxBytes + " 字节（已读到 " + total + " 字节）");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    /**
     * 按 UTF-8 把输入流读成文本。
     *
     * @param in 输入流，不能为 {@code null}
     * @return 文本内容
     * @throws IOException 读取失败
     */
    public static String readText(InputStream in) throws IOException {
        return new String(readBytes(in), StandardCharsets.UTF_8);
    }

    /**
     * 静默关闭，忽略关闭过程中抛出的异常。
     *
     * <p>适用于"已经有一个异常需要抛出，关闭失败只是次要问题"的场景。
     * 常规代码请优先用 try-with-resources。</p>
     *
     * @param closeable 待关闭对象，可为 {@code null}
     */
    public static void closeQuietly(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
            // 关闭失败无法补救，且调用方通常已在处理其它异常
        }
    }
}
