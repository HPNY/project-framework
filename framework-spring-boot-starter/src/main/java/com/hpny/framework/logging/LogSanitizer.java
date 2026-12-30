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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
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
            JsonNode tree = objectMapper.valueToTree(value);
            tree = mask(tree, 0, new int[]{0});
            return truncate(objectMapper.writeValueAsString(tree));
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
}
