package com.markushennig.homeguard.core.finding;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.diff.Change;
import com.markushennig.homeguard.core.diff.Hashing;
import com.markushennig.homeguard.core.diff.JsonDiff;
import com.markushennig.homeguard.core.diff.Normalizer;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jboss.logging.Logger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Baseline, diff and finding lifecycle (ARCHITECTURE.md, "Baseline, diff and change correlation").
 *
 * <p>DETECT: the first snapshot becomes the baseline without a finding. A different hash produces a structured diff
 * and exactly one finding; repeating the same change only updates {@code lastSeen}. A further change while the
 * finding is open updates it, reopens it if it was acknowledged, and notifies again. Returning to the baseline resolves the finding. Correlated changes
 * become EXPECTED and are accepted as the new baseline.
 *
 * <p>POSTURE: FAIL opens a finding with the configured severity, WARN one level lower; PASS resolves it. Escalation
 * (e.g. WARN to FAIL) notifies again.
 */
public class FindingLifecycle {

    private static final Logger LOG = Logger.getLogger(FindingLifecycle.class);
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final List<Correlator> correlators;

    public FindingLifecycle(List<Correlator> correlators) {
        this.correlators = List.copyOf(correlators);
    }

    public LifecycleEvent onSnapshot(LifecycleStore store, Check check, Asset asset, Severity severity,
            CheckOutcome.Snapshot snapshot, CheckContext ctx, Instant now) {
        JsonNode content = Normalizer.normalize(snapshot.content());
        String hash = Hashing.hash(content);
        String checkId = check.id();
        Optional<LifecycleStore.StoredBaseline> baseline = store.baseline(checkId, asset.key());
        Optional<FindingRecord> active = store.activeFinding(checkId, asset.key());

        if (baseline.isEmpty()) {
            long id = store.saveSnapshot(checkId, asset.key(), hash, content, now);
            store.acceptBaseline(checkId, asset.key(), id, AcceptedBy.SYSTEM, now);
            return LifecycleEvent.of(LifecycleEvent.Type.BASELINE_CREATED);
        }
        if (baseline.get().hash().equals(hash)) {
            return active.map(f -> resolve(store, f, now)).orElse(LifecycleEvent.of(LifecycleEvent.Type.NONE));
        }

        List<Change> changes = JsonDiff.diff(baseline.get().content(), content);
        if (check.diffMode() == DiffMode.ADDITIONS_ONLY
                && changes.stream().allMatch(c -> c.op() == Change.Op.REMOVED)) {
            long id = store.saveSnapshot(checkId, asset.key(), hash, content, now);
            store.acceptBaseline(checkId, asset.key(), id, AcceptedBy.SYSTEM, now);
            active.ifPresent(f -> resolve(store, f, now));
            return LifecycleEvent.of(LifecycleEvent.Type.BASELINE_ACCEPTED);
        }
        if (active.isPresent() && hash.equals(active.get().snapshotHash)) {
            FindingRecord f = active.get();
            f.lastSeen = now;
            return new LifecycleEvent(LifecycleEvent.Type.FINDING_UPDATED, store.save(f), false);
        }

        long snapshotId = store.saveSnapshot(checkId, asset.key(), hash, content, now);
        Optional<String> correlation = correlate(check, asset, changes, now, ctx);
        if (correlation.isPresent()) {
            store.acceptBaseline(checkId, asset.key(), snapshotId, AcceptedBy.CORRELATION, now);
            active.ifPresent(f -> {
                f.status = FindingStatus.EXPECTED;
                f.lastSeen = now;
                f.resolvedAt = now;
                store.save(f);
            });
            FindingRecord expected = newFinding(check, asset, severity, changes, hash, snapshotId, now);
            expected.status = FindingStatus.EXPECTED;
            expected.resolvedAt = now;
            ((ObjectNode) expected.details).put("correlation", correlation.get());
            return new LifecycleEvent(LifecycleEvent.Type.EXPECTED, store.save(expected), false);
        }

        if (active.isPresent()) {
            FindingRecord f = active.get();
            f.details = details(changes, hash, snapshotId);
            f.title = title(check, asset, changes);
            f.snapshotHash = hash;
            f.lastSeen = now;
            f.severity = moreSevere(f.severity, severity);
            f.status = FindingStatus.OPEN; // an acknowledgement covers only the change the person has seen
            f.notifiedAt = null;
            return new LifecycleEvent(LifecycleEvent.Type.FINDING_ESCALATED, store.save(f), true);
        }
        FindingRecord created = newFinding(check, asset, severity, changes, hash, snapshotId, now);
        return new LifecycleEvent(LifecycleEvent.Type.FINDING_OPENED, store.save(created), true);
    }

