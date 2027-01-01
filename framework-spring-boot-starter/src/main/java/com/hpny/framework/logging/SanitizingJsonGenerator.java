package com.hpny.framework.logging;

import com.fasterxml.jackson.core.Base64Variant;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.SerializableString;
import com.fasterxml.jackson.core.TreeNode;
import com.fasterxml.jackson.core.util.JsonGeneratorDelegate;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * 单次序列化过程中完成日志脱敏的装饰生成器。
 *
 * <p>在写出字段名时判断是否敏感：若敏感，则无论值的实际类型（标量、对象、数组）都只写出
 * {@code "***"}，并跳过整个子树，不再构造中间 {@code JsonNode}。同时保留原有的深度（12 层）
 * 与节点数（5000 个容器）上限：超限子树替换为 {@code "[max-depth]"} / {@code "[max-nodes]"}。
 * 所有字符串叶子值在写出前还会经过文本脱敏，掩盖紧凑 JWT、Bearer 令牌等内嵌凭据。
 * 受控明文调试白名单仅对名称精确匹配且通过 {@code writeString(String)} 写出的字段生效，
 * 容器值、{@code char[]} 与安全摘要等非 String/CharSequence/Character 值仍按原规则脱敏。</p>
 */
final class SanitizingJsonGenerator extends JsonGeneratorDelegate {

    private static final String MASK = "***";
    private static final String MAX_DEPTH_TEXT = "[max-depth]";
    private static final String MAX_NODES_TEXT = "[max-nodes]";
    private static final int MAX_DEPTH = 12;
    private static final int MAX_NODES = 5000;

    private final ObjectMapper objectMapper;
    private final Predicate<String> sensitiveKey;
    private final UnaryOperator<String> textSanitizer;
    private final Set<String> debugRawKeys;

    private boolean maskNextValue;
    private boolean rawNextString;
    private int skippingDepth;
    private int containerDepth;
    private int containerCount;

    SanitizingJsonGenerator(JsonGenerator delegate, ObjectMapper objectMapper,
                            Predicate<String> sensitiveKey, UnaryOperator<String> textSanitizer) {
        this(delegate, objectMapper, sensitiveKey, textSanitizer, Collections.emptySet());
    }

    SanitizingJsonGenerator(JsonGenerator delegate, ObjectMapper objectMapper,
                            Predicate<String> sensitiveKey, UnaryOperator<String> textSanitizer,
                            Set<String> debugRawKeys) {
        super(delegate, false);
        this.objectMapper = objectMapper;
        this.sensitiveKey = sensitiveKey;
        this.textSanitizer = textSanitizer;
        this.debugRawKeys = debugRawKeys == null ? Collections.emptySet() : debugRawKeys;
    }

    private boolean handleScalar() throws IOException {
        if (skippingDepth > 0) {
            return false;
        }
        // 非 writeString(String) 的标量写入一律不享受明文白名单
        rawNextString = false;
        if (maskNextValue) {
            maskNextValue = false;
            super.writeString(MASK);
            return false;
        }
        return true;
    }

    private boolean enterContainer() throws IOException {
        if (skippingDepth > 0) {
            skippingDepth++;
            return false;
        }
        // 容器值（对象/数组）不属于 String/CharSequence/Character，不能绕过脱敏
        rawNextString = false;
        if (maskNextValue) {
            maskNextValue = false;
            super.writeString(MASK);
            skippingDepth = 1;
            return false;
        }
        if (containerDepth > MAX_DEPTH) {
            super.writeString(MAX_DEPTH_TEXT);
            skippingDepth = 1;
            return false;
        }
        if (++containerCount > MAX_NODES) {
            super.writeString(MAX_NODES_TEXT);
            skippingDepth = 1;
            return false;
        }
        containerDepth++;
        return true;
    }

    private boolean leaveContainer() {
        if (skippingDepth > 0) {
            skippingDepth--;
            return false;
        }
        containerDepth--;
        return true;
    }

    @Override
    public void writeStartObject() throws IOException {
        if (enterContainer()) {
            super.writeStartObject();
        }
    }

    @Override
    public void writeStartObject(Object forValue) throws IOException {
        writeStartObject();
    }

    @Override
    public void writeStartObject(Object forValue, int size) throws IOException {
        writeStartObject();
    }

    @Override
    public void writeStartArray() throws IOException {
        if (enterContainer()) {
            super.writeStartArray();
        }
    }

    @Override
    public void writeStartArray(int size) throws IOException {
        writeStartArray();
    }

    @Override
    public void writeStartArray(Object forValue) throws IOException {
        writeStartArray();
    }

