package com.hpny.framework.logging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogSanitizerTest {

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
}
