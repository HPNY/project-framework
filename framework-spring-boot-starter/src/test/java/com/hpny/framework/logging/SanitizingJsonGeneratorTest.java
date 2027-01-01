package com.hpny.framework.logging;

import com.fasterxml.jackson.core.Base64Variants;
import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.SerializableString;
import com.fasterxml.jackson.core.io.SerializedString;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 直接以同包身份构造 {@link SanitizingJsonGenerator}，验证按字段名整值脱敏、
 * 文本脱敏回调、深度/节点上限，以及各个 write* 重载在“被脱敏值”与“跳过子树”下的安全行为。
 */
class SanitizingJsonGeneratorTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> SENSITIVE_KEYS = Set.of("password", "token", "secret");
    private static final UnaryOperator<String> TOKEN_SANITIZER =
            text -> text == null ? null : text.replace("token=secret", "token=***");

    @FunctionalInterface
    private interface ValueWriter {
        void write(SanitizingJsonGenerator generator) throws IOException;
    }

    private static SanitizingJsonGenerator newGenerator(ByteArrayOutputStream out, Set<String> sensitiveKeys,
                                                       UnaryOperator<String> textSanitizer) throws IOException {
        JsonGenerator raw = MAPPER.getFactory().createGenerator(out, JsonEncoding.UTF8);
        return new SanitizingJsonGenerator(raw, MAPPER, sensitiveKeys::contains, textSanitizer);
    }

    @Test
    void masksSensitiveScalarObjectAndArrayValuesThenContinuesNormally() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            generator.writeStartObject();
            generator.writeFieldName("password");
            generator.writeString("p@ssw0rd");
            generator.writeFieldName("token");
            generator.writeStartObject();
            generator.writeFieldName("inner");
            generator.writeString("nested-secret");
            generator.writeEndObject();
            generator.writeFieldName("secret");
            generator.writeStartArray();
            generator.writeString("item");
            generator.writeStartObject();
            generator.writeFieldName("deep");
            generator.writeString("deep-secret");
            generator.writeEndObject();
            generator.writeEndArray();
            generator.writeFieldName("name");
            generator.writeString("alice");
            generator.writeEndObject();
        }
        assertEquals("{\"password\":\"***\",\"token\":\"***\",\"secret\":\"***\",\"name\":\"alice\"}",
                out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void masksSensitiveFieldNameProvidedAsSerializableString() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            generator.writeStartObject();
            generator.writeFieldName(new SerializedString("password"));
            generator.writeString("p@ss");
            generator.writeFieldName(new SerializedString("username"));
            generator.writeString("alice");
            generator.writeEndObject();
        }
        assertEquals("{\"password\":\"***\",\"username\":\"alice\"}", out.toString(StandardCharsets.UTF_8));
    }

    private String writeMaskedValue(ValueWriter writer) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        UnaryOperator<String> failIfCalled = text -> {
            throw new AssertionError("被脱敏或被跳过的值不应再调用文本脱敏: " + text);
        };
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, failIfCalled)) {
            generator.writeStartObject();
            generator.writeFieldName("secret");
            writer.write(generator);
            generator.writeFieldName("after");
            generator.writeNumber(1);
            generator.writeEndObject();
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    void masksEveryScalarAndObjectOverloadWhenFieldIsSensitive() throws Exception {
        byte[] bytes = "binary-secret".getBytes(StandardCharsets.UTF_8);
        int bytesLength = bytes.length;
        String rawSecret = "xxraw-secretxx";
        String rawQuoted = "xx\"raw-secret\"xx";
        String expected = "{\"secret\":\"***\",\"after\":1}";
        ValueWriter[] writers = {
                gen -> gen.writeString("raw-secret"),
                gen -> gen.writeString("xxraw-secretxx".toCharArray(), 2, "raw-secret".length()),
                gen -> gen.writeString(new SerializedString("raw-secret")),
                gen -> gen.writeString(new StringReader("raw-secret"), "raw-secret".length()),
                gen -> gen.writeString(new StringReader("raw-secret"), -1),
                gen -> gen.writeRawUTF8String(bytes, 0, bytesLength),
                gen -> gen.writeUTF8String(bytes, 0, bytesLength),
                gen -> gen.writeRaw(rawSecret),
                gen -> gen.writeRaw(rawSecret, 2, "raw-secret".length()),
                gen -> gen.writeRaw(new SerializedString("raw-secret")),
                gen -> gen.writeRaw(rawSecret.toCharArray(), 2, "raw-secret".length()),
                gen -> gen.writeRaw('x'),
                gen -> gen.writeRawValue("\"raw-secret\""),
                gen -> gen.writeRawValue(rawQuoted, 2, "\"raw-secret\"".length()),
                gen -> gen.writeRawValue(rawQuoted.toCharArray(), 2, "\"raw-secret\"".length()),
                gen -> gen.writeNumber((short) 1),
                gen -> gen.writeNumber(2),
                gen -> gen.writeNumber(3L),
                gen -> gen.writeNumber(BigInteger.TEN),
                gen -> gen.writeNumber(1.5d),
                gen -> gen.writeNumber(2.5f),
                gen -> gen.writeNumber(new BigDecimal("3.5")),
                gen -> gen.writeNumber("123"),
                gen -> gen.writeNumber("xx123xx".toCharArray(), 2, 3),
                gen -> gen.writeBoolean(true),
                gen -> gen.writeNull(),
                gen -> gen.writeBinary(Base64Variants.getDefaultVariant(), bytes, 0, bytesLength),
                gen -> gen.writeBinary(bytes, 0, bytesLength),
                gen -> gen.writeBinary(Base64Variants.getDefaultVariant(),
                        new ByteArrayInputStream(bytes), bytesLength),
                gen -> gen.writeBinary(new ByteArrayInputStream(bytes), bytesLength),
                gen -> gen.writeArray(new int[]{1, 2}, 0, 2),
                gen -> gen.writeArray(new long[]{3L}, 0, 1),
                gen -> gen.writeArray(new double[]{4.5d}, 0, 1),
                gen -> gen.writeArray(new String[]{"secret"}, 0, 1),
                gen -> gen.writeObjectId("object-id"),
                gen -> gen.writeObjectRef("object-ref"),
                gen -> gen.writeTypeId("type-id"),
                gen -> gen.writeEmbeddedObject(bytes),
                gen -> gen.writeObject(Map.of("password", "raw-secret")),
                gen -> gen.writePOJO(Map.of("password", "raw-secret")),
                gen -> gen.writeTree(MAPPER.createObjectNode().put("password", "raw-secret"))
        };
        for (int i = 0; i < writers.length; i++) {
            assertEquals(expected, writeMaskedValue(writers[i]), "被脱敏值重载 #" + i);
        }
    }

    private String writeStringValue(ValueWriter writer) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, TOKEN_SANITIZER)) {
            generator.writeStartObject();
            generator.writeFieldName("value");
            writer.write(generator);
            generator.writeEndObject();
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    void appliesTextSanitizerToStringAndUtf8Overloads() throws Exception {
        String secretText = "token=secret";
        int textLength = secretText.length();
        byte[] utf8 = secretText.getBytes(StandardCharsets.UTF_8);
        String expected = "{\"value\":\"token=***\"}";
        ValueWriter[] writers = {
                gen -> gen.writeString(secretText),
                gen -> gen.writeString(("xx" + secretText + "xx").toCharArray(), 2, textLength),
                gen -> gen.writeString(new SerializedString(secretText)),
                gen -> gen.writeString(new StringReader(secretText + "-extra"), textLength),
                gen -> gen.writeString(new StringReader(secretText), textLength),
                gen -> gen.writeString(new StringReader(secretText), -1),
                gen -> gen.writeRawUTF8String(utf8, 0, utf8.length),
                gen -> gen.writeUTF8String(utf8, 0, utf8.length)
        };
        for (int i = 0; i < writers.length; i++) {
            assertEquals(expected, writeStringValue(writers[i]), "字符串脱敏重载 #" + i);
        }
    }

    @Test
    void appliesTextSanitizerToRawOverloadsButNotToSingleRawChar() throws Exception {
        String secretText = "token=secret";
        int textLength = secretText.length();
        String prefixed = "xx" + secretText + "xx";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, TOKEN_SANITIZER)) {
            generator.writeRaw(secretText);
            generator.writeRaw('|');
            generator.writeRaw(prefixed, 2, textLength);
            generator.writeRaw(new SerializedString(secretText));
            generator.writeRaw(prefixed.toCharArray(), 2, textLength);
        }
        assertEquals("token=***|token=***token=***token=***", out.toString(StandardCharsets.UTF_8));

        ByteArrayOutputStream singleCharOut = new ByteArrayOutputStream();
        UnaryOperator<String> failIfCalled = text -> {
            throw new AssertionError("单个字符 raw 写入不应触发文本脱敏: " + text);
        };
        try (SanitizingJsonGenerator generator = newGenerator(singleCharOut, SENSITIVE_KEYS, failIfCalled)) {
            generator.writeRaw('x');
        }
        assertEquals("x", singleCharOut.toString(StandardCharsets.UTF_8));
    }

    @Test
    void appliesTextSanitizerToRawValueOverloads() throws Exception {
        String quoted = "\"token=secret\"";
        String prefixed = "xx" + quoted + "xx";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, TOKEN_SANITIZER)) {
            generator.writeStartArray();
            generator.writeRawValue(quoted);
            generator.writeRawValue(prefixed, 2, quoted.length());
            generator.writeRawValue(prefixed.toCharArray(), 2, quoted.length());
            generator.writeEndArray();
        }
        assertEquals("[\"token=***\",\"token=***\",\"token=***\"]", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void doesNotInvokeTextSanitizerForNonStringScalarsOrBinary() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        UnaryOperator<String> failIfCalled = text -> {
            throw new AssertionError("非字符串值不应触发文本脱敏: " + text);
        };
        byte[] bytes = "hi".getBytes(StandardCharsets.UTF_8);
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, failIfCalled)) {
            generator.writeStartArray();
            generator.writeNumber((short) 1);
            generator.writeNumber(2);
            generator.writeNumber(3L);
            generator.writeNumber(BigInteger.valueOf(4));
            generator.writeNumber(5.5d);
            generator.writeNumber(6.5f);
            generator.writeNumber(new BigDecimal("7.5"));
            generator.writeNumber("8");
            generator.writeNumber("xx9xx".toCharArray(), 2, 1);
            generator.writeBoolean(true);
            generator.writeBoolean(false);
            generator.writeNull();
            generator.writeBinary(Base64Variants.getDefaultVariant(), bytes, 0, bytes.length);
            generator.writeBinary(bytes, 0, bytes.length);
            generator.writeBinary(Base64Variants.getDefaultVariant(),
                    new ByteArrayInputStream(bytes), bytes.length);
            generator.writeBinary(new ByteArrayInputStream(bytes), bytes.length);
            generator.writeArray(new int[]{1, 2}, 0, 2);
            generator.writeArray(new long[]{3L}, 0, 1);
            generator.writeArray(new double[]{4.5d}, 0, 1);
            generator.writeEmbeddedObject(null);
            generator.writeEndArray();
        }
        assertEquals("[1,2,3,4,5.5,6.5,7.5,8,9,true,false,null,\"aGk=\",\"aGk=\",\"aGk=\",\"aGk=\","
                + "[1,2],[3],[4.5],null]", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void sanitizesEachStringArrayElementWithinOffsetAndLength() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, TOKEN_SANITIZER)) {
            generator.writeStartObject();
            generator.writeFieldName("values");
            generator.writeArray(new String[]{"token=secret", "token=secret-tail", "skip"}, 0, 2);
            generator.writeFieldName("withOffset");
            generator.writeArray(new String[]{"skip", "token=secret", "skip"}, 1, 1);
            generator.writeEndObject();
        }
        assertEquals("{\"values\":[\"token=***\",\"token=***-tail\"],"
                        + "\"withOffset\":[\"token=***\"]}",
                out.toString(StandardCharsets.UTF_8));

        // null 数组仍按底层 JsonGenerator 的约定抛出 IllegalArgumentException
        assertThrows(IllegalArgumentException.class, () -> {
            try (SanitizingJsonGenerator generator =
                         newGenerator(new ByteArrayOutputStream(), SENSITIVE_KEYS, TOKEN_SANITIZER)) {
                generator.writeStartArray();
                generator.writeArray((String[]) null, 0, 0);
            }
        });
    }

    @Test
    void writesNullStringsWithoutFailing() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, TOKEN_SANITIZER)) {
            generator.writeStartObject();
            generator.writeFieldName("a");
            generator.writeString((String) null);
            generator.writeFieldName("b");
            generator.writeString((SerializableString) null);
            generator.writeEndObject();
        }
        assertEquals("{\"a\":null,\"b\":null}", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void containerOverloadsWithForValueAndSizeRespectMaskingAndDepthLimits() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            generator.writeStartObject(new Object(), 3);
            generator.writeFieldName("array");
            generator.writeStartArray(new Object(), 1);
            generator.writeString("a");
            generator.writeEndArray();
            generator.writeFieldName("object");
            generator.writeStartObject(new Object());
            generator.writeFieldName("inner");
            generator.writeString("b");
            generator.writeEndObject();
            generator.writeFieldName("token");
            generator.writeStartObject(new Object(), 1);
            generator.writeFieldName("ignored");
            generator.writeString("secret");
            generator.writeEndObject();
            generator.writeFieldName("password");
            generator.writeStartArray(new Object(), 1);
            generator.writeString("secret");
            generator.writeEndArray();
            generator.writeFieldName("secret");
            generator.writeStartArray(0);
            generator.writeEndArray();
            generator.writeEndObject();
        }
        assertEquals("{\"array\":[\"a\"],\"object\":{\"inner\":\"b\"},"
                        + "\"token\":\"***\",\"password\":\"***\",\"secret\":\"***\"}",
                out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void replacesSubtreeBeyondDepthLimitAndStillProducesValidJson() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            for (int i = 0; i < 14; i++) {
                generator.writeStartObject();
                generator.writeFieldName("level");
            }
            generator.writeString("leaf");
            for (int i = 0; i < 14; i++) {
                generator.writeEndObject();
            }
        }
        String json = out.toString(StandardCharsets.UTF_8);
        assertTrue(json.contains("\"level\":\"[max-depth]\""), json);
        assertFalse(json.contains("leaf"), json);
        assertEquals(13, countOccurrences(json, "\"level\":"), json);
        JsonNode node = MAPPER.readTree(json);
        assertTrue(node.isObject());
        assertEquals(13, depthOf(node), "实际写出的嵌套层数应为 13（第 14 层被替换）");
    }

    @Test
    void replacesDeeplyNestedArraysBeyondDepthLimit() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            for (int i = 0; i < 14; i++) {
                generator.writeStartArray();
            }
            generator.writeString("leaf");
            for (int i = 0; i < 14; i++) {
                generator.writeEndArray();
            }
        }
        String json = out.toString(StandardCharsets.UTF_8);
        String expected = "[".repeat(13) + "\"[max-depth]\"" + "]".repeat(13);
        assertEquals(expected, json);
    }

    @Test
    void replacesContainerBeyondNodeLimitWithMarker() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            generator.writeStartArray();
            for (int i = 0; i < 5000; i++) {
                generator.writeStartArray();
                generator.writeEndArray();
            }
            generator.writeEndArray();
        }
        String json = out.toString(StandardCharsets.UTF_8);
        assertEquals(1, countOccurrences(json, "[max-nodes]"), "应只出现一个节点上限标记");
        assertEquals(4999, countOccurrences(json, "[]"), "第 5000 个空数组应被替换为标记");
        JsonNode node = MAPPER.readTree(json);
        assertEquals(5000, node.size());
        assertEquals("[max-nodes]", node.get(4999).asText());
    }

    @Test
    void maskedSubtreeShortCircuitsPredicatesAndReleasesDepth() throws Exception {
        AtomicInteger keyChecks = new AtomicInteger();
        AtomicInteger textChecks = new AtomicInteger();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        JsonGenerator raw = MAPPER.getFactory().createGenerator(out);
        SanitizingJsonGenerator generator = new SanitizingJsonGenerator(raw, MAPPER,
                key -> {
                    keyChecks.incrementAndGet();
                    return SENSITIVE_KEYS.contains(key);
                },
                text -> {
                    textChecks.incrementAndGet();
                    return text;
                });
        try (generator) {
            generator.writeStartObject();
            generator.writeFieldName("password");
            generator.writeStartObject();
            generator.writeFieldName("inner");
            generator.writeStartArray();
            generator.writeString("secret");
            generator.writeEndArray();
            generator.writeEndObject();
            generator.writeFieldName("name");
            generator.writeString("alice");
            generator.writeEndObject();
        }
        assertEquals("{\"password\":\"***\",\"name\":\"alice\"}", out.toString(StandardCharsets.UTF_8));
        assertEquals(2, keyChecks.get(), "被跳过子树内的字段名不应再做敏感判断");
        assertEquals(1, textChecks.get(), "被脱敏/跳过的值不应再调用文本脱敏");
    }

    @Test
    void maskedSubtreesDoNotConsumeContainerBudgets() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            generator.writeStartObject();
            for (int i = 0; i < 5000; i++) {
                generator.writeFieldName("secret");
                generator.writeStartObject();
                generator.writeFieldName("nested");
                generator.writeStartArray();
                generator.writeString("ignored");
                generator.writeEndArray();
                generator.writeEndObject();
            }
            generator.writeFieldName("keep");
            generator.writeStartObject();
            generator.writeFieldName("value");
            generator.writeString("ok");
            generator.writeEndObject();
            generator.writeEndObject();
        }
        String json = out.toString(StandardCharsets.UTF_8);
        assertFalse(json.contains("[max-nodes]"), json);
        assertFalse(json.contains("[max-depth]"), json);
        assertTrue(json.endsWith("\"keep\":{\"value\":\"ok\"}}"), "尾部字段应正常输出");
    }

    @Test
    void fieldIdAndOmittedFieldAreWrittenOnlyWhenNotSkipping() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, s -> s)) {
            generator.writeStartObject();
            generator.writeFieldName("name");
            generator.writeString("alice");
            generator.writeOmittedField("omitted");
            generator.writeFieldId(7L);
            generator.writeNumber(1);
            generator.writeFieldName("password");
            generator.writeStartObject();
            generator.writeFieldId(8L);
            generator.writeOmittedField("innerOmitted");
            generator.writeFieldName("inner");
            generator.writeString("secret");
            generator.writeEndObject();
            generator.writeEndObject();
        }
        assertEquals("{\"name\":\"alice\",\"7\":1,\"password\":\"***\"}", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void writeObjectWritePojoAndWriteTreeFlowThroughMaskingAndTextSanitizer() throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "alice");
        payload.put("password", "p@ss");
        payload.put("note", "token=secret");
        ObjectNode tree = MAPPER.valueToTree(payload);
        String sanitized = "{\"name\":\"alice\",\"password\":\"***\",\"note\":\"token=***\"}";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SanitizingJsonGenerator generator = newGenerator(out, SENSITIVE_KEYS, TOKEN_SANITIZER)) {
            generator.writeStartObject();
            generator.writeFieldName("object");
            generator.writeObject(payload);
            generator.writeFieldName("pojo");
            generator.writePOJO(payload);
            generator.writeFieldName("tree");
            generator.writeTree(tree);
            generator.writeFieldName("password");
            generator.writeObject(payload);
            generator.writeEndObject();
        }
        assertEquals("{\"object\":" + sanitized + ",\"pojo\":" + sanitized
                + ",\"tree\":" + sanitized + ",\"password\":\"***\"}", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void debugRawKeysOnlyApplyToPlainStringWritesOfExactWhitelistedFields() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        JsonGenerator raw = MAPPER.getFactory().createGenerator(out, JsonEncoding.UTF8);
        try (SanitizingJsonGenerator generator = new SanitizingJsonGenerator(raw, MAPPER,
                SENSITIVE_KEYS::contains, TOKEN_SANITIZER, Set.of("secret", "token", "note"))) {
            generator.writeStartObject();
            generator.writeFieldName("secret");
            generator.writeString("raw-secret");
            generator.writeFieldName("token");
            generator.writeString("token=secret");
            generator.writeFieldName(new SerializedString("note"));
            generator.writeString("serializable-note");
            generator.writeFieldName("note");
            generator.writeStartObject();
            generator.writeFieldName("password");
            generator.writeString("nested-secret");
            generator.writeFieldName("token");
            generator.writeString("nested-token");
            generator.writeEndObject();
            generator.writeFieldName("secret");
            generator.writeString("char-array-secret".toCharArray(), 0, "char-array-secret".length());
            generator.writeFieldName("secret");
            generator.writeNumber(42);
            generator.writeFieldName("secret");
            generator.writeString(new SerializedString("token=secret"));
            generator.writeFieldName("password");
            generator.writeString("still-masked");
            generator.writeFieldName("note");
            generator.writeString("token=secret");
            generator.writeEndObject();
        }
        assertEquals("{\"secret\":\"raw-secret\",\"token\":\"token=secret\","
                        + "\"note\":\"serializable-note\","
                        + "\"note\":{\"password\":\"***\",\"token\":\"nested-token\"},"
                        + "\"secret\":\"***\",\"secret\":\"***\",\"secret\":\"***\","
                        + "\"password\":\"***\",\"note\":\"token=secret\"}",
                out.toString(StandardCharsets.UTF_8));
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }

    private static int depthOf(JsonNode node) {
        int depth = 0;
        JsonNode current = node;
        while (current != null && current.isContainerNode()) {
            depth++;
            current = current.elements().hasNext() ? current.elements().next() : null;
        }
        return depth;
    }
}
