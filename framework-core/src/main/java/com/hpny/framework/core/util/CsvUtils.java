package com.hpny.framework.core.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PushbackReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 轻量 CSV 读写（UTF-8、RFC 4180 风格），服务于导出与导入场景，不引入第三方依赖。
 *
 * <p>写入时统一使用 CRLF 作为记录分隔符；字段包含逗号、双引号、CR 或 LF 时加双引号包裹，
 * 字段内的双引号写成 {@code ""}；{@code null} 与空字符串写成空字段。读取支持 CRLF、LF、CR 换行，
 * 支持带引号的多行字段与 {@code ""} 转义，自动忽略文件开头的 UTF-8 BOM。</p>
 *
 * <p>空行读取为空行（空列表）；单字段空行写成 {@code ""}，因此 {@code []} 与 {@code [""]} 可以区分。
 * 引号未闭合时抛出 {@link IOException}，不静默截断。</p>
 */
public final class CsvUtils {

    private CsvUtils() {
    }

    /**
     * 把行数据写入 CSV 文件（UTF-8），父目录不存在时自动创建；已存在则覆盖。
     *
     * @param path 目标文件
     * @param rows 行数据；字段可为 {@code null}（按空字段写出）
     * @throws IOException 写入失败
     */
    public static void write(Path path, Iterable<? extends List<String>> rows) throws IOException {
        Objects.requireNonNull(path, "path 不能为 null");
        Objects.requireNonNull(rows, "rows 不能为 null");
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            write(writer, rows);
        }
    }

    /**
     * 把行数据逐行写入 {@link Writer}（不关闭传入的 writer）。
     */
    public static void write(Writer writer, Iterable<? extends List<String>> rows) throws IOException {
        Objects.requireNonNull(writer, "writer 不能为 null");
        Objects.requireNonNull(rows, "rows 不能为 null");
        for (List<String> row : rows) {
            Objects.requireNonNull(row, "row 不能为 null");
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) {
                    writer.write(',');
                }
                writeField(writer, row.get(i), row.size() == 1);
            }
            writer.write("\r\n");
        }
        writer.flush();
    }

    private static void writeField(Writer writer, String value, boolean onlyFieldInRow) throws IOException {
        if (value == null) {
            if (onlyFieldInRow) {
                // 单字段行必须写成带引号的空字段，否则会退化成空行，读取时被当成空列表 []
                writer.write("\"\"");
            }
            return;
        }
        boolean needsQuote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0
                || (value.isEmpty() && onlyFieldInRow);
        if (!needsQuote) {
            writer.write(value);
            return;
        }
        writer.write('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '"') {
                writer.write('"');
            }
            writer.write(ch);
        }
        writer.write('"');
    }

    /**
     * 读取整个 CSV 文件（UTF-8）为行列表。
     */
    public static List<List<String>> read(Path path) throws IOException {
        Objects.requireNonNull(path, "path 不能为 null");
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return read(reader);
        }
    }

    /**
     * 读取整个 CSV 文本为行列表。
     */
    public static List<List<String>> read(Reader reader) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        read(reader, rows::add);
        return rows;
    }

    /**
     * 流式读取 CSV 文件（UTF-8），每读完一行就交给 {@code rowConsumer}，不把整个文件载入内存。
     */
    public static void read(Path path, Consumer<List<String>> rowConsumer) throws IOException {
        Objects.requireNonNull(path, "path 不能为 null");
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            read(reader, rowConsumer);
        }
    }

    /**
     * 流式读取 CSV 文本，每读完一行就交给 {@code rowConsumer}；不关闭传入的 reader。
     */
    public static void read(Reader reader, Consumer<List<String>> rowConsumer) throws IOException {
        Objects.requireNonNull(reader, "reader 不能为 null");
        Objects.requireNonNull(rowConsumer, "rowConsumer 不能为 null");
        PushbackReader in = new PushbackReader(
                reader instanceof BufferedReader ? reader : new BufferedReader(reader), 1);
        StringBuilder field = new StringBuilder();
        List<String> row = new ArrayList<>();
        boolean inQuotes = false;
        boolean fieldQuoted = false;
        boolean recordStarted = false;
        int ch = in.read();
        if (ch == '\uFEFF') {
            ch = in.read();
        }
        while (ch != -1) {
            char c = (char) ch;
            if (inQuotes) {
                if (c == '"') {
                    int next = in.read();
                    if (next == '"') {
                        field.append('"');
                        ch = in.read();
                    } else {
                        inQuotes = false;
                        ch = next;
                    }
                } else {
                    field.append(c);
                    ch = in.read();
                }
                continue;
            }
            if (c == '"' && field.length() == 0 && !fieldQuoted) {
                inQuotes = true;
                fieldQuoted = true;
                recordStarted = true;
                ch = in.read();
                continue;
            }
            if (c == ',') {
                row.add(field.toString());
                field.setLength(0);
                fieldQuoted = false;
                recordStarted = true;
                ch = in.read();
                continue;
            }
            if (c == '\r' || c == '\n') {
                if (c == '\r') {
                    int next = in.read();
                    if (next != '\n' && next != -1) {
                        in.unread(next);
                    }
                }
                if (recordStarted || fieldQuoted || !row.isEmpty() || field.length() > 0) {
                    row.add(field.toString());
                    rowConsumer.accept(row);
                    row = new ArrayList<>();
                } else {
                    rowConsumer.accept(new ArrayList<>());
                }
                field.setLength(0);
                fieldQuoted = false;
                recordStarted = false;
                ch = in.read();
                continue;
            }
            field.append(c);
            recordStarted = true;
            ch = in.read();
        }
        if (inQuotes) {
            throw new IOException("CSV 格式错误: 引号未闭合");
        }
        if (recordStarted || fieldQuoted || !row.isEmpty() || field.length() > 0) {
            row.add(field.toString());
            rowConsumer.accept(row);
        }
    }
}
