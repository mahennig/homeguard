package com.markushennig.homeguard.core.engine;

import com.markushennig.homeguard.core.check.CheckOutcome;
import java.time.Instant;

/**
 * Result of one check run.
 *
 * @param outcome  OK if the check returned a result of the right kind, ERROR otherwise
 * @param result   the check's result; null on ERROR
 * @param error    description of the error; null on OK. Never contains secrets.
 */
public record RunResult(Instant startedAt, long durationMs, RunOutcome outcome, CheckOutcome result, String error) {

    public static RunResult ok(Instant startedAt, long durationMs, CheckOutcome result) {
        return new RunResult(startedAt, durationMs, RunOutcome.OK, result, null);
    }

    public static RunResult error(Instant startedAt, long durationMs, String error) {
        return new RunResult(startedAt, durationMs, RunOutcome.ERROR, null, error);
    }
}