    @Override
    public void writeStartArray(Object forValue, int size) throws IOException {
        writeStartArray();
    }

    @Override
    public void writeEndObject() throws IOException {
        if (leaveContainer()) {
            super.writeEndObject();
        }
    }

    @Override
    public void writeEndArray() throws IOException {
        if (leaveContainer()) {
            super.writeEndArray();
        }
    }

    @Override
    public void writeFieldName(String name) throws IOException {
        if (skippingDepth > 0) {
            maskNextValue = false;
            rawNextString = false;
            return;
        }
        super.writeFieldName(name);
        maskNextValue = sensitiveKey.test(name);
        rawNextString = debugRawKeys.contains(name);
    }

    @Override
    public void writeFieldName(SerializableString name) throws IOException {
        if (skippingDepth > 0) {
            maskNextValue = false;
            rawNextString = false;
            return;
        }
        super.writeFieldName(name);
        maskNextValue = sensitiveKey.test(name.getValue());
        rawNextString = debugRawKeys.contains(name.getValue());
    }

    @Override
    public void writeFieldId(long id) throws IOException {
        if (skippingDepth == 0) {
            super.writeFieldId(id);
        }
    }

    @Override
    public void writeOmittedField(String fieldName) throws IOException {
        if (skippingDepth == 0) {
            super.writeOmittedField(fieldName);
        }
    }

    @Override
    public void writeArray(int[] array, int offset, int length) throws IOException {
        if (handleScalar()) {
            super.writeArray(array, offset, length);
        }
    }

    @Override
    public void writeArray(long[] array, int offset, int length) throws IOException {
        if (handleScalar()) {
            super.writeArray(array, offset, length);
        }
    }

    @Override
    public void writeArray(double[] array, int offset, int length) throws IOException {
        if (handleScalar()) {
            super.writeArray(array, offset, length);
        }
    }

    @Override
    public void writeArray(String[] array, int offset, int length) throws IOException {
        if (handleScalar()) {
            if (array == null) {
                super.writeArray((String[]) null, offset, length);
                return;
            }
            String[] sanitized = new String[length];
            for (int i = 0; i < length; i++) {
                sanitized[i] = textSanitizer.apply(array[offset + i]);
            }
            super.writeArray(sanitized, 0, length);
        }
    }

    @Override
    public void writeString(String text) throws IOException {
        if (skippingDepth > 0) {
            return;
        }
        if (rawNextString) {
            // 仅字段名精确匹配白名单且值为 String/CharSequence/Character（Jackson 均走此重载）时输出明文
            rawNextString = false;
            maskNextValue = false;
            super.writeString(text);
            return;
        }
        if (handleScalar()) {
            super.writeString(textSanitizer.apply(text));
        }
    }

    @Override
    public void writeString(Reader reader, int len) throws IOException {
        if (handleScalar()) {
            StringBuilder text = new StringBuilder(len > 0 ? len : 64);
            char[] buffer = new char[1024];
            int remaining = len;
            while (len < 0 || remaining > 0) {
                int toRead = len < 0 ? buffer.length : Math.min(buffer.length, remaining);
                int read = reader.read(buffer, 0, toRead);
                if (read < 0) {
                    break;
                }
                text.append(buffer, 0, read);
                if (len >= 0) {
                    remaining -= read;
                }
            }
            super.writeString(textSanitizer.apply(text.toString()));
        }
    }

    @Override
    public void writeString(char[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeString(textSanitizer.apply(new String(text, offset, len)));
        }
    }

    @Override
    public void writeString(SerializableString text) throws IOException {
        if (handleScalar()) {
            super.writeString(textSanitizer.apply(text == null ? null : text.getValue()));
        }
    }

    @Override
    public void writeRawUTF8String(byte[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            byte[] sanitized = textSanitizer.apply(new String(text, offset, len, StandardCharsets.UTF_8))
                    .getBytes(StandardCharsets.UTF_8);
            super.writeRawUTF8String(sanitized, 0, sanitized.length);
        }
    }

    @Override
    public void writeUTF8String(byte[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            byte[] sanitized = textSanitizer.apply(new String(text, offset, len, StandardCharsets.UTF_8))
                    .getBytes(StandardCharsets.UTF_8);
            super.writeUTF8String(sanitized, 0, sanitized.length);
        }
    }

    @Override
    public void writeRaw(String text) throws IOException {
        if (handleScalar()) {
            super.writeRaw(textSanitizer.apply(text));
        }
    }

