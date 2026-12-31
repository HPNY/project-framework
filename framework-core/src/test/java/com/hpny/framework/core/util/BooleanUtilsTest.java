package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BooleanUtilsTest {

    @Test
    void recognizesCommonTrueAndFalseSpellings() {
        for (String trueValue : new String[]{"true", "TRUE", "1", "y", "Y", "yes", "YES", "on", "on", "t", " true "}) {
            assertTrue(BooleanUtils.parse(trueValue), "应识别为 true: " + trueValue);
        }
        for (String falseValue : new String[]{"false", "FALSE", "0", "n", "N", "no", "NO", "off", "f", " false "}) {
            assertFalse(BooleanUtils.parse(falseValue), "应识别为 false: " + falseValue);
        }
    }

    @Test
    void blankReturnsNullAndUnknownThrows() {
        assertNull(BooleanUtils.parse(null));
        assertNull(BooleanUtils.parse(""));
        assertNull(BooleanUtils.parse("   "));
        assertNull(BooleanUtils.parse("\u3000"));
        assertThrows(IllegalArgumentException.class, () -> BooleanUtils.parse("maybe"));
        assertThrows(IllegalArgumentException.class, () -> BooleanUtils.parse("2"));
    }

    @Test
    void strictModeHandlesUnicodeWhitespaceAndCase() {
        assertTrue(BooleanUtils.parse("\u00A0 YeS \u3000"));
        assertFalse(BooleanUtils.parse("\u00A0OFF\u3000"));
    }

    @Test
    void lenientOverloadFallsBackToDefaultForBlankAndUnknownText() {
        assertTrue(BooleanUtils.parseBoolean(null, true));
        assertTrue(BooleanUtils.parseBoolean("  ", true));
        assertTrue(BooleanUtils.parseBoolean("unknown", true));
        assertFalse(BooleanUtils.parseBoolean(null, false));
        assertFalse(BooleanUtils.parseBoolean("unknown", false));
        assertFalse(BooleanUtils.parseBoolean("0", true));
        assertTrue(BooleanUtils.parseBoolean("YES", false));
    }
}
