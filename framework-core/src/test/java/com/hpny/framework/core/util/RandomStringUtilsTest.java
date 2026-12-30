package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomStringUtilsTest {

    @Test
    void generatesRequestedLengthAndCharset() {
        assertEquals(16, RandomStringUtils.alphanumeric(16).length());
        assertEquals(6, RandomStringUtils.numeric(6).length());
        assertEquals(10, RandomStringUtils.letters(10).length());

        assertTrue(RandomStringUtils.numeric(32).matches("[0-9]+"));
        assertTrue(RandomStringUtils.alphanumeric(64).matches("[A-Za-z0-9]+"));
        assertTrue(RandomStringUtils.letters(32).matches("[A-Za-z]+"));
    }

    @Test
    void successiveCallsDiffer() {
        // 用一个大样本排除巧合：SecureRandom 下 16 位随机串重复的概率可忽略
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            assertTrue(seen.add(RandomStringUtils.alphanumeric(16)), "出现了重复的随机串");
        }
        assertEquals(200, seen.size());
    }

    @Test
    void rejectsNonPositiveLength() {
        assertThrows(IllegalArgumentException.class, () -> RandomStringUtils.alphanumeric(0));
        assertThrows(IllegalArgumentException.class, () -> RandomStringUtils.numeric(-1));
        assertThrows(IllegalArgumentException.class, () -> RandomStringUtils.letters(0));
    }
}
