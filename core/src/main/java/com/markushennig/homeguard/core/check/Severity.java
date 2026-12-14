package com.markushennig.homeguard.core.check;

/** Severity of a finding. Ordered from most to least severe. */
public enum Severity {
    CRITICAL, HIGH, MEDIUM, LOW;

    /** The next lower severity, or LOW if this is already the lowest. */
    public Severity lower() {
        return this == LOW ? LOW : values()[ordinal() + 1];
    }

    public boolean atLeast(Severity other) {
        return ordinal() <= other.ordinal();
    }
}
