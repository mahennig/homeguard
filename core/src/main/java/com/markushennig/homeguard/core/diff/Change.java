package com.markushennig.homeguard.core.diff;

import tools.jackson.databind.JsonNode;

/**
 * One difference between baseline and snapshot.
 *
 * @param path   location, e.g. {@code records.A} or {@code scripts[]} for set elements
 * @param before value in the baseline (null for ADDED)
 * @param after  value in the snapshot (null for REMOVED)
 */
public record Change(Op op, String path, JsonNode before, JsonNode after) {

    public enum Op {
        ADDED, REMOVED, CHANGED
    }

    /** One line for mails and logs, e.g. {@code + scripts[]: "https://evil.example"}. */
    public String describe() {
        return switch (op) {
            case ADDED -> "+ " + path + ": " + Normalizer.canonical(after);
            case REMOVED -> "- " + path + ": " + Normalizer.canonical(before);
            case CHANGED -> "~ " + path + ": " + Normalizer.canonical(before) + " -> " + Normalizer.canonical(after);
        };
    }
}
