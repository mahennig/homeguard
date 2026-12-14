package com.markushennig.homeguard.app.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.engine.RunOutcome;
import com.markushennig.homeguard.core.finding.AcceptedBy;
import com.markushennig.homeguard.core.finding.FindingStatus;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Exercises every table of the Flyway schema against a real PostgreSQL. */
@QuarkusTest
class PersistenceIT {

    @Inject
    AssetSync assetSync;

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Test
    void persistsTheWholeDataModel() {
        assetSync.sync(List.of(new Asset("website:persist.example.test", Area.WEBSITE, "website",
                "persist.example.test", Map.of(), Map.of("domain", "persist.example.test"))));

        QuarkusTransaction.requiringNew().run(() -> {
            AssetEntity asset = AssetEntity.findByKey("website:persist.example.test").orElseThrow();
            assertThat(asset.attributes).contains("persist.example.test");

            var run = new CheckRunEntity();
            run.checkId = "web.test";
            run.asset = asset;
            run.startedAt = NOW;
            run.durationMs = 12;
            run.outcome = RunOutcome.OK;
            run.persist();

            var posture = new PostureResultEntity();
            posture.checkRun = run;
            posture.status = Status.WARN;
            posture.message = "header missing";
            posture.fixHint = "add it";
            posture.persist();

            var snapshot = new SnapshotEntity();
            snapshot.checkRun = run;
            snapshot.checkId = "web.test";
            snapshot.asset = asset;
            snapshot.createdAt = NOW;
            snapshot.contentHash = "a".repeat(64);
            snapshot.content = "{\"b\":[1,2]}";
            snapshot.persist();

            var baseline = new BaselineEntity();
            baseline.checkId = "web.test";
            baseline.asset = asset;
            baseline.snapshot = snapshot;
            baseline.acceptedAt = NOW;
            baseline.acceptedBy = AcceptedBy.SYSTEM;
            baseline.persist();

            persistFinding(asset);

            var device = new AgentDeviceEntity();
            device.name = "laptop-test";
            device.tokenHash = "f".repeat(64);
            device.persist();
        });

        QuarkusTransaction.requiringNew().run(() -> {
            AssetEntity asset = AssetEntity.findByKey("website:persist.example.test").orElseThrow();
            BaselineEntity baseline = BaselineEntity.findFor("web.test", asset).orElseThrow();
            assertThat(baseline.snapshot.content).contains("\"b\"");
            assertThat(baseline.acceptedAt).isEqualTo(NOW);
            FindingEntity finding = FindingEntity.findActive("web.test", asset).orElseThrow();
            assertThat(finding.severity).isEqualTo(Severity.HIGH);
            assertThat(finding.details).contains("diff");
        });
    }

    @Test
    void atMostOneActiveFindingPerCheckAndAsset() {
        assetSync.sync(List.of(new Asset("website:unique.example.test", Area.WEBSITE, "website",
                "unique.example.test", Map.of(), null)));
        QuarkusTransaction.requiringNew().run(() -> persistFinding(AssetEntity.findByKey("website:unique.example.test").orElseThrow()));

        assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(
                () -> persistFinding(AssetEntity.findByKey("website:unique.example.test").orElseThrow())))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void assetsMissingFromTheInventoryAreDeactivated() {
        assetSync.sync(List.of(new Asset("site:old", Area.NETWORK, "unmanaged", "old", Map.of(), null)));
        assetSync.sync(List.of(new Asset("site:new", Area.NETWORK, "unmanaged", "new", Map.of(), null)));

        QuarkusTransaction.requiringNew().run(() -> {
            assertThat(AssetEntity.findByKey("site:old").orElseThrow().active).isFalse();
            assertThat(AssetEntity.findByKey("site:new").orElseThrow().active).isTrue();
        });
    }

    private static void persistFinding(AssetEntity asset) {
        var finding = new FindingEntity();
        finding.checkId = "web.test";
        finding.asset = asset;
        finding.severity = Severity.HIGH;
        finding.title = "changed";
        finding.details = "{\"diff\":[]}";
        finding.status = FindingStatus.OPEN;
        finding.firstSeen = NOW;
        finding.lastSeen = NOW;
        finding.persistAndFlush();
    }
}