    public LifecycleEvent onPosture(LifecycleStore store, Check check, Asset asset, Severity severity,
            CheckOutcome.Posture posture, Instant now) {
        Optional<FindingRecord> active = store.activeFinding(check.id(), asset.key());
        if (posture.status() == Status.PASS) {
            return active.map(f -> resolve(store, f, now)).orElse(LifecycleEvent.of(LifecycleEvent.Type.NONE));
        }
        if (posture.status() == Status.UNKNOWN) {
            return LifecycleEvent.of(LifecycleEvent.Type.NONE);
        }
        Severity effective = posture.status() == Status.FAIL ? severity : severity.lower();
        ObjectNode details = NODES.objectNode();
        details.put("status", posture.status().name());
        details.put("message", posture.message());

        if (active.isPresent()) {
            FindingRecord f = active.get();
            boolean escalated = effective.ordinal() < f.severity.ordinal();
            f.title = posture.message();
            f.details = details;
            f.fixHint = posture.fixHint();
            f.lastSeen = now;
            if (escalated) {
                f.severity = effective;
                f.status = FindingStatus.OPEN;
                f.notifiedAt = null;
            }
            return new LifecycleEvent(escalated ? LifecycleEvent.Type.FINDING_ESCALATED
                    : LifecycleEvent.Type.FINDING_UPDATED, store.save(f), escalated);
        }
        var f = new FindingRecord();
        f.checkId = check.id();
        f.assetKey = asset.key();
        f.severity = effective;
        f.title = posture.message();
        f.details = details;
        f.fixHint = posture.fixHint();
        f.status = FindingStatus.OPEN;
        f.firstSeen = now;
        f.lastSeen = now;
        return new LifecycleEvent(LifecycleEvent.Type.FINDING_OPENED, store.save(f), true);
    }

    private Optional<String> correlate(Check check, Asset asset, List<Change> changes, Instant now, CheckContext ctx) {
        for (Correlator correlator : correlators) {
            try {
                Optional<String> reason = correlator.correlate(check, asset, changes, now, ctx);
                if (reason.isPresent()) {
                    return reason;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            } catch (Exception e) {
                // a failing correlation source must not suppress the alert
                LOG.warnf("%s: correlator %s failed: %s", check.id(), correlator.getClass().getSimpleName(),
                        e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        return Optional.empty();
    }

    private static LifecycleEvent resolve(LifecycleStore store, FindingRecord f, Instant now) {
        f.status = FindingStatus.RESOLVED;
        f.resolvedAt = now;
        f.lastSeen = now;
        return new LifecycleEvent(LifecycleEvent.Type.FINDING_RESOLVED, store.save(f), false);
    }

    private static FindingRecord newFinding(Check check, Asset asset, Severity severity, List<Change> changes,
            String hash, long snapshotId, Instant now) {
        var f = new FindingRecord();
        f.checkId = check.id();
        f.assetKey = asset.key();
        f.severity = severity;
        f.title = title(check, asset, changes);
        f.details = details(changes, hash, snapshotId);
        f.status = FindingStatus.OPEN;
        f.snapshotHash = hash;
        f.firstSeen = now;
        f.lastSeen = now;
        return f;
    }

    private static String title(Check check, Asset asset, List<Change> changes) {
        return check.id() + " changed on " + asset.name() + " (" + JsonDiff.summary(changes) + ")";
    }

    private static ObjectNode details(List<Change> changes, String hash, long snapshotId) {
        ObjectNode details = NODES.objectNode();
        details.put("summary", JsonDiff.summary(changes));
        details.set("diff", JsonDiff.toJson(changes));
        details.put("snapshotHash", hash);
        details.put("snapshotId", snapshotId);
        return details;
    }

    private static Severity moreSevere(Severity a, Severity b) {
        return a.ordinal() <= b.ordinal() ? a : b;
    }
}
