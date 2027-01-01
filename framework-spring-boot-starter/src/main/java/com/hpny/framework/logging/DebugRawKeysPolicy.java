package com.hpny.framework.logging;

import org.springframework.core.env.Environment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 受控明文调试白名单策略。
 *
 * <p>仅当 Spring active/default profiles 包含 {@code dev} 或 {@code local} 时，
 * {@code framework.logging.api.debug-raw-keys} 才会被解析为有效白名单；其它 profile
 * （如 prod、test，以及未显式激活任何 profile 时的 default）一律返回空集合，
 * 避免生产环境因误配置而输出明文敏感字段。</p>
 */
public final class DebugRawKeysPolicy {

    /** 允许启用明文调试白名单的本地 profile。 */
    private static final Set<String> LOCAL_PROFILES = Set.of("dev", "local");

    private DebugRawKeysPolicy() {
    }

    /**
     * 判断当前环境是否处于允许明文调试的本地 profile（active 或 default profiles 任一包含 dev/local）。
     */
    public static boolean isLocalDebugProfile(Environment environment) {
        if (environment == null) {
            return false;
        }
        return containsLocalProfile(environment.getActiveProfiles())
                || containsLocalProfile(environment.getDefaultProfiles());
    }

    private static boolean containsLocalProfile(String[] profiles) {
        if (profiles == null) {
            return false;
        }
        for (String profile : profiles) {
            if (profile != null && LOCAL_PROFILES.contains(profile.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 规范化配置白名单：忽略 null/空白项，去除首尾空白并按首次出现顺序去重。
     */
    public static List<String> normalize(List<String> configuredKeys) {
        if (configuredKeys == null || configuredKeys.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String key : configuredKeys) {
            if (key == null) {
                continue;
            }
            String trimmed = key.trim();
            if (!trimmed.isEmpty()) {
                normalized.add(trimmed);
            }
        }
        if (normalized.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<>(normalized));
    }

    /**
     * 解析有效白名单：仅 dev/local profile 返回规范化后的白名单，其余 profile 返回空集合。
     */
    public static Set<String> resolve(Environment environment, List<String> configuredKeys) {
        List<String> normalized = normalize(configuredKeys);
        if (normalized.isEmpty() || !isLocalDebugProfile(environment)) {
            return Collections.emptySet();
        }
        return Collections.unmodifiableSet(new LinkedHashSet<>(normalized));
    }
}
