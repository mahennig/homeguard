package com.markushennig.homeguard.core.secret;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Reference to a secret, written as {@code ${ENV_VAR}} in the inventory. Holds only the name, never the value,
 * so it is safe to log.
 */
public final class SecretRef {

    public static final Pattern PATTERN = Pattern.compile("^\\$\\{([A-Z][A-Z0-9_]*)}$");

    private final String name;

    private SecretRef(String name) {
        this.name = name;
    }

    public static SecretRef ofName(String name) {
        return new SecretRef(Objects.requireNonNull(name));
    }

    @JsonCreator
    public static SecretRef parse(String reference) {
        var matcher = PATTERN.matcher(reference == null ? "" : reference);
        if (!matcher.matches()) {
            // never echo the value: it may be a plain-text secret
            throw new IllegalArgumentException("not a secret reference of the form ${ENV_VAR}");
        }
        return new SecretRef(matcher.group(1));
    }

    public static boolean isReference(String value) {
        return value != null && PATTERN.matcher(value).matches();
    }

    public String name() {
        return name;
    }

    @JsonValue
    @Override
    public String toString() {
        return "${" + name + "}";
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SecretRef other && other.name.equals(name);
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }
}
