package com.markushennig.homeguard.core.finding;

import java.time.Instant;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/** Persistence used by {@link FindingLifecycle}. */
public interface LifecycleStore {

    record StoredBaseline(long snapshotId, String hash, JsonNode content) {
    }

    Optional<StoredBaseline> baseline(String checkId, String assetKey);

    /** Stores a snapshot and returns its ID. */
    long saveSnapshot(String checkId, String assetKey, String hash, JsonNode content, Instant at);

    void acceptBaseline(String checkId, String assetKey, long snapshotId, AcceptedBy by, Instant at);

    /** The OPEN or ACKNOWLEDGED finding of this check on this asset. */
    Optional<FindingRecord> activeFinding(String checkId, String assetKey);

    /** Inserts (id null) or updates a finding; returns it with its ID set. */
    FindingRecord save(FindingRecord finding);
}
