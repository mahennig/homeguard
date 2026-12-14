package com.markushennig.homeguard.core.inventory;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.markushennig.homeguard.core.check.Severity;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Override for one check (or a wildcard such as {@code web.*}): {@code enabled}, {@code severity}, {@code schedule}
 * and check-specific parameters such as {@code warn_days}.
 */
public final class CheckOverride {

    private final Boolean enabled;
    private final Severity severity;
    private final String schedule;
    private final Map<String, Object> params = new LinkedHashMap<>();

    @JsonCreator
    public CheckOverride(@JsonProperty("enabled") Boolean enabled, @JsonProperty("severity") Severity severity,
            @JsonProperty("schedule") String schedule) {
        this.enabled = enabled;
        this.severity = severity;
        this.schedule = schedule;
    }

    public static CheckOverride of(Boolean enabled, Severity severity, String schedule, Map<String, Object> params) {
        var o = new CheckOverride(enabled, severity, schedule);
        if (params != null) {
            o.params.putAll(params);
        }
        return o;
    }

    @JsonAnySetter
    void param(String key, Object value) {
        params.put(key, value);
    }

    public Optional<Boolean> enabled() {
        return Optional.ofNullable(enabled);
    }

    public Optional<Severity> severity() {
        return Optional.ofNullable(severity);
    }

    public Optional<String> schedule() {
        return Optional.ofNullable(schedule);
    }

    public Map<String, Object> params() {
        return Map.copyOf(params);
    }
}
