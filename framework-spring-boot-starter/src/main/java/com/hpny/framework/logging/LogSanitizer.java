package com.hpny.framework.logging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.springframework.validation.BindingResult;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 日志脱敏与截断工具。
 *
 * <p>先按字段名对密码、令牌、密钥、手机号、身份证号、银行卡号等字段整值替换为
 * {@code "***"}，再截断超长 JSON。文件内容、字节数组、Servlet 请求/响应、
 * 输入输出流只记录类型或长度，不记录内容。</p>
 */
public class LogSanitizer {

    private static final String MASK = "***";
    private static final int MAX_DEPTH = 12;
    private static final int MAX_NODES = 5000;

    private static final Set<String> BUILTIN_EXACT_KEYS = new HashSet<>(Arrays.asList(
            "password", "passwd", "pwd", "passcode", "oldpassword", "newpassword",
            "confirmpassword", "passwordconfirm",
            "token", "accesstoken", "refreshtoken", "authorization",
            "credential", "credentials", "secret", "appsecret",
            "secretkey", "secretkeys", "accesskey", "accesskeys",
            "privatekey", "privatekeys", "apikey", "apikeys",
            "idcard", "idcardno", "idnumber", "idno", "mobile", "phone", "phonenumber",
            "bankcard", "bankcardno", "cardno", "cvv", "cvv2", "cvc",
            "pin", "pincode", "smscode", "verifycode", "verificationcode",
            "captcha", "captchacode", "otp"
    ));

    private static final String[] BUILTIN_SENSITIVE_SUFFIXES = {
            "password", "passwd", "pwd", "secret", "token", "authorization",
            "idcard", "idnumber", "bankcard", "mobile", "phone", "signature",
            "passcode", "secretkey", "accesskey", "privatekey", "apikey"
    };

    private final ObjectMapper objectMapper;
    private final int maxPayloadLength;
    private final Set<String> extraSensitiveKeys;

    public LogSanitizer(ObjectMapper objectMapper, int maxPayloadLength,
                        List<String> extraSensitiveKeys) {
        this.objectMapper = secureMapper(objectMapper);
        if (maxPayloadLength <= 0) {
            throw new IllegalArgumentException("maxPayloadLength 必须大于 0");
        }
        this.maxPayloadLength = maxPayloadLength;
        Set<String> extras = new HashSet<>();
        if (extraSensitiveKeys != null) {
            for (String key : extraSensitiveKeys) {
                if (key != null) {
                    extras.add(normalizeKey(key));
                }
            }
        }
        this.extraSensitiveKeys = Collections.unmodifiableSet(extras);
    }

    /**
     * 复制调用方的 ObjectMapper，并注册只用于日志的序列化器：
     * 嵌套在 DTO/Map 中的字节数组与上传文件也不会被 Base64 或展开后写入日志。
     */
    private static ObjectMapper secureMapper(ObjectMapper source) {
        ObjectMapper copy = source.copy();
        SimpleModule module = new SimpleModule("framework-log-sanitizer");
        module.addSerializer(byte[].class, new JsonSerializer<byte[]>() {
            @Override
            public void serialize(byte[] value, JsonGenerator gen, SerializerProvider serializers)
                    throws IOException {
                gen.writeString("byte[" + value.length + "]");
            }
        });
        module.addSerializer(MultipartFile.class, new JsonSerializer<MultipartFile>() {
            @Override
            public void serialize(MultipartFile value, JsonGenerator gen, SerializerProvider serializers)
                    throws IOException {
                gen.writeString("MultipartFile{name=" + safeHeader(value.getOriginalFilename())
                        + ", size=" + value.getSize() + "}");
            }
        });
        copy.registerModule(module);
        return copy;
    }

