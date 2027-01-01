package com.hpny.framework.logging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogSanitizerTest {

    private static final String JWT = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9."
            + "eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkpvaG4gRG9lIn0."
            + "SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final LogSanitizer sanitizer = new LogSanitizer(objectMapper, 2048, Collections.singletonList("medicalRecordNo"));

    @Test
    void masksSensitiveFieldsRecursivelyAndCaseInsensitively() {
        Map<String, Object> inner = new HashMap<>();
        inner.put("newPassword", "P@ssw0rd!");
        inner.put("idCard", "11010519491231002X");
        inner.put("phone", "13800000000");
        Map<String, Object> body = new HashMap<>();
        body.put("username", "alice");
        body.put("Authorization", "Bearer top-secret-token");
        body.put("clientSecret", "s3cr3t");
        body.put("nested", inner);
        body.put("items", Arrays.asList(
                Collections.singletonMap("access_token", "token-in-list"),
                Collections.singletonMap("name", "visible")));

        String result = sanitizer.sanitize(body);

        assertTrue(result.contains("\"username\":\"alice\""));
        assertTrue(result.contains("\"nested\""));
        assertTrue(result.contains("\"items\""));
        assertTrue(result.contains("\"name\":\"visible\""));
        assertTrue(result.contains("\"***\""));
        assertFalse(result.contains("P@ssw0rd!"));
        assertFalse(result.contains("11010519491231002X"));
        assertFalse(result.contains("13800000000"));
        assertFalse(result.contains("top-secret-token"));
        assertFalse(result.contains("s3cr3t"));
        assertFalse(result.contains("token-in-list"));
    }

    @Test
    void supportsExtraSensitiveKeysAndNormalDoesNotExposeFullValues() {
        assertTrue(sanitizer.isSensitiveKey("medical_record_no"));
        assertTrue(sanitizer.isSensitiveKey("Refresh-Token"));
        assertFalse(sanitizer.isSensitiveKey("username"));
        assertEquals("{\"medicalRecordNo\":\"***\"}",
                sanitizer.sanitize(Collections.singletonMap("medicalRecordNo", "MR-123456")));
    }

    @Test
    void coversApiKeyOtpAndCredentialStyleFields() {
        Map<String, Object> body = new HashMap<>();
        body.put("secretKey", "sk-live-1");
        body.put("accessKey", "ak-live-2");
        body.put("secret_key", "sk-live-3");
        body.put("apiKey", "api-live-4");
        body.put("privateKey", "pk-live-5");
        body.put("smsCode", "111111");
        body.put("verifyCode", "222222");
        body.put("otp", "333333");
        body.put("pinCode", "4444");
        body.put("cvv2", "555");
        body.put("passwordConfirm", "P@ssw0rd!");

        String result = sanitizer.sanitize(body);

        // SECURITY.md 明确要求保护 accessKey / secretKey，这里逐项回归。
        for (String leaked : Arrays.asList("sk-live-1", "ak-live-2", "sk-live-3", "api-live-4",
                "pk-live-5", "111111", "222222", "333333", "4444", "P@ssw0rd!")) {
            assertFalse(result.contains(leaked), "不应出现明文凭据: " + leaked);
        }
        assertFalse(result.contains("555"));
    }

    @Test
    void truncatesLongPayloadAndKeepsMarkers() {
        LogSanitizer small = new LogSanitizer(objectMapper, 64, Collections.emptyList());
        String result = small.sanitize(Collections.singletonMap("text",
                "123456789012345678901234567890123456789012345678901234567890"));
        assertTrue(result.length() > 64);
        assertTrue(result.contains("...(truncated,total="));
        assertFalse(result.contains("123456789012345678901234567890123456789012345678901234567890"));
    }

    @Test
    void handlesBinaryAndMultipartValuesWithoutContents() {
        Map<String, Object> body = new HashMap<>();
        body.put("fileBytes", "SECRET-BYTES".getBytes(StandardCharsets.UTF_8));
        assertEquals("{\"fileBytes\":\"byte[12]\"}", sanitizer.sanitize(body));

        MockMultipartFile file = new MockMultipartFile("file", "report.pdf",
                "application/pdf", "SECRET-FILE-CONTENT".getBytes(StandardCharsets.UTF_8));
        String summary = sanitizer.sanitize(file);
        assertTrue(summary.contains("MultipartFile{name=report.pdf, size=19}"));
        assertFalse(summary.contains("SECRET-FILE-CONTENT"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer should-not-appear");
        String arguments = sanitizer.sanitizeArguments(new Object[]{request, file});
        assertTrue(arguments.contains("[HttpServletRequest]"));
        assertTrue(arguments.contains("MultipartFile{name=report.pdf, size=19}"));
        assertFalse(arguments.contains("should-not-appear"));
        assertFalse(arguments.contains("SECRET-FILE-CONTENT"));
    }

    @Test
    void sanitizeJsonParsesAndMasksNestedFieldsWithoutLeakingRawText() {
        String json = "{\"username\":\"alice\",\"password\":\"raw-secret\","
                + "\"nested\":{\"accessToken\":\"tok-123\",\"note\":\"ok\"}}";

        String result = sanitizer.sanitizeJson(json);

        assertTrue(result.contains("\"username\":\"alice\""));
        assertTrue(result.contains("\"password\":\"***\""));
        assertTrue(result.contains("\"accessToken\":\"***\""));
        assertTrue(result.contains("\"note\":\"ok\""));
        assertFalse(result.contains("raw-secret"));
        assertFalse(result.contains("tok-123"));

        String broken = sanitizer.sanitizeJson("{\"password\":\"broken-secret\"");
        assertTrue(broken.startsWith("[unparseable json, length="));
        assertFalse(broken.contains("broken-secret"));
    }

    @Test
    void sanitizeFormAndQueryMaskSensitiveParameters() {
        String form = "username=alice&password=p%40ss&token=abc&remark=hello+world";

        String formResult = sanitizer.sanitizeForm(form);

        assertTrue(formResult.contains("\"username\":\"alice\""));
        assertTrue(formResult.contains("\"password\":\"***\""));
        assertTrue(formResult.contains("\"token\":\"***\""));
        assertTrue(formResult.contains("\"remark\":\"hello world\""));
        assertFalse(formResult.contains("p@ss"));
        assertFalse(formResult.contains("abc"));

        String query = sanitizer.sanitizeQuery("token=abc&name=alice&access_token=xyz&password");
        assertEquals("token=***&name=alice&access_token=***&password=***", query);
        assertFalse(query.contains("abc"));
        assertFalse(query.contains("xyz"));

        String broken = sanitizer.sanitizeQuery("bad%ZZname=value");
        assertEquals("[unparseable query]", broken);
        // 参数名敏感时不解码值，即使值本身编码非法也直接掩盖
        assertEquals("token=***", sanitizer.sanitizeQuery("token=%E0%A4%A"));
    }

    @Test
    void masksWholeSensitiveObjectOrArrayAndSinglePassOutput() {
        Map<String, Object> holder = new HashMap<>();
        holder.put("inner", "secret-value");
        Map<String, Object> body = new HashMap<>();
        body.put("password", holder);
        body.put("token", Arrays.asList("t1", "t2"));
        body.put("name", "alice");

        String result = sanitizer.sanitize(body);

        assertTrue(result.contains("\"password\":\"***\""), result);
        assertTrue(result.contains("\"token\":\"***\""), result);
        assertTrue(result.contains("\"name\":\"alice\""), result);
        assertFalse(result.contains("secret-value"));
        assertFalse(result.contains("t1"));
        assertFalse(result.contains("t2"));
    }

    @Test
    void truncatesFinalOutputByCharactersNotOnlyNodeCount() {
        LogSanitizer small = new LogSanitizer(objectMapper, 64, Collections.emptyList());

        String result = small.sanitize(Collections.singletonMap("text", "x".repeat(10000)));

        assertTrue(result.contains("...(truncated,total="));
        assertTrue(result.length() < 130, "输出应被限制在 maxPayloadLength 附近: " + result.length());
        assertFalse(result.contains("x".repeat(100)));
    }

    @Test
    void replacesTooDeeplyNestedSubtreeWithMarker() {
        Object nested = "leaf";
        for (int i = 0; i < 14; i++) {
            Map<String, Object> level = new HashMap<>();
            level.put("level", nested);
            nested = level;
        }

        String result = sanitizer.sanitize(nested);

        assertTrue(result.contains("[max-depth]"), result);
    }

    @Test
    void sanitizeFailureFallbackNeverLeaksRawToString() {
        String result = sanitizer.sanitize(new LeakyValue());

        assertTrue(result.contains("serialize failed"), result);
        assertFalse(result.contains("raw-password-value"), result);
        assertTrue(result.startsWith("\""), result);
    }

    @Test
    void nestedServletObjectsAndStreamsAreSummarized() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer nested-header-secret");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("request", request);
        body.put("response", new MockHttpServletResponse());
        body.put("input", new ByteArrayInputStream("STREAM-SECRET".getBytes(StandardCharsets.UTF_8)));
        body.put("output", new ByteArrayOutputStream());
        body.put("reader", new StringReader("STREAM-SECRET"));
        body.put("writer", new StringWriter());

        String result = sanitizer.sanitize(body);

        assertEquals("{\"request\":\"[HttpServletRequest]\",\"response\":\"[HttpServletResponse]\","
                + "\"input\":\"[stream]\",\"output\":\"[stream]\","
                + "\"reader\":\"[stream]\",\"writer\":\"[stream]\"}", result);
        assertFalse(result.contains("nested-header-secret"), result);
        assertFalse(result.contains("STREAM-SECRET"), result);
    }

    @Test
    void handlesNullAndEmptyInputs() {
        assertEquals("null", sanitizer.sanitize(null));
        assertEquals("[]", sanitizer.sanitizeArguments(null));
        assertEquals("null", sanitizer.sanitizeJson(null));
        assertEquals("null", sanitizer.sanitizeForm(null));
        assertEquals("{}", sanitizer.sanitizeForm(""));
        assertEquals("", sanitizer.sanitizeQuery(null));
        assertEquals("", sanitizer.sanitizeQuery(""));
    }

    @Test
    void malformedFormValueReturnsPlaceholderWithoutRawContent() {
        String result = sanitizer.sanitizeForm("token=form-secret-value&note=%ZZ");

        assertTrue(result.startsWith("[unparseable form, length="), result);
        assertFalse(result.contains("form-secret-value"), result);
    }

    @Test
    void sanitizeJsonAppliesDepthAndNodeLimits() {
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 14; i++) {
            deep.append('[');
        }
        for (int i = 0; i < 14; i++) {
            deep.append(']');
        }
        assertTrue(sanitizer.sanitizeJson(deep.toString()).contains("[max-depth]"));

        LogSanitizer large = new LogSanitizer(objectMapper, 30_000, Collections.emptyList());
        StringBuilder wide = new StringBuilder("[");
        for (int i = 0; i < 6000; i++) {
            if (i > 0) {
                wide.append(',');
            }
            wide.append("[]");
        }
        wide.append(']');
        assertTrue(large.sanitizeJson(wide.toString()).contains("[max-nodes]"));
    }

    @Test
    void sanitizeAppliesNodeLimitForLargeContainerTrees() {
        LogSanitizer large = new LogSanitizer(objectMapper, 30_000, Collections.emptyList());
        List<Object> wide = new ArrayList<>();
        for (int i = 0; i < 6000; i++) {
            wide.add(new ArrayList<>());
        }

        String result = large.sanitize(wide);

        assertTrue(result.contains("[max-nodes]"), result);
    }

    @Test
    void rejectsNonPositiveMaxPayloadLengthAndIgnoresNullExtraKeys() {
        assertThrows(IllegalArgumentException.class,
                () -> new LogSanitizer(objectMapper, 0, Collections.emptyList()));
        LogSanitizer withNullKey = new LogSanitizer(objectMapper, 64, Arrays.asList(null, "customNo"));
        assertTrue(withNullKey.isSensitiveKey("customNo"));
        assertFalse(withNullKey.isSensitiveKey("username"));
    }

    @Test
    void masksBracketAndDotNestedSensitiveParameterNames() {
        assertEquals("{\"user[password]\":\"***\",\"password[0]\":\"***\",\"name\":\"alice\"}",
                sanitizer.sanitizeForm("user[password]=p1&password[0]=p2&name=alice"));
        assertEquals("user[password]=***&password[0]=***&token[]=***&name=alice",
                sanitizer.sanitizeQuery("user[password]=s1&password[0]=s2&token[]=s3&name=alice"));
        assertTrue(sanitizer.isSensitiveKey("user[password]"));
        assertTrue(sanitizer.isSensitiveKey("password[0]"));
        assertTrue(sanitizer.isSensitiveKey("login.token.value"));
        assertFalse(sanitizer.isSensitiveKey("passwordPolicy"));
    }

    @Test
    void sanitizeTextMasksHighConfidenceCredentialPatternsButKeepsPlainText() {
        String pem = "-----BEGIN RSA PRIVATE KEY-----\n"
                + "MIIEowIBAAKCAQEAsecretkeymaterial\n"
                + "-----END RSA PRIVATE KEY-----";
        String text = "login failed for alice, Authorization: Bearer bearer-secret-123456"
                + " token=raw-token-123 password=p@ssw0rd client_secret=cs-secret-999"
                + " jwt=" + JWT + " key=" + pem + " end";

        String result = sanitizer.sanitizeText(text);

        for (String leaked : Arrays.asList(JWT, "bearer-secret-123456", "raw-token-123",
                "p@ssw0rd", "cs-secret-999", "secretkeymaterial", "BEGIN RSA PRIVATE KEY")) {
            assertFalse(result.contains(leaked), "不应出现明文凭据: " + leaked + " -> " + result);
        }
        assertTrue(result.contains("login failed for alice"), result);
        assertTrue(result.contains("end"), result);
        assertTrue(result.contains("***"), result);

        assertEquals("普通短文本，orderId=12345 登录成功",
                sanitizer.sanitizeText("普通短文本，orderId=12345 登录成功"));
        assertEquals("hello world", sanitizer.sanitizeText("hello world"));
        assertNull(sanitizer.sanitizeText(null));
        assertEquals("", sanitizer.sanitizeText(""));
    }

    @Test
    void sanitizeMasksCredentialPatternsInsideStringLeafValues() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("note", "Authorization: Bearer bearer-secret-123456");
        body.put("comment", JWT);
        body.put("token", "plain-token-123");
        body.put("username", "alice");

        String result = sanitizer.sanitize(body);

        assertTrue(result.contains("\"username\":\"alice\""), result);
        assertTrue(result.contains("\"token\":\"***\""), result);
        assertTrue(result.contains("\"note\":\"Authorization: ***\""), result);
        assertFalse(result.contains(JWT), result);
        assertFalse(result.contains("bearer-secret-123456"), result);
        assertFalse(result.contains("plain-token-123"), result);
    }

    @Test
    void sanitizeJsonFormAndQueryMaskCredentialPatternsInNonSensitiveFields() {
        String json = "{\"username\":\"alice\",\"note\":\"Bearer bearer-secret-123456\","
                + "\"raw\":\"" + JWT + "\"}";
        String jsonResult = sanitizer.sanitizeJson(json);
        assertTrue(jsonResult.contains("\"username\":\"alice\""), jsonResult);
        assertTrue(jsonResult.contains("\"note\":\"Bearer ***\""), jsonResult);
        assertFalse(jsonResult.contains(JWT), jsonResult);
        assertFalse(jsonResult.contains("bearer-secret-123456"), jsonResult);

        String formResult = sanitizer.sanitizeForm(
                "username=alice&note=token%3Dform-secret-123&remark=Bearer%20bearer-secret-123456");
        assertTrue(formResult.contains("\"username\":\"alice\""), formResult);
        assertTrue(formResult.contains("\"note\":\"token=***\""), formResult);
        assertTrue(formResult.contains("\"remark\":\"Bearer ***\""), formResult);
        assertFalse(formResult.contains("form-secret-123"), formResult);
        assertFalse(formResult.contains("bearer-secret-123456"), formResult);

        String query = sanitizer.sanitizeQuery("name=alice&note=token=query-secret-123");
        assertEquals("name=alice&note=token=***", query);
        assertFalse(query.contains("query-secret-123"), query);
    }

    @Test
    void sanitizeArgumentsWithNamesMasksByNameAndKeepsLegacyArrayOverload() {
        String named = sanitizer.sanitizeArguments(
                new String[]{"token", "note", "password", "user"},
                new Object[]{"plain-token-123", "Bearer bearer-secret-123456", JWT, "alice"});

        assertTrue(named.startsWith("{"), named);
        assertTrue(named.contains("\"token\":\"***\""), named);
        assertTrue(named.contains("\"note\":\"Bearer ***\""), named);
        assertTrue(named.contains("\"password\":\"***\""), named);
        assertTrue(named.contains("\"user\":\"alice\""), named);
        assertFalse(named.contains("plain-token-123"), named);
        assertFalse(named.contains("bearer-secret-123456"), named);
        assertFalse(named.contains(JWT), named);

        // 无参数名时保留旧数组行为，并对字符串叶子做内容脱敏
        String legacy = sanitizer.sanitizeArguments(new Object[]{"alice", JWT});
        assertTrue(legacy.startsWith("["), legacy);
        assertTrue(legacy.contains("\"alice\""), legacy);
        assertFalse(legacy.contains(JWT), legacy);
        assertEquals("[]", sanitizer.sanitizeArguments(new String[0], new Object[0]));
        assertEquals("[]", sanitizer.sanitizeArguments((String[]) null, (Object[]) null));

        // 缺失/重复/空参数名按 argN 与序号回退，值不互相覆盖
        String fallback = sanitizer.sanitizeArguments(
                new String[]{"", "id", "id"}, new Object[]{"x", "1", "2"});
        assertTrue(fallback.contains("\"arg0\":\"x\""), fallback);
        assertTrue(fallback.contains("\"id\":\"1\""), fallback);
        assertTrue(fallback.contains("\"id#1\":\"2\""), fallback);
    }

    @Test
    void defaultSanitizeBehaviorIsUnchangedWithoutDebugRawKeys() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("token", "plain-token-123");
        body.put("note", "Authorization: Bearer bearer-secret-123456");

        assertEquals("{\"token\":\"***\",\"note\":\"Authorization: ***\"}",
                sanitizer.sanitize(body));
        assertEquals(sanitizer.sanitize(body), sanitizer.sanitize(body, Collections.emptySet()));
        assertEquals(sanitizer.sanitize(body), sanitizer.sanitize(body, Set.of(" ", "")));
    }

    @Test
    void debugRawKeysOutputPlaintextOnlyForExactWhitelistedStringFields() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("token", "plain-token-123");
        body.put("password", "P@ssw0rd!");
        body.put("note", "Authorization: Bearer bearer-secret-123456");
        body.put("nested", Collections.singletonMap("token", "nested-plain-token"));
        body.put("userToken", "user-token-value");
        body.put("Token", "case-mismatch-token");

        String result = sanitizer.sanitize(body, Set.of(" token ", "note", "token"));

        assertTrue(result.contains("\"token\":\"plain-token-123\""), result);
        assertTrue(result.contains("\"password\":\"***\""), result);
        assertFalse(result.contains("P@ssw0rd!"), result);
        assertTrue(result.contains("\"note\":\"Authorization: Bearer bearer-secret-123456\""), result);
        assertTrue(result.contains("\"nested\":{\"token\":\"nested-plain-token\"}"), result);
        // 白名单为精确匹配：大小写不同或仅后缀相同的字段仍按敏感字段脱敏
        assertTrue(result.contains("\"userToken\":\"***\""), result);
        assertFalse(result.contains("user-token-value"), result);
        assertTrue(result.contains("\"Token\":\"***\""), result);
        assertFalse(result.contains("case-mismatch-token"), result);
    }

    @Test
    void debugRawKeysDoNotBypassMaskingForNonStringValues() {
        Set<String> rawKeys = Set.of("token", "password", "note");

        assertEquals("{\"token\":\"***\"}", sanitizer.sanitize(
                Collections.singletonMap("token", 123456), rawKeys));
        assertEquals("{\"token\":\"***\"}", sanitizer.sanitize(
                Collections.singletonMap("token", true), rawKeys));
        assertEquals("{\"token\":\"***\"}", sanitizer.sanitize(
                Collections.singletonMap("token", Arrays.asList("t1", "t2")), rawKeys));
        Map<String, Object> nestedSecret = new LinkedHashMap<>();
        nestedSecret.put("inner", "secret-value");
        assertEquals("{\"token\":\"***\"}", sanitizer.sanitize(
                Collections.singletonMap("token", nestedSecret), rawKeys));
        assertEquals("{\"token\":\"***\"}", sanitizer.sanitize(
                Collections.singletonMap("token", "char-array-secret".toCharArray()), rawKeys));
        assertEquals("{\"token\":\"***\"}", sanitizer.sanitize(
                Collections.singletonMap("token", "byte-secret".getBytes(StandardCharsets.UTF_8)), rawKeys));
        MockMultipartFile file = new MockMultipartFile("file", "report.pdf", "application/pdf",
                "file-secret".getBytes(StandardCharsets.UTF_8));
        assertEquals("{\"token\":\"***\"}", sanitizer.sanitize(
                Collections.singletonMap("token", file), rawKeys));

        // 白名单字段的容器值不享受明文，嵌套敏感字段（未在白名单中）继续脱敏
        Map<String, Object> container = new LinkedHashMap<>();
        container.put("password", "nested-password");
        container.put("visible", "ok");
        Set<String> containerRawKeys = Set.of("token", "note");
        String containerResult = sanitizer.sanitize(
                Collections.singletonMap("note", container), containerRawKeys);
        assertTrue(containerResult.contains("\"password\":\"***\""), containerResult);
        assertTrue(containerResult.contains("\"visible\":\"ok\""), containerResult);
        assertFalse(containerResult.contains("nested-password"), containerResult);

        // CharSequence 与 Character 属于允许输出明文的字符串类型
        assertEquals("{\"token\":\"builder-secret\"}", sanitizer.sanitize(
                Collections.singletonMap("token", new StringBuilder("builder-secret")), rawKeys));
        assertEquals("{\"token\":\"x\"}", sanitizer.sanitize(
                Collections.singletonMap("token", Character.valueOf('x')), rawKeys));
    }

    @Test
    void debugRawKeysApplyToNamedArgumentsButNotLegacyMethods() {
        String[] names = {"token", "password", "note"};
        Object[] args = {"plain-token-123", "P@ssw0rd!", "Authorization: Bearer bearer-secret-123456"};

        String withKeys = sanitizer.sanitizeArguments(names, args, Set.of("token", "note"));
        assertTrue(withKeys.contains("\"token\":\"plain-token-123\""), withKeys);
        assertTrue(withKeys.contains("\"password\":\"***\""), withKeys);
        assertTrue(withKeys.contains("\"note\":\"Authorization: Bearer bearer-secret-123456\""), withKeys);
        assertFalse(withKeys.contains("P@ssw0rd!"), withKeys);

        String legacy = sanitizer.sanitizeArguments(names, args);
        assertTrue(legacy.contains("\"token\":\"***\""), legacy);
        assertFalse(legacy.contains("plain-token-123"), legacy);
        assertFalse(legacy.contains("bearer-secret-123456"), legacy);

        // 白名单名称对应特殊对象（非 String/CharSequence/Character）时仍按敏感字段脱敏
        MockMultipartFile file = new MockMultipartFile("file", "report.pdf", "application/pdf",
                "file-secret".getBytes(StandardCharsets.UTF_8));
        String special = sanitizer.sanitizeArguments(new String[]{"token", "file"},
                new Object[]{"byte-secret".getBytes(StandardCharsets.UTF_8), file},
                Set.of("token", "file"));
        assertTrue(special.contains("\"token\":\"***\""), special);
        assertTrue(special.contains("\"file\":\"MultipartFile{name=report.pdf, size=11}\""), special);
        assertFalse(special.contains("byte-secret"), special);
        assertFalse(special.contains("file-secret"), special);

        // 参数名缺失时退化为数组，白名单对数组元素不生效
        assertEquals("[\"plain-token-123\"]",
                sanitizer.sanitizeArguments(new String[0], new Object[]{"plain-token-123"}, Set.of("token")));
        assertEquals("[\"plain-token-123\"]",
                sanitizer.sanitizeArguments(new Object[]{"plain-token-123"}, Set.of("token")));
    }

    @Test
    void debugRawKeysApplyToPojoPropertiesAndKeepContainerValuesMasked() {
        DebugPayload stringPayload = new DebugPayload("pojo-token-123", "pojo-password-123", "note-plain");
        String stringResult = sanitizer.sanitize(stringPayload, Set.of("token", "password", "note"));
        assertTrue(stringResult.contains("\"token\":\"pojo-token-123\""), stringResult);
        assertTrue(stringResult.contains("\"password\":\"pojo-password-123\""), stringResult);
        assertTrue(stringResult.contains("\"note\":\"note-plain\""), stringResult);

        Map<String, Object> container = new LinkedHashMap<>();
        container.put("inner", "container-secret");
        DebugPayload containerPayload = new DebugPayload("pojo-token-123", container, "note-plain");
        String containerResult = sanitizer.sanitize(containerPayload, Set.of("token", "password", "note"));
        assertTrue(containerResult.contains("\"token\":\"pojo-token-123\""), containerResult);
        assertTrue(containerResult.contains("\"password\":\"***\""), containerResult);
        assertFalse(containerResult.contains("container-secret"), containerResult);
        assertTrue(containerResult.contains("\"note\":\"note-plain\""), containerResult);
    }

    public static class DebugPayload {
        private final String token;
        private final Object password;
        private final String note;

        public DebugPayload(String token, Object password, String note) {
            this.token = token;
            this.password = password;
            this.note = note;
        }

        public String getToken() {
            return token;
        }

        public Object getPassword() {
            return password;
        }

        public String getNote() {
            return note;
        }
    }

    public static class LeakyValue {
        public String getPassword() {
            throw new IllegalStateException("boom");
        }

        @Override
        public String toString() {
            return "LeakyValue{password=raw-password-value}";
        }
    }
}
