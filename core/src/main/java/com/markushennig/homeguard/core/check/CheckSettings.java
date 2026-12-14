package com.markushennig.homeguard.core.check;

import java.util.List;
import java.util.Map;

/** Effective settings of one check on one asset, after applying all overrides. */
public record CheckSettings(boolean enabled, Severity severity, String schedule, Map<String, Object> params) {

    public CheckSettings {
        params = params == null ? Map.of() : Map.copyOf(params);
    }

    public int intParam(String name, int defaultValue) {
        Object value = params.get(name);
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value instanceof String s && !s.isBlank()) {
            return Integer.parseInt(s.trim());
        }
        return defaultValue;
    }

    public String stringParam(String name, String defaultValue) {
        Object value = params.get(name);
        return value == null ? defaultValue : value.toString();
    }

    public List<String> listParam(String name, List<String> defaultValue) {
        Object value = params.get(name);
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        if (value instanceof String s && !s.isBlank()) {
            return List.of(s.split("\\s*,\\s*"));
        }
        return defaultValue;
    }
}
