package com.markushennig.homeguard.core.finding;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.diff.Change;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Explains a detected change by an action of the owner, e.g. a successful deploy shortly before. A correlated change
 * becomes an EXPECTED finding and its snapshot the new baseline, without an alert.
 */
public interface Correlator {

    /** @return a human readable reason if the change is explained, e.g. "deploy workflow run 123 succeeded at ..." */
    Optional<String> correlate(Check check, Asset asset, List<Change> changes, Instant detectedAt, CheckContext ctx)
            throws Exception;
}
