package com.hpny.framework.jackson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MaskedSerializerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void masksValueCompletelyByDefault() throws Exception {
        assertEquals("*********", serialized(new Credentials("P@ssw0rd!")).get("password").asText());
    }

    @Test
    void masksMobileKeepingHeadAndTail() throws Exception {
        assertEquals("138****8000", serialized(new Profile("13800138000")).get("mobile").asText());
    }

    @Test
    void masksIdCardThroughIdCardUtils() throws Exception {
        assertEquals("110105********002X", serialized(new Profile2("11010519491231002X")).get("idCard").asText());
    }

    @Test
    void fallsBackToFullMaskWhenIdCardIsNotValid() throws Exception {
        // 护照号不是身份证：必须整值打码，绝不能原样输出
        JsonNode node = serialized(new Profile2("E12345678")).get("idCard");
        assertEquals("*********", node.asText());
    }

    @Test
    void nullStaysNullAndEmptyStaysEmpty() throws Exception {
        JsonNode nullNode = serialized(new Credentials(null)).get("password");
        assertTrueIsNull(nullNode);
        assertEquals("", serialized(new Credentials("")).get("password").asText());
    }

    @Test
    void doesNotMutateTheOriginalValue() throws Exception {
        Credentials credentials = new Credentials("P@ssw0rd!");
        serialized(credentials);
        assertEquals("P@ssw0rd!", credentials.password, "脱敏只发生在序列化阶段");
    }

    @Test
    void masksNonStringValuesInsteadOfFailingSerialization() throws Exception {
        assertEquals("138****8000",
                serialized(new NumericProfile(13800138000L)).get("mobile").asText());
        assertEquals("****", serialized(new NumericProfile(1234L)).get("mobile").asText());
    }

    private JsonNode serialized(Object value) throws Exception {
        return mapper.readTree(mapper.writeValueAsString(value));
    }

    private void assertTrueIsNull(JsonNode node) {
        if (!node.isNull()) {
            throw new AssertionError("期望 null，实际为 " + node);
        }
    }

    static class Credentials {
        @Masked
        private final String password;

        Credentials(String password) {
            this.password = password;
        }

        public String getPassword() {
            return password;
        }
    }

    static class Profile {
        @Masked(MaskType.MOBILE)
        private final String mobile;

        Profile(String mobile) {
            this.mobile = mobile;
        }

        public String getMobile() {
            return mobile;
        }
    }

    static class Profile2 {
        @Masked(MaskType.ID_CARD)
        private final String idCard;

        Profile2(String idCard) {
            this.idCard = idCard;
        }

        public String getIdCard() {
            return idCard;
        }
    }

    static class NumericProfile {
        @Masked(MaskType.MOBILE)
        private final Long mobile;

        NumericProfile(Long mobile) {
            this.mobile = mobile;
        }

        public Long getMobile() {
            return mobile;
        }
    }
}