    /**
     * 将对象脱敏并序列化为 JSON 文本；序列化失败时降级为安全的字符串形式。
     *
     * <p>通过 {@link SanitizingJsonGenerator} 在单次序列化中直接按字段名脱敏，不再先
     * {@code valueToTree} 再 {@code writeValueAsString}；输出边写边截断，最终字符串长度不超过
     * {@code maxPayloadLength}（超长时追加截断标记），不会先在内存中生成完整 JSON。</p>
     */
    public String sanitize(Object value) {
        if (value == null) {
            return "null";
        }
        String special = specialValue(value);
        if (special != null) {
            return quote(special);
        }
        try {
            LimitedWriter writer = new LimitedWriter(maxPayloadLength);
            try (JsonGenerator rawGenerator = objectMapper.getFactory().createGenerator(writer)) {
                SanitizingJsonGenerator generator =
                        new SanitizingJsonGenerator(rawGenerator, objectMapper, this::isSensitiveKey);
                objectMapper.writeValue(generator, value);
                generator.flush();
            }
            return writer.content();
        } catch (Exception ex) {
            return quote(truncateRaw(safeToString(value)));
        }
    }

    /**
     * 对方法参数数组逐个处理特殊对象后再整体脱敏，避免 MultipartFile 等对象被反射展开。
     */
    public String sanitizeArguments(Object[] args) {
        if (args == null) {
            return "[]";
        }
        List<Object> prepared = new ArrayList<>(args.length);
        for (Object arg : args) {
            String special = arg == null ? null : specialValue(arg);
            prepared.add(special == null ? arg : special);
        }
        return sanitize(prepared);
    }

    /**
     * 解析原始 JSON 文本并按字段名脱敏后重新序列化，供 HTTP 请求/响应体等文本日志复用。
     *
     * <p>与 {@link #sanitize(Object)} 不同，这里把入参当作 JSON 文本解析而不是字符串值；
     * 解析失败时不会输出原文，只返回固定占位符，避免把可能含敏感字段的坏 JSON 直接写进日志。</p>
     */
    public String sanitizeJson(String json) {
        if (json == null) {
            return "null";
        }
        try {
            JsonNode tree = objectMapper.readTree(json);
            if (tree == null || tree.isMissingNode()) {
                return "null";
            }
            tree = mask(tree, 0, new int[]{0});
            return truncate(objectMapper.writeValueAsString(tree));
        } catch (Exception ex) {
            return "[unparseable json, length=" + json.length() + "]";
        }
    }

    /**
     * 解析 {@code application/x-www-form-urlencoded} 文本并按参数名脱敏，输出脱敏后的 JSON 对象。
     */
    public String sanitizeForm(String form) {
        if (form == null) {
            return "null";
        }
        try {
            Map<String, String> masked = new LinkedHashMap<>();
            if (!form.isEmpty()) {
                for (String pair : form.split("&", -1)) {
                    if (pair.isEmpty()) {
                        continue;
                    }
                    int eq = pair.indexOf('=');
                    String rawName = eq >= 0 ? pair.substring(0, eq) : pair;
                    String rawValue = eq >= 0 ? pair.substring(eq + 1) : "";
                    String name = URLDecoder.decode(rawName, StandardCharsets.UTF_8);
                    String value = URLDecoder.decode(rawValue, StandardCharsets.UTF_8);
                    masked.put(name, isSensitiveKey(name) ? MASK : value);
                }
            }
            return truncate(objectMapper.writeValueAsString(masked));
        } catch (Exception ex) {
            return "[unparseable form, length=" + form.length() + "]";
        }
    }

