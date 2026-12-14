package com.markushennig.homeguard.core.finding;

/** Lifecycle state of a finding. OPEN and ACKNOWLEDGED count as active. */
public enum FindingStatus {
    OPEN, ACKNOWLEDGED, EXPECTED, RESOLVED;

    public boolean active() {
        return this == OPEN || this == ACKNOWLEDGED;
    }
}
