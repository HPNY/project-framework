package com.hpny.framework.web;

import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CorsConfigTest {

    @Test
    void acceptsExplicitOriginsWithCredentials() {
        FrameworkWebProperties properties = new FrameworkWebProperties();
        properties.getCors().setAllowCredentials(true);
        properties.getCors().setAllowedOriginPatterns(Collections.singletonList("https://admin.example.com"));

        assertDoesNotThrow(() -> new CorsConfig(properties));
    }

    @Test
    void rejectsMissingOriginsAndWildcardWithCredentials() {
        FrameworkWebProperties missingOrigins = new FrameworkWebProperties();
        assertThrows(IllegalStateException.class, () -> new CorsConfig(missingOrigins));

        FrameworkWebProperties wildcardWithCredentials = new FrameworkWebProperties();
        wildcardWithCredentials.getCors().setAllowCredentials(true);
        wildcardWithCredentials.getCors().setAllowedOriginPatterns(Collections.singletonList("*"));
        assertThrows(IllegalStateException.class, () -> new CorsConfig(wildcardWithCredentials));
    }

    @Test
    void rejectsWildcardSubdomainPatternWithCredentialsAtStartup() {
        FrameworkWebProperties properties = new FrameworkWebProperties();
        properties.getCors().setAllowCredentials(true);
        properties.getCors().setAllowedOriginPatterns(
                Collections.singletonList("https://*.example.com"));

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> new CorsConfig(properties));
        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("通配符"));
    }

    @Test
    void allowsWildcardSubdomainPatternWithoutCredentials() {
        FrameworkWebProperties properties = new FrameworkWebProperties();
        properties.getCors().setAllowCredentials(false);
        properties.getCors().setAllowedOriginPatterns(
                Collections.singletonList("https://*.example.com"));

        assertDoesNotThrow(() -> new CorsConfig(properties));
    }

    @Test
    void rejectsNullAndBlankOriginsAtStartup() {
        FrameworkWebProperties nullOrigin = new FrameworkWebProperties();
        nullOrigin.getCors().setAllowedOriginPatterns(Collections.singletonList(null));
        assertThrows(IllegalStateException.class, () -> new CorsConfig(nullOrigin));

        FrameworkWebProperties blankOrigin = new FrameworkWebProperties();
        blankOrigin.getCors().setAllowedOriginPatterns(Collections.singletonList("   "));
        assertThrows(IllegalStateException.class, () -> new CorsConfig(blankOrigin));
    }
}
