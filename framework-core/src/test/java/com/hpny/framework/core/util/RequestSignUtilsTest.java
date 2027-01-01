package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestSignUtilsTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void canonicalStringSortsAndUrlEncodesParametersDeterministically() {
        Map<String, String> first = new LinkedHashMap<>();
        first.put("token", "abc+1");
        first.put("name", "Alice & Bob");
        first.put("amount", "100");
        Map<String, String> reversed = new LinkedHashMap<>();
        reversed.put("amount", "100");
        reversed.put("name", "Alice & Bob");
        reversed.put("token", "abc+1");

        String canonical = RequestSignUtils.canonicalString(
                "post", "/api/orders", first, "1700000000000", "nonce-1");

        assertEquals("POST\n/api/orders\namount=100&name=Alice+%26+Bob&token=abc%2B1\n1700000000000\nnonce-1",
                canonical);
        assertEquals(canonical, RequestSignUtils.canonicalString(
                "POST", "/api/orders", reversed, "1700000000000", "nonce-1"));
        assertEquals(RequestSignUtils.canonicalString("GET", "/x", null, "1", "n"),
                RequestSignUtils.canonicalString("GET", "/x", Collections.emptyMap(), "1", "n"));
    }

    @Test
    void signAndVerifyRoundTripAndRejectTampering() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderId", "42");
        params.put("amount", "100");
        String signature = RequestSignUtils.sign("POST", "/pay", params, "1700000000000", "nonce-1", SECRET);

        assertTrue(signature.matches("[0-9a-f]{64}"), signature);
        assertTrue(RequestSignUtils.verify("POST", "/pay", params, "1700000000000", "nonce-1", SECRET, signature));

        Map<String, String> tamperedParams = new LinkedHashMap<>(params);
        tamperedParams.put("amount", "101");
        assertFalse(RequestSignUtils.verify("POST", "/pay", tamperedParams, "1700000000000", "nonce-1", SECRET, signature));
        assertFalse(RequestSignUtils.verify("GET", "/pay", params, "1700000000000", "nonce-1", SECRET, signature));
        assertFalse(RequestSignUtils.verify("POST", "/other", params, "1700000000000", "nonce-1", SECRET, signature));
        assertFalse(RequestSignUtils.verify("POST", "/pay", params, "1700000000001", "nonce-1", SECRET, signature));
        assertFalse(RequestSignUtils.verify("POST", "/pay", params, "1700000000000", "nonce-2", SECRET, signature));
        assertFalse(RequestSignUtils.verify("POST", "/pay", params, "1700000000000", "nonce-1", SECRET + "x", signature));
        assertFalse(RequestSignUtils.verify("POST", "/pay", params, "1700000000000", "nonce-1", SECRET,
                signature.substring(0, 63) + (signature.charAt(63) == '0' ? '1' : '0')));
        assertFalse(RequestSignUtils.verify("POST", "/pay", params, "1700000000000", "nonce-1", SECRET, null));
        assertFalse(RequestSignUtils.verify("POST", "/pay", params, "1700000000000", "nonce-1", SECRET, " "));
    }

    @Test
    void rejectsNewlinesThatCouldInjectCanonicalComponents() {
        assertThrows(IllegalArgumentException.class, () -> RequestSignUtils.canonicalString(
                "GET", "/pay\nEVIL", Collections.emptyMap(), "1", "n"));
        Map<String, String> badKey = new LinkedHashMap<>();
        badKey.put("a\nb", "1");
        assertThrows(IllegalArgumentException.class, () -> RequestSignUtils.canonicalString(
                "GET", "/pay", badKey, "1", "n"));
        assertThrows(NullPointerException.class, () -> RequestSignUtils.canonicalString(
                "GET", "/pay", Collections.emptyMap(), null, "n"));
    }

    @Test
    void encodesNullParameterValueAsEmptyString() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("empty", null);
        params.put("flag", "1");

        assertEquals("GET\n/pay\nempty=&flag=1\n1\nn",
                RequestSignUtils.canonicalString("GET", "/pay", params, "1", "n"));
    }

    @Test
    void rejectsNewlinesInTimestampAndNonceAndNullKeys() {
        assertThrows(IllegalArgumentException.class, () -> RequestSignUtils.canonicalString(
                "GET", "/pay", Collections.emptyMap(), "1\n2", "n"));
        assertThrows(IllegalArgumentException.class, () -> RequestSignUtils.canonicalString(
                "GET", "/pay", Collections.emptyMap(), "1", "n\r2"));
        Map<String, String> nullKey = new LinkedHashMap<>();
        nullKey.put(null, "1");
        assertThrows(NullPointerException.class, () -> RequestSignUtils.canonicalString(
                "GET", "/pay", nullKey, "1", "n"));
        assertThrows(NullPointerException.class, () -> RequestSignUtils.sign(
                "GET", "/pay", Collections.emptyMap(), "1", "n", null));
    }
}
