package com.markushennig.homeguard.core.finding;

/**
 * What the lifecycle did with a run result.
 *
 * @param finding the finding concerned, or null
 * @param alert   true if the finding must be routed to the alert channels
 */
public record LifecycleEvent(Type type, FindingRecord finding, boolean alert) {

    public enum Type {
        NONE, BASELINE_CREATED, BASELINE_ACCEPTED, FINDING_OPENED, FINDING_UPDATED, FINDING_ESCALATED, FINDING_RESOLVED,
        EXPECTED
    }

    static LifecycleEvent of(Type type) {
        return new LifecycleEvent(type, null, false);
    }
}
