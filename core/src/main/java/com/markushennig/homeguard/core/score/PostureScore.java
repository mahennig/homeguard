package com.markushennig.homeguard.core.score;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import java.util.Collection;
import java.util.OptionalInt;

/**
 * Score 0–100 from the latest posture results, weighted by severity. PASS counts fully, WARN half, FAIL not at all;
 * UNKNOWN is left out. Rounded down, so 100 always means that everything passed.
 */
public final class PostureScore {

    public record Item(Severity severity, Status status) {
    }

    private PostureScore() {
    }

    /** Empty if there is no usable result. */
    public static OptionalInt of(Collection<Item> items) {
        int total = 0;
        int reached = 0;
        for (Item item : items) {
            if (item.status() == Status.UNKNOWN) {
                continue;
            }
            int weight = weight(item.severity());
            total += 2 * weight;
            reached += switch (item.status()) {
                case PASS -> 2 * weight;
                case WARN -> weight;
                case FAIL, UNKNOWN -> 0;
            };
        }
        return total == 0 ? OptionalInt.empty() : OptionalInt.of(100 * reached / total);
    }

    private static int weight(Severity severity) {
        return switch (severity) {
            case CRITICAL -> 8;
            case HIGH -> 4;
            case MEDIUM -> 2;
            case LOW -> 1;
        };
    }
}
