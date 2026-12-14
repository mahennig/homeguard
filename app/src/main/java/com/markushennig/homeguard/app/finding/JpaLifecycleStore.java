package com.markushennig.homeguard.app.finding;

import com.markushennig.homeguard.app.persistence.AssetEntity;
import com.markushennig.homeguard.app.persistence.BaselineEntity;
import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.app.persistence.SnapshotEntity;
import com.markushennig.homeguard.core.finding.AcceptedBy;
import com.markushennig.homeguard.core.finding.FindingRecord;
import com.markushennig.homeguard.core.finding.LifecycleStore;
import java.time.Instant;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@link LifecycleStore} on the JPA entities; must be used inside a transaction. */
public class JpaLifecycleStore implements LifecycleStore {

    static final JsonMapper JSON = JsonMapper.builder().build();

    private final CheckRunEntity run;

    /** @param run the check run new snapshots belong to; may be null (e.g. when accepting from the dashboard) */
    public JpaLifecycleStore(CheckRunEntity run) {
        this.run = run;
    }

    private static AssetEntity asset(String key) {
        return AssetEntity.findByKey(key).orElseThrow(() -> new IllegalStateException("unknown asset " + key));
    }

    @Override
    public Optional<StoredBaseline> baseline(String checkId, String assetKey) {
        return BaselineEntity.findFor(checkId, asset(assetKey)).map(b -> new StoredBaseline(b.snapshot.id,
                b.snapshot.contentHash, JSON.readTree(b.snapshot.content)));
    }

    @Override
    public long saveSnapshot(String checkId, String assetKey, String hash, JsonNode content, Instant at) {
        var snapshot = new SnapshotEntity();
        snapshot.checkRun = run;
        snapshot.checkId = checkId;
        snapshot.asset = asset(assetKey);
        snapshot.createdAt = at;
        snapshot.contentHash = hash;
        snapshot.content = JSON.writeValueAsString(content);
        snapshot.persist();
        return snapshot.id;
    }

    @Override
    public void acceptBaseline(String checkId, String assetKey, long snapshotId, AcceptedBy by, Instant at) {
        AssetEntity asset = asset(assetKey);
        BaselineEntity baseline = BaselineEntity.findFor(checkId, asset).orElseGet(BaselineEntity::new);
        baseline.checkId = checkId;
        baseline.asset = asset;
        baseline.snapshot = SnapshotEntity.findById(snapshotId);
        baseline.acceptedAt = at;
        baseline.acceptedBy = by;
        baseline.persist();
    }

    @Override
    public Optional<FindingRecord> activeFinding(String checkId, String assetKey) {
        return FindingEntity.findActive(checkId, asset(assetKey)).map(JpaLifecycleStore::toRecord);
    }

    @Override
    public FindingRecord save(FindingRecord record) {
        FindingEntity entity = record.id == null ? new FindingEntity() : FindingEntity.findById(record.id);
        entity.checkId = record.checkId;
        entity.asset = asset(record.assetKey);
        entity.severity = record.severity;
        entity.title = record.title;
        entity.details = record.details == null ? "{}" : JSON.writeValueAsString(record.details);
        entity.fixHint = record.fixHint;
        entity.status = record.status;
        entity.snapshotHash = record.snapshotHash;
        entity.firstSeen = record.firstSeen;
        entity.lastSeen = record.lastSeen;
        entity.notifiedAt = record.notifiedAt;
        entity.resolvedAt = record.resolvedAt;
        // flush so that the partial unique index is checked within this run
        entity.persistAndFlush();
        record.id = entity.id;
        return record;
    }

    static FindingRecord toRecord(FindingEntity e) {
        var r = new FindingRecord();
        r.id = e.id;
        r.checkId = e.checkId;
        r.assetKey = e.asset.key;
        r.severity = e.severity;
        r.title = e.title;
        r.details = JSON.readTree(e.details);
        r.fixHint = e.fixHint;
        r.status = e.status;
        r.snapshotHash = e.snapshotHash;
        r.firstSeen = e.firstSeen;
        r.lastSeen = e.lastSeen;
        r.notifiedAt = e.notifiedAt;
        r.resolvedAt = e.resolvedAt;
        return r;
    }
}