    @Override
    public void writeRaw(String text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRaw(textSanitizer.apply(text.substring(offset, offset + len)));
        }
    }

    @Override
    public void writeRaw(SerializableString text) throws IOException {
        if (handleScalar()) {
            super.writeRaw(textSanitizer.apply(text == null ? null : text.getValue()));
        }
    }

    @Override
    public void writeRaw(char[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRaw(textSanitizer.apply(new String(text, offset, len)));
        }
    }

    @Override
    public void writeRaw(char c) throws IOException {
        if (handleScalar()) {
            super.writeRaw(c);
        }
    }

    @Override
    public void writeRawValue(String text) throws IOException {
        if (handleScalar()) {
            super.writeRawValue(textSanitizer.apply(text));
        }
    }

    @Override
    public void writeRawValue(String text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRawValue(textSanitizer.apply(text.substring(offset, offset + len)));
        }
    }

    @Override
    public void writeRawValue(char[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRawValue(textSanitizer.apply(new String(text, offset, len)));
        }
    }

    @Override
    public void writeBinary(Base64Variant b64variant, byte[] data, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeBinary(b64variant, data, offset, len);
        }
    }

    @Override
    public int writeBinary(Base64Variant b64variant, InputStream data, int dataLength) throws IOException {
        if (skippingDepth > 0) {
            return 0;
        }
        rawNextString = false;
        if (maskNextValue) {
            maskNextValue = false;
            super.writeString(MASK);
            return 0;
        }
        return super.writeBinary(b64variant, data, dataLength);
    }

    @Override
    public void writeNumber(short v) throws IOException {
        if (handleScalar()) {
            super.writeNumber(v);
        }
    }

    @Override
    public void writeNumber(int v) throws IOException {
        if (handleScalar()) {
            super.writeNumber(v);
        }
    }

    @Override
    public void writeNumber(long v) throws IOException {
        if (handleScalar()) {
            super.writeNumber(v);
        }
    }

    @Override
    public void writeNumber(BigInteger v) throws IOException {
        if (handleScalar()) {
            super.writeNumber(v);
        }
    }

    @Override
    public void writeNumber(double v) throws IOException {
        if (handleScalar()) {
            super.writeNumber(v);
        }
    }

    @Override
    public void writeNumber(float v) throws IOException {
        if (handleScalar()) {
            super.writeNumber(v);
        }
    }

    @Override
    public void writeNumber(BigDecimal v) throws IOException {
        if (handleScalar()) {
            super.writeNumber(v);
        }
    }

    @Override
    public void writeNumber(String encodedValue) throws IOException {
        if (handleScalar()) {
            super.writeNumber(encodedValue);
        }
    }

    @Override
    public void writeNumber(char[] encodedValueBuffer, int offset, int length) throws IOException {
        if (handleScalar()) {
            super.writeNumber(encodedValueBuffer, offset, length);
        }
    }

    @Override
    public void writeBoolean(boolean state) throws IOException {
        if (handleScalar()) {
            super.writeBoolean(state);
        }
    }

    @Override
    public void writeNull() throws IOException {
        if (handleScalar()) {
            super.writeNull();
        }
    }

    @Override
    public void writeObjectId(Object id) throws IOException {
        if (handleScalar()) {
            super.writeObjectId(id);
        }
    }

    @Override
    public void writeObjectRef(Object id) throws IOException {
        if (handleScalar()) {
            super.writeObjectRef(id);
        }
    }

    @Override
    public void writeTypeId(Object id) throws IOException {
        if (handleScalar()) {
            super.writeTypeId(id);
        }
    }

    @Override
    public void writeEmbeddedObject(Object object) throws IOException {
        if (handleScalar()) {
            super.writeEmbeddedObject(object);
        }
    }

    /**
     * 供 LogSanitizer 内部安全摘要序列化器使用：摘要不是 String/CharSequence/Character 字段值，
     * 因此不享受明文白名单；字段名敏感时仍按 "***" 处理。
     */
    void writeSafeSummary(String summary) throws IOException {
        if (skippingDepth > 0) {
            return;
        }
        rawNextString = false;
        if (maskNextValue) {
            maskNextValue = false;
            super.writeString(MASK);
            return;
        }
        super.writeString(textSanitizer.apply(summary));
    }

    @Override
    public void writePOJO(Object pojo) throws IOException {
        if (handleScalar()) {
            objectMapper.writeValue(this, pojo);
        }
    }

    @Override
    public void writeObject(Object pojo) throws IOException {
        if (handleScalar()) {
            objectMapper.writeValue(this, pojo);
        }
    }

    @Override
    public void writeTree(TreeNode tree) throws IOException {
        if (handleScalar()) {
            objectMapper.writeTree(this, tree);
        }
    }
}
