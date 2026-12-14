package com.markushennig.homeguard.core.check;

import java.util.Objects;
import tools.jackson.databind.JsonNode;

/** What a check returns: a posture result (POSTURE checks) or a normalized snapshot (DETECT checks). */
public sealed interface CheckOutcome {

    static Posture pass(String message) {
        return new Posture(Status.PASS, message, null);
    }

    static Posture warn(String message, String fixHint) {
        return new Posture(Status.WARN, message, fixHint);
    }

    static Posture fail(String message, String fixHint) {
        return new Posture(Status.FAIL, message, fixHint);
    }

    static Posture posture(Status status, String message, String fixHint) {
        return new Posture(status, message, fixHint);
    }

    static Snapshot snapshot(JsonNode normalizedContent) {
        return new Snapshot(normalizedContent);
    }

    record Posture(Status status, String message, String fixHint) implements CheckOutcome {
        public Posture {
            Objects.requireNonNull(status);
            Objects.requireNonNull(message);
        }
    }

    /** Content must already be normalized (sorted, volatile fields removed), see {@code Normalizer}. */
    record Snapshot(JsonNode content) implements CheckOutcome {
        public Snapshot {
            Objects.requireNonNull(content);
        }
    }
}
