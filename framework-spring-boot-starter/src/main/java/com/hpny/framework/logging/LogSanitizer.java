package com.hpny.framework.logging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.JsonSerializable;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.jsontype.TypeSerializer;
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
import java.util.ArrayDeque;
import java.util.Deque;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 日志脱敏与截断工具。
 *
 * <p>先按字段名对密码、令牌、密钥、手机号、身份证号、银行卡号等字段整值替换为
 * {@code "***"}，再截断超长 JSON。文件内容、字节数组、Servlet 请求/响应、
 * 输入输出流只记录类型或长度，不记录内容。字符串叶子值以及异常/HTTP 失败摘要还会
 * 通过 {@link #sanitizeText(String)} 识别并掩盖紧凑 JWT、Bearer 令牌、PEM 私钥及
 * {@code password=}/{@code token=} 等键值形式，避免参数名缺失或自由文本携带凭据时泄漏。</p>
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

    private static final Pattern PEM_PRIVATE_KEY_PATTERN = Pattern.compile(
            "-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\\s\\S]*?(?:-----END [A-Z0-9 ]*PRIVATE KEY-----|$)");
    private static final Pattern JWT_PATTERN = Pattern.compile(
            "eyJ[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*");
    private static final Pattern BEARER_TOKEN_PATTERN = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_-])(bearer)\\s+[A-Za-z0-9._~+/=-]{8,}");
    private static final Pattern SENSITIVE_KEY_VALUE_PATTERN = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_-])([\"']?[A-Za-z0-9_-]*(?:password|passwd|passcode|secret[-_]?key"
                    + "|access[-_]?key|private[-_]?key|api[-_]?key|client[-_]?secret|credential|secret"
                    + "|token|authorization|pwd)[\"']?\\s*[=:]\\s*)(\"?)((?:(?:bearer|basic)\\s+)?"
                    + "[^\\s&\"',;}\\]]+)");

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
     * 嵌套在 DTO/Map 中的字节数组、上传文件、Servlet 请求/响应、校验结果与输入输出流
     * 也不会被 Base64、展开或读取内容后写入日志。
     */
    private static ObjectMapper secureMapper(ObjectMapper source) {
        ObjectMapper copy = source.copy();
        SimpleModule module = new SimpleModule("framework-log-sanitizer");
        module.addSerializer(byte[].class, new JsonSerializer<byte[]>() {
            @Override
            public void serialize(byte[] value, JsonGenerator gen, SerializerProvider serializers)
                    throws IOException {
                writeSummary(gen, "byte[" + value.length + "]");
            }
        });
        module.addSerializer(MultipartFile.class, new JsonSerializer<MultipartFile>() {
            @Override
            public void serialize(MultipartFile value, JsonGenerator gen, SerializerProvider serializers)
                    throws IOException {
                writeSummary(gen, "MultipartFile{name=" + safeHeader(value.getOriginalFilename())
                        + ", size=" + value.getSize() + "}");
            }
        });
        addSummarySerializer(module, HttpServletRequest.class, "[HttpServletRequest]");
        addSummarySerializer(module, HttpServletResponse.class, "[HttpServletResponse]");
        addSummarySerializer(module, BindingResult.class, "[BindingResult]");
        addSummarySerializer(module, InputStream.class, "[stream]");
        addSummarySerializer(module, OutputStream.class, "[stream]");
        addSummarySerializer(module, Reader.class, "[stream]");
        addSummarySerializer(module, Writer.class, "[stream]");
        copy.registerModule(module);
        return copy;
    }

    /**
     * 嵌套在 DTO/Map 中的 Servlet 对象、校验结果与流同样只输出类型摘要，不展开内容。
     */
    private static <T> void addSummarySerializer(SimpleModule module, Class<T> type, String summary) {
        module.addSerializer(type, new JsonSerializer<T>() {
            @Override
            public void serialize(T value, JsonGenerator gen, SerializerProvider serializers)
                    throws IOException {
                writeSummary(gen, summary);
            }
        });
    }

    /**
     * 安全摘要（类型/长度/文件名）不是 String/CharSequence/Character 字段值，
     * 写出时不享受明文调试白名单，字段名敏感时仍按 "***" 脱敏。
     */
    private static void writeSummary(JsonGenerator gen, String summary) throws IOException {
        if (gen instanceof SanitizingJsonGenerator) {
            ((SanitizingJsonGenerator) gen).writeSafeSummary(summary);
        } else {
            gen.writeString(summary);
        }
    }

    /**
     * 将对象脱敏并序列化为 JSON 文本；序列化失败时降级为安全的字符串形式。
     *
     * <p>通过 {@link SanitizingJsonGenerator} 在单次序列化中直接按字段名脱敏，不再先
     * {@code valueToTree} 再 {@code writeValueAsString}；输出边写边截断，最终字符串长度不超过
     * {@code maxPayloadLength}（超长时追加截断标记），不会先在内存中生成完整 JSON。</p>
     */
    public String sanitize(Object value) {
        return sanitize(value, Collections.emptySet());
    }

    /**
     * 包内可见的受控明文重载：仅字段名精确匹配 {@code debugRawKeys} 且值为
     * String/CharSequence/Character 的字段输出明文，其余继续按字段名与内容模式脱敏。
     */
    String sanitize(Object value, Set<String> debugRawKeys) {
        if (value == null) {
            return "null";
        }
        String special = specialValue(value);
        if (special != null) {
            return quote(special);
        }
        Set<String> rawKeys = normalizeRawKeys(debugRawKeys);
        try {
            LimitedWriter writer = new LimitedWriter(maxPayloadLength);
            try (JsonGenerator rawGenerator = objectMapper.getFactory().createGenerator(writer)) {
                SanitizingJsonGenerator generator =
                        new SanitizingJsonGenerator(rawGenerator, objectMapper,
                                this::isSensitiveKey, this::sanitizeText, rawKeys);
                objectMapper.writeValue(generator, value);
                generator.flush();
            }
            return writer.content();
        } catch (Exception ex) {
            // 序列化失败时绝不能回退到 toString()，对象可能在其中暴露密码等敏感字段
            return quote("[serialize failed: " + value.getClass().getName() + "]");
        }
    }

    /**
     * 对方法参数数组逐个处理特殊对象后再整体脱敏，避免 MultipartFile 等对象被反射展开。
     * 没有参数名时退化为 JSON 数组形式。
     */
    public String sanitizeArguments(Object[] args) {
        return sanitizeArguments(args, Collections.emptySet());
    }

    String sanitizeArguments(Object[] args, Set<String> debugRawKeys) {
        if (args == null) {
            return "[]";
        }
        List<Object> prepared = new ArrayList<>(args.length);
        for (Object arg : args) {
            String special = arg == null ? null : specialValue(arg);
            prepared.add(special == null ? arg : new SafeSummary(special));
        }
        return sanitize(prepared, normalizeRawKeys(debugRawKeys));
    }

    /**
     * 按方法参数名输出命名 Map 后再整体脱敏，使名为 token/password 等参数的值即使不含
     * 可识别令牌格式也按字段名掩盖。参数名缺失时退回 {@link #sanitizeArguments(Object[])}；
     * 空参数名使用 {@code argN}，重复参数名追加序号以避免值互相覆盖。
     */
    public String sanitizeArguments(String[] names, Object[] args) {
        return sanitizeArguments(names, args, Collections.emptySet());
    }

    /**
     * 包内可见的受控明文重载：按参数名输出命名 Map 后交给
     * {@link #sanitize(Object, Set)} 脱敏，白名单只作用于精确匹配的字符串类型字段。
     */
    String sanitizeArguments(String[] names, Object[] args, Set<String> debugRawKeys) {
        if (args == null) {
            return "[]";
        }
        Set<String> rawKeys = normalizeRawKeys(debugRawKeys);
        if (names == null || names.length == 0) {
            return sanitizeArguments(args, rawKeys);
        }
        Map<String, Object> prepared = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String name = i < names.length ? names[i] : null;
            if (name == null || name.isBlank()) {
                name = "arg" + i;
            }
            String uniqueName = name;
            int suffix = 1;
            while (prepared.containsKey(uniqueName)) {
                uniqueName = name + "#" + suffix++;
            }
            Object arg = args[i];
            String special = arg == null ? null : specialValue(arg);
            prepared.put(uniqueName, special == null ? arg : new SafeSummary(special));
        }
        return sanitize(prepared, rawKeys);
    }

    /**
     * 对任意文本中的高置信度凭据模式脱敏：PEM 私钥块、紧凑 JWT、Bearer 令牌以及
     * {@code password=}/{@code token:}/{@code client_secret=} 等键值形式。普通短文本原样返回。
     */
    public String sanitizeText(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = PEM_PRIVATE_KEY_PATTERN.matcher(text)
                .replaceAll(Matcher.quoteReplacement(MASK));
        result = JWT_PATTERN.matcher(result).replaceAll(Matcher.quoteReplacement(MASK));
        result = replaceBearer(result);
        return replaceSensitiveKeyValues(result);
    }

    /**
     * 生成“消息已脱敏、堆栈保留”的异常副本，专供日志框架渲染堆栈使用。
     *
     * <p>把原始异常直接交给 logger（{@code log.error(msg, ex)}）时，SLF4J/Logback 会原样输出
     * 异常链上每一层的 {@code getMessage()}；而 JWT 解析异常、SQL 异常、上游 HTTP 异常的 message
     * 经常携带 token、连接串或请求体片段，等于脱敏在异常路径上被整体绕过。本方法返回的新异常
     * <b>不参与业务流</b>，仅用于写日志：消息经 {@link #sanitizeText(String)} 清洗，
     * cause 与 suppressed 递归处理，并沿用原始堆栈以便定位。</p>
     *
     * <p>递归深度上限 {@value #MAX_THROWABLE_DEPTH} 层、异常链去重，避免自引用 cause 造成死循环。</p>
     */
    public Throwable sanitizeThrowable(Throwable source) {
        if (source == null) {
            return null;
        }
        try {
            return sanitizeThrowable(source, new ArrayDeque<Throwable>(), 0);
        } catch (RuntimeException ex) {
            // 脱敏失败时绝不能退回原始异常（可能含敏感 message），降级为只含类名的占位异常
            return new SanitizedLogThrowable("[异常消息不可用: " + source.getClass().getName() + "]",
                    null, null);
        }
    }

    private Throwable sanitizeThrowable(Throwable source, Deque<Throwable> chain, int depth) {
        if (source == null) {
            return null;
        }
        if (depth > MAX_THROWABLE_DEPTH) {
            return new SanitizedLogThrowable("[异常链过深，已截断]", null, null);
        }
        for (Throwable seen : chain) {
            if (seen == source) {
                return new SanitizedLogThrowable("[异常链存在循环引用，已截断]", null, null);
            }
        }
        chain.push(source);
        try {
            String rawMessage = source.getMessage();
            String safeMessage = rawMessage == null
                    ? ""
                    : safeHeader(sanitizeText(rawMessage));
            Throwable safeCause = source.getCause() == null
                    ? null
                    : sanitizeThrowable(source.getCause(), chain, depth + 1);
            SanitizedLogThrowable copy = new SanitizedLogThrowable(safeMessage, safeCause, source);
            Throwable[] suppressed = source.getSuppressed();
            for (int i = 0; i < suppressed.length && i < MAX_SUPPRESSED_DEPTH; i++) {
                Throwable safeSuppressed = sanitizeThrowable(suppressed[i], chain, depth + 1);
                if (safeSuppressed != null) {
                    copy.addSuppressed(safeSuppressed);
                }
            }
            return copy;
        } finally {
            chain.pop();
        }
    }

    /** 异常链递归上限与 suppressed 上限，避免恶意异常图造成日志线程阻塞。 */
    private static final int MAX_THROWABLE_DEPTH = 16;
    private static final int MAX_SUPPRESSED_DEPTH = 8;

    /**
     * 仅用于日志的异常副本：保留原堆栈，但 {@code getMessage()} 返回已脱敏文本。
     *
     * <p>不复用原始异常类型，避免调用方按类型捕获日志异常；类名带 {@code SanitizedLog} 前缀，
     * 便于在日志中一眼看出这是脱敏后的诊断视图。</p>
     */
    public static final class SanitizedLogThrowable extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private SanitizedLogThrowable(String message, Throwable cause, Throwable original) {
            super(message);
            // 必须先 super(message) 再 initCause：Throwable(message, null) 会把 cause 标记为已初始化，
            // 导致后续无法写入真正的 cause，异常链在日志里会凭空消失。
            if (cause != null && cause != this) {
                initCause(cause);
            }
            if (original != null) {
                // 沿用原始堆栈，日志中的类/方法/行号保持不变
                setStackTrace(original.getStackTrace());
            }
        }

        @Override
        public String toString() {
            // 与 JDK 默认格式一致，但只输出已脱敏消息
            String message = getLocalizedMessage();
            String name = getClass().getName();
            return message == null || message.isEmpty() ? name : name + ": " + message;
        }
    }

    private String replaceBearer(String text) {
        Matcher matcher = BEARER_TOKEN_PATTERN.matcher(text);
        if (!matcher.find()) {
            return text;
        }
        StringBuilder result = new StringBuilder(text.length());
        do {
            matcher.appendReplacement(result,
                    Matcher.quoteReplacement(matcher.group(1) + " " + MASK));
        } while (matcher.find());
        matcher.appendTail(result);
        return result.toString();
    }

    private String replaceSensitiveKeyValues(String text) {
        Matcher matcher = SENSITIVE_KEY_VALUE_PATTERN.matcher(text);
        if (!matcher.find()) {
            return text;
        }
        StringBuilder result = new StringBuilder(text.length());
        do {
            matcher.appendReplacement(result,
                    Matcher.quoteReplacement(matcher.group(1) + matcher.group(2) + MASK));
        } while (matcher.find());
        matcher.appendTail(result);
        return result.toString();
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
                    masked.put(name, isSensitiveKey(name) ? MASK : sanitizeText(value));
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
                    result.append(sanitizeText(pair));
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
        if (isSensitiveNormalizedKey(normalized)) {
            return true;
        }
        // 兼容 user[password]、password[0]、user.password 这类嵌套参数名写法
        for (String segment : key.split("[\\[\\].]")) {
            String segmentNormalized = normalizeKey(segment);
            if (!segmentNormalized.isEmpty() && isSensitiveNormalizedKey(segmentNormalized)) {
                return true;
            }
        }
        return false;
    }

    private boolean isSensitiveNormalizedKey(String normalized) {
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
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isTextual()) {
            return TextNode.valueOf(sanitizeText(node.textValue()));
        }
        if (node.isValueNode()) {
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

    private static Set<String> normalizeRawKeys(Set<String> debugRawKeys) {
        if (debugRawKeys == null || debugRawKeys.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String key : debugRawKeys) {
            if (key == null) {
                continue;
            }
            String trimmed = key.trim();
            if (!trimmed.isEmpty()) {
                normalized.add(trimmed);
            }
        }
        if (normalized.isEmpty()) {
            return Collections.emptySet();
        }
        return Collections.unmodifiableSet(normalized);
    }

    private String quote(String value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
    }

    private String truncate(String json) {
        if (json.length() <= maxPayloadLength) {
            return json;
        }
        return json.substring(0, maxPayloadLength)
                + "...(truncated,total=" + json.length() + ")";
    }

    /**
     * 清洗日志字段：把 CR/LF 换成下划线、制表符换成空格，防止日志注入。
     *
     * <p>公开可见，供 starter 内其它包（如全局异常处理器）复用同一套清洗规则。</p>
     */
    public static String safeHeader(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('\r', '_').replace('\n', '_').replace('\t', ' ');
    }

    /** 仅用于在序列化前暂存安全摘要，序列化时走安全摘要写出路径而非明文白名单。 */
    private static final class SafeSummary implements JsonSerializable {
        private final String text;

        private SafeSummary(String text) {
            this.text = text;
        }

        @Override
        public void serialize(JsonGenerator gen, SerializerProvider serializers) throws IOException {
            writeSummary(gen, text);
        }

        @Override
        public void serializeWithType(JsonGenerator gen, SerializerProvider serializers,
                                       TypeSerializer typeSer) throws IOException {
            writeSummary(gen, text);
        }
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
