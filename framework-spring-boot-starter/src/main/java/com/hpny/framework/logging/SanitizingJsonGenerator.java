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
import java.util.function.Predicate;

/**
 * 单次序列化过程中完成日志脱敏的装饰生成器。
 *
 * <p>在写出字段名时判断是否敏感：若敏感，则无论值的实际类型（标量、对象、数组）都只写出
 * {@code "***"}，并跳过整个子树，不再构造中间 {@code JsonNode}。同时保留原有的深度（12 层）
 * 与节点数（5000 个容器）上限：超限子树替换为 {@code "[max-depth]"} / {@code "[max-nodes]"}。</p>
 */
final class SanitizingJsonGenerator extends JsonGeneratorDelegate {

    private static final String MASK = "***";
    private static final String MAX_DEPTH_TEXT = "[max-depth]";
    private static final String MAX_NODES_TEXT = "[max-nodes]";
    private static final int MAX_DEPTH = 12;
    private static final int MAX_NODES = 5000;

    private final ObjectMapper objectMapper;
    private final Predicate<String> sensitiveKey;

    private boolean maskNextValue;
    private int skippingDepth;
    private int containerDepth;
    private int containerCount;

    SanitizingJsonGenerator(JsonGenerator delegate, ObjectMapper objectMapper, Predicate<String> sensitiveKey) {
        super(delegate, false);
        this.objectMapper = objectMapper;
        this.sensitiveKey = sensitiveKey;
    }

    private boolean handleScalar() throws IOException {
        if (skippingDepth > 0) {
            return false;
        }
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
            return;
        }
        super.writeFieldName(name);
        maskNextValue = sensitiveKey.test(name);
    }

    @Override
    public void writeFieldName(SerializableString name) throws IOException {
        if (skippingDepth > 0) {
            maskNextValue = false;
            return;
        }
        super.writeFieldName(name);
        maskNextValue = sensitiveKey.test(name.getValue());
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
            super.writeArray(array, offset, length);
        }
    }

    @Override
    public void writeString(String text) throws IOException {
        if (handleScalar()) {
            super.writeString(text);
        }
    }

    @Override
    public void writeString(Reader reader, int len) throws IOException {
        if (handleScalar()) {
            super.writeString(reader, len);
        }
    }

    @Override
    public void writeString(char[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeString(text, offset, len);
        }
    }

    @Override
    public void writeString(SerializableString text) throws IOException {
        if (handleScalar()) {
            super.writeString(text);
        }
    }

    @Override
    public void writeRawUTF8String(byte[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRawUTF8String(text, offset, len);
        }
    }

    @Override
    public void writeUTF8String(byte[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeUTF8String(text, offset, len);
        }
    }

    @Override
    public void writeRaw(String text) throws IOException {
        if (handleScalar()) {
            super.writeRaw(text);
        }
    }

    @Override
    public void writeRaw(String text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRaw(text, offset, len);
        }
    }

    @Override
    public void writeRaw(SerializableString text) throws IOException {
        if (handleScalar()) {
            super.writeRaw(text);
        }
    }

    @Override
    public void writeRaw(char[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRaw(text, offset, len);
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
            super.writeRawValue(text);
        }
    }

    @Override
    public void writeRawValue(String text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRawValue(text, offset, len);
        }
    }

    @Override
    public void writeRawValue(char[] text, int offset, int len) throws IOException {
        if (handleScalar()) {
            super.writeRawValue(text, offset, len);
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
