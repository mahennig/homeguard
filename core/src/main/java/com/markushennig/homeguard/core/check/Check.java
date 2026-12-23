package com.markushennig.homeguard.core.check;

import java.time.Duration;
import java.util.Optional;

/**
 * A single check. Implementations are {@code @ApplicationScoped} beans in a plugin module. Checks are read-only
 * towards target systems (ADR-1) and never fix anything (ADR-6).
 */
public interface Check {

    /** Check ID, {@code <area>.<topic>[.<detail>]}, e.g. {@code web.tls.expiry}. */
    String id();

    /** Plugin name as listed under {@code plugins.enabled} in the inventory, e.g. {@code website}. */
    String plugin();

    Area area();

    Kind kind();

    /** Unix cron expression (5 fields); can be overridden in the inventory. */
    String defaultSchedule();

    /** Can be overridden in the inventory. */
    Severity defaultSeverity();

    boolean appliesTo(Asset asset);

    /**
     * Runs the check. Exceptions are recorded as {@code CheckRun.outcome=ERROR}; they never affect other checks.
     * Exception messages must not contain secrets.
     */
    CheckOutcome run(Asset asset, CheckContext ctx) throws Exception;

    /** Upper limit for one run, for checks with slow or rate-limited sources; empty means the engine's default (60 s). */
    default Optional<Duration> timeout() {
        return Optional.empty();
    }

    /** For DETECT checks: which changes raise a finding. */
    default DiffMode diffMode() {
        return DiffMode.ANY;
    }
}
