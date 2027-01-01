package com.hpny.framework.jackson;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;
import com.hpny.framework.core.util.IdCardUtils;
import com.hpny.framework.core.util.MaskingUtils;

import java.io.IOException;
import java.util.Arrays;

/**
 * {@link Masked} 的序列化器。
 *
 * <p>实现 {@link ContextualSerializer} 是为了读取字段上的 {@link Masked} 声明——
 * Jackson 的 {@code JsonSerializer} 默认拿不到注解，只有 contextual 阶段能拿到
 * {@link BeanProperty}，因此在这里把 {@link MaskType} 固化到实例上。</p>
 *
 * <p><b>序列化器绝不抛异常</b>：值不符合预期（例如 {@link MaskType#ID_CARD} 遇到护照号）
 * 时退化为整值打码，而不是让响应整体失败。</p>
 */
public class MaskedSerializer extends JsonSerializer<Object> implements ContextualSerializer {

    private MaskType maskType = MaskType.ALL;

    @Override
    public JsonSerializer<?> createContextual(SerializerProvider provider, BeanProperty property) {
        Masked masked = property == null ? null : property.getAnnotation(Masked.class);
        MaskedSerializer serializer = new MaskedSerializer();
        if (masked != null) {
            serializer.maskType = masked.value();
        }
        return serializer;
    }

    @Override
    public void serialize(Object value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        if (value == null) {
            gen.writeNull();
            return;
        }
        // 注解可标在任意字段上（如数字型手机号/卡号）：统一转成文本脱敏，避免 toString 前强转 String 抛 ClassCastException
        gen.writeString(mask(String.valueOf(value)));
    }

    private String mask(String value) {
        if (value == null) {
            return null;
        }
        if (value.isEmpty()) {
            return value;
        }
        switch (maskType) {
            case MOBILE:
                return MaskingUtils.maskHeadTail(value, 3, 4);
            case ID_CARD:
                return maskIdCard(value);
            case ALL:
            default:
                return repeatAsterisks(value.length());
        }
    }

    private String maskIdCard(String value) {
        try {
            return IdCardUtils.mask(value);
        } catch (IllegalArgumentException ex) {
            // 不是合法证件号（可能是护照或其他编码）：整值打码，绝不全量输出
            return repeatAsterisks(value.length());
        }
    }

    private String repeatAsterisks(int length) {
        char[] chars = new char[length];
        Arrays.fill(chars, '*');
        return new String(chars);
    }
}
