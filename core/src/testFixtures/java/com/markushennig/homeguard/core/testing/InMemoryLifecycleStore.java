package com.markushennig.homeguard.core.testing;

import com.markushennig.homeguard.core.finding.AcceptedBy;
import com.markushennig.homeguard.core.finding.FindingRecord;
import com.markushennig.homeguard.core.finding.LifecycleStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

public class InMemoryLifecycleStore implements LifecycleStore {

    public record Snap(long id, String hash, JsonNode content) {
    }

    public record Accepted(long snapshotId, AcceptedBy by) {
    }

    public final List<Snap> snapshots = new ArrayList<>();
    public final Map<String, Accepted> baselines = new HashMap<>();
    public final List<FindingRecord> findings = new ArrayList<>();

    @Override
    public Optional<StoredBaseline> baseline(String checkId, String assetKey) {
        Accepted b = baselines.get(checkId + "@" + assetKey);
        if (b == null) {
            return Optional.empty();
        }
        Snap s = snapshots.get((int) b.snapshotId() - 1);
        return Optional.of(new StoredBaseline(s.id(), s.hash(), s.content()));
    }

    @Override
    public long saveSnapshot(String checkId, String assetKey, String hash, JsonNode content, Instant at) {
        snapshots.add(new Snap(snapshots.size() + 1, hash, content));
        return snapshots.size();
    }

    @Override
    public void acceptBaseline(String checkId, String assetKey, long snapshotId, AcceptedBy by, Instant at) {
        baselines.put(checkId + "@" + assetKey, new Accepted(snapshotId, by));
    }

    @Override
    public Optional<FindingRecord> activeFinding(String checkId, String assetKey) {
        return findings.stream().filter(f -> f.checkId.equals(checkId) && f.assetKey.equals(assetKey)
                && f.status.active()).findFirst();
    }

    @Override
    public FindingRecord save(FindingRecord finding) {
        if (finding.id == null) {
            finding.id = (long) findings.size() + 1;
            findings.add(finding);
        }
        return finding;
    }
}