    /**
     * 对 URI 的原始 query 字符串按参数名脱敏；敏感参数的值整体替换为 {@code ***}，
     * 其它参数保持原样。无法解码时不输出原文。
     */
    public String sanitizeQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return "";
        }
        try {
            StringBuilder result = new StringBuilder();
            for (String pair : rawQuery.split("&", -1)) {
                if (pair.isEmpty()) {
                    continue;
                }
                int eq = pair.indexOf('=');
                String rawName = eq >= 0 ? pair.substring(0, eq) : pair;
                String name = URLDecoder.decode(rawName, StandardCharsets.UTF_8);
                if (result.length() > 0) {
                    result.append('&');
                }
                if (isSensitiveKey(name)) {
                    result.append(name).append('=').append(MASK);
                } else {
                    result.append(pair);
                }
            }
            return result.toString();
        } catch (Exception ex) {
            return "[unparseable query]";
        }
    }

    public boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = normalizeKey(key);
        if (BUILTIN_EXACT_KEYS.contains(normalized) || extraSensitiveKeys.contains(normalized)) {
            return true;
        }
        for (String suffix : BUILTIN_SENSITIVE_SUFFIXES) {
            if (normalized.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private JsonNode mask(JsonNode node, int depth, int[] nodeCount) {
        if (node == null || node.isNull() || node.isValueNode()) {
            return node;
        }
        if (depth > MAX_DEPTH) {
            return TextNode.valueOf("[max-depth]");
        }
        if (++nodeCount[0] > MAX_NODES) {
            return TextNode.valueOf("[max-nodes]");
        }
        if (node.isObject()) {
            ObjectNode objectNode = (ObjectNode) node;
            List<String> fields = new ArrayList<>();
            Iterator<String> fieldNames = objectNode.fieldNames();
            while (fieldNames.hasNext()) {
                fields.add(fieldNames.next());
            }
            for (String field : fields) {
                if (isSensitiveKey(field)) {
                    objectNode.put(field, MASK);
                } else {
                    objectNode.set(field, mask(objectNode.get(field), depth + 1, nodeCount));
                }
            }
            return objectNode;
        }
        if (node.isArray()) {
            ArrayNode arrayNode = (ArrayNode) node;
            for (int i = 0; i < arrayNode.size(); i++) {
                arrayNode.set(i, mask(arrayNode.get(i), depth + 1, nodeCount));
            }
            return arrayNode;
        }
        return node;
    }

    private String specialValue(Object value) {
        if (value instanceof byte[]) {
            return "byte[" + ((byte[]) value).length + "]";
        }
        if (value instanceof MultipartFile) {
            MultipartFile file = (MultipartFile) value;
            return "MultipartFile{name=" + safeHeader(file.getOriginalFilename())
                    + ", size=" + file.getSize() + "}";
        }
        if (value instanceof HttpServletRequest) {
            return "[HttpServletRequest]";
        }
        if (value instanceof HttpServletResponse) {
            return "[HttpServletResponse]";
        }
        if (value instanceof BindingResult) {
            return "[BindingResult]";
        }
        if (value instanceof InputStream || value instanceof OutputStream
                || value instanceof Reader || value instanceof Writer) {
            return "[stream]";
        }
        if (value instanceof Map) {
            return null;
        }
        return null;
    }

    private String normalizeKey(String key) {
        return key.replace("_", "").replace("-", "").trim().toLowerCase(Locale.ROOT);
    }

    private String quote(String value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
    }

    private String safeToString(Object value) {
        try {
            return String.valueOf(value);
        } catch (Exception ex) {
            return "[toString failed]";
        }
    }

    private String truncateRaw(String text) {
        if (text == null) {
            return "null";
        }
        return text.length() > maxPayloadLength ? text.substring(0, maxPayloadLength) + "..." : text;
    }

    private String truncate(String json) {
        if (json.length() <= maxPayloadLength) {
            return json;
        }
        return json.substring(0, maxPayloadLength)
                + "...(truncated,total=" + json.length() + ")";
    }

    static String safeHeader(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('\r', '_').replace('\n', '_').replace('\t', ' ');
    }

    /**
     * 只保留前 {@code limit} 个字符、但持续统计总长度的 Writer；输出结束时再拼截断标记，
     * 避免完整 JSON 字符串先进入内存。
     */
    private static final class LimitedWriter extends Writer {
        private final int limit;
        private final StringBuilder buffer = new StringBuilder();
        private long total;

        LimitedWriter(int limit) {
            this.limit = limit;
        }

        @Override
        public void write(char[] cbuf, int off, int len) {
            if (len <= 0) {
                return;
            }
            total += len;
            int room = limit - buffer.length();
            if (room > 0) {
                buffer.append(cbuf, off, Math.min(room, len));
            }
        }

        @Override
        public void write(String str, int off, int len) {
            if (len <= 0) {
                return;
            }
            total += len;
            int room = limit - buffer.length();
            if (room > 0) {
                buffer.append(str, off, off + Math.min(room, len));
            }
        }

        @Override
        public void flush() {
            // 内存缓冲无需刷新
        }

        @Override
        public void close() {
            // 内存缓冲无需关闭
        }

        String content() {
            String text = buffer.toString();
            return total <= limit ? text : text + "...(truncated,total=" + total + ")";
        }
    }
}
