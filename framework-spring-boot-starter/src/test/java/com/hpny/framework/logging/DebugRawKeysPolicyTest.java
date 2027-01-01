package com.hpny.framework.logging;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebugRawKeysPolicyTest {

    private static final List<String> CONFIGURED = Arrays.asList(" token ", "token", "", null, " note ", "  ");

    private static MockEnvironment envWithActive(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }

    @Test
    void enablesKeysOnlyForDevOrLocalActiveProfiles() {
        MockEnvironment dev = envWithActive("dev");
        MockEnvironment local = envWithActive("local");

        assertTrue(DebugRawKeysPolicy.isLocalDebugProfile(dev));
        assertTrue(DebugRawKeysPolicy.isLocalDebugProfile(local));
        assertEquals(Set.of("token", "note"), DebugRawKeysPolicy.resolve(dev, CONFIGURED));
        assertEquals(Set.of("token", "note"), DebugRawKeysPolicy.resolve(local, CONFIGURED));
    }

    @Test
    void enablesKeysWhenDefaultProfileIsDevOrLocal() {
        MockEnvironment devDefault = new MockEnvironment();
        devDefault.setDefaultProfiles("dev");
        assertEquals(Set.of("token", "note"), DebugRawKeysPolicy.resolve(devDefault, CONFIGURED));

        MockEnvironment localDefault = new MockEnvironment();
        localDefault.setDefaultProfiles("local");
        assertEquals(Set.of("token", "note"), DebugRawKeysPolicy.resolve(localDefault, CONFIGURED));
    }

    @Test
    void ignoresKeysForProdTestDefaultAndMissingProfiles() {
        List<MockEnvironment> environments = Arrays.asList(
                envWithActive("prod"),
                envWithActive("test"),
                envWithActive("default"),
                new MockEnvironment());
        for (MockEnvironment environment : environments) {
            assertFalse(DebugRawKeysPolicy.isLocalDebugProfile(environment));
            assertTrue(DebugRawKeysPolicy.resolve(environment, CONFIGURED).isEmpty(),
                    "非 dev/local profile 必须返回空白名单");
        }
        assertTrue(DebugRawKeysPolicy.resolve(null, CONFIGURED).isEmpty());
    }

    @Test
    void anyActiveOrDefaultProfileContainingDevOrLocalEnablesKeys() {
        assertEquals(Set.of("token", "note"),
                DebugRawKeysPolicy.resolve(envWithActive("prod", "dev"), CONFIGURED));

        MockEnvironment mixedDefault = new MockEnvironment();
        mixedDefault.setDefaultProfiles("prod", "local");
        assertEquals(Set.of("token", "note"), DebugRawKeysPolicy.resolve(mixedDefault, CONFIGURED));
    }

    @Test
    void normalizesKeysAndHandlesNulls() {
        assertEquals(Collections.emptyList(), DebugRawKeysPolicy.normalize(null));
        assertEquals(Collections.emptyList(), DebugRawKeysPolicy.normalize(Collections.emptyList()));
        assertEquals(Collections.emptyList(), DebugRawKeysPolicy.normalize(Arrays.asList(null, "", "  ")));
        assertEquals(Arrays.asList("a", "b"),
                DebugRawKeysPolicy.normalize(Arrays.asList(" a ", "a", "b", " ", null, " b")));
        assertTrue(DebugRawKeysPolicy.resolve(envWithActive("dev"), null).isEmpty());
        assertTrue(DebugRawKeysPolicy.resolve(envWithActive("dev"), Collections.emptyList()).isEmpty());
        assertTrue(DebugRawKeysPolicy.resolve(envWithActive("dev"), Arrays.asList(" ", null)).isEmpty());
    }

    @Test
    void propertiesSetterNormalizesKeysAndDefaultsToEmpty() {
        FrameworkLogProperties.Api api = new FrameworkLogProperties().getApi();
        assertTrue(api.getDebugRawKeys().isEmpty());

        api.setDebugRawKeys(Arrays.asList(" token ", "token", "", null, "note", " note "));
        assertEquals(Arrays.asList("token", "note"), api.getDebugRawKeys());

        api.setDebugRawKeys(null);
        assertTrue(api.getDebugRawKeys().isEmpty());
    }

    @Test
    void resolvedKeysAreUnmodifiable() {
        Set<String> keys = DebugRawKeysPolicy.resolve(envWithActive("dev"), CONFIGURED);
        assertThrows(UnsupportedOperationException.class, () -> keys.add("other"));
    }
}
