package com.markushennig.homeguard.core.engine;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs a single check with a timeout, by default the engine's, otherwise {@link Check#timeout()}. Never throws: every failure, including a timeout or a result of the wrong
 * kind, becomes {@link RunOutcome#ERROR}.
 */
public class CheckRunner implements AutoCloseable {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);
    private static final int MAX_ERROR_LENGTH = 1000;

    private final ExecutorService executor;
    private final Duration timeout;
    private final Clock clock;

    public CheckRunner(Duration timeout, Clock clock) {
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
        this.timeout = timeout;
        this.clock = clock;
    }

    public RunResult run(Check check, Asset asset, CheckContext ctx) {
        Duration limit = check.timeout().orElse(timeout);
        Instant started = clock.instant();
        long t0 = System.nanoTime();
        Future<CheckOutcome> future = executor.submit(() -> check.run(asset, ctx));
        try {
            CheckOutcome outcome = future.get(limit.toMillis(), TimeUnit.MILLISECONDS);
            long ms = elapsedMs(t0);
            if (outcome == null) {
                return RunResult.error(started, ms, "check returned no result");
            }
            boolean expectedKind = check.kind() == Kind.POSTURE
                    ? outcome instanceof CheckOutcome.Posture
                    : outcome instanceof CheckOutcome.Snapshot;
            if (!expectedKind) {
                return RunResult.error(started, ms, check.kind() + " check returned " + outcome.getClass().getSimpleName());
            }
            return RunResult.ok(started, ms, outcome);
        } catch (TimeoutException e) {
            future.cancel(true);
            return RunResult.error(started, elapsedMs(t0), "timed out after " + limit.toSeconds() + " s");
        } catch (ExecutionException e) {
            return RunResult.error(started, elapsedMs(t0), describe(e.getCause()));
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return RunResult.error(started, elapsedMs(t0), "interrupted");
        }
    }

    static String describe(Throwable t) {
        String text = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
        Throwable cause = t.getCause();
        if (cause != null && cause != t && cause.getMessage() != null) {
            text += " (caused by " + cause.getClass().getSimpleName() + ": " + cause.getMessage() + ")";
        }
        return text.length() > MAX_ERROR_LENGTH ? text.substring(0, MAX_ERROR_LENGTH) + "…" : text;
    }

    private static long elapsedMs(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
