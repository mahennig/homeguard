package com.markushennig.homeguard.core.finding;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.testing.InMemoryLifecycleStore;
import com.markushennig.homeguard.core.testing.StubCheck;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class FindingLifecycleTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Asset ASSET = new Asset("website:example.test", Area.WEBSITE, "website", "example.test", Map.of(), null);
    private static final StubCheck DETECT = new StubCheck("dns.records", "website", Area.WEBSITE, Kind.DETECT,
            Severity.CRITICAL, (a, c) -> null);
    private static final StubCheck POSTURE = StubCheck.website("web.headers", Severity.MEDIUM);
    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private final InMemoryLifecycleStore store = new InMemoryLifecycleStore();
    private final FindingLifecycle lifecycle = new FindingLifecycle(List.of());
    private final TestContext ctx = TestContext.of(Clock.systemUTC());

    /** A DETECT check that only alerts on additions. */
    private static final class AdditionsOnly implements Check {
        @Override public String id() { return "ct.new-certs"; }
        @Override public String plugin() { return "website"; }
        @Override public Area area() { return Area.WEBSITE; }
        @Override public Kind kind() { return Kind.DETECT; }
        @Override public String defaultSchedule() { return "0 * * * *"; }
        @Override public Severity defaultSeverity() { return Severity.HIGH; }
        @Override public boolean appliesTo(Asset asset) { return true; }
        @Override public CheckOutcome run(Asset asset, CheckContext ctx) { return null; }
        @Override public DiffMode diffMode() { return DiffMode.ADDITIONS_ONLY; }
    }

    private LifecycleEvent snapshot(FindingLifecycle lc, Check check, String json, Instant at) {
        return lc.onSnapshot(store, check, ASSET, Severity.CRITICAL, CheckOutcome.snapshot(JSON.readTree(json)), ctx, at);
    }

    private LifecycleEvent snapshot(String json, Instant at) {
        return snapshot(lifecycle, DETECT, json, at);
    }

    @Test
    void firstRunBecomesBaselineWithoutFinding() {
        LifecycleEvent event = snapshot("{\"A\":[\"192.0.2.1\"]}", T0);

        assertThat(event.type()).isEqualTo(LifecycleEvent.Type.BASELINE_CREATED);
        assertThat(store.findings).isEmpty();
        assertThat(store.baselines.get("dns.records@website:example.test").by()).isEqualTo(AcceptedBy.SYSTEM);
    }

    @Test
    void changeRaisesExactlyOneFindingAndRepeatOnlyUpdatesLastSeen() {
        snapshot("{\"A\":[\"192.0.2.1\"]}", T0);

        LifecycleEvent changed = snapshot("{\"A\":[\"192.0.2.1\",\"198.51.100.7\"]}", T0.plusSeconds(3600));
        assertThat(changed.type()).isEqualTo(LifecycleEvent.Type.FINDING_OPENED);
        assertThat(changed.alert()).isTrue();
        assertThat(store.findings).hasSize(1);
        FindingRecord finding = store.findings.get(0);
        assertThat(finding.status).isEqualTo(FindingStatus.OPEN);
        assertThat(finding.severity).isEqualTo(Severity.CRITICAL);
        assertThat(finding.details.get("diff").get(0).get("op").asString()).isEqualTo("ADDED");
        assertThat(finding.details.get("diff").get(0).get("after").asString()).isEqualTo("198.51.100.7");

        LifecycleEvent repeated = snapshot("{\"A\":[\"198.51.100.7\",\"192.0.2.1\"]}", T0.plusSeconds(7200));
        assertThat(repeated.type()).isEqualTo(LifecycleEvent.Type.FINDING_UPDATED);
        assertThat(repeated.alert()).isFalse();
        assertThat(store.findings).hasSize(1);
        assertThat(finding.lastSeen).isEqualTo(T0.plusSeconds(7200));
        assertThat(finding.firstSeen).isEqualTo(T0.plusSeconds(3600));
        assertThat(store.snapshots).as("repeat stores no new snapshot").hasSize(2);
    }

    @Test
    void furtherChangeWhileOpenUpdatesTheSameFindingAndNotifiesAgain() {
        snapshot("{\"A\":[\"192.0.2.1\"]}", T0);
        snapshot("{\"A\":[\"192.0.2.2\"]}", T0.plusSeconds(60));
        store.findings.get(0).notifiedAt = T0.plusSeconds(61);

        LifecycleEvent event = snapshot("{\"A\":[\"192.0.2.3\"]}", T0.plusSeconds(120));

        assertThat(event.type()).isEqualTo(LifecycleEvent.Type.FINDING_ESCALATED);
        assertThat(event.alert()).isTrue();
        assertThat(store.findings).hasSize(1);
        assertThat(store.findings.get(0).notifiedAt).isNull();
    }

    @Test
    void acknowledgementCoversOnlyTheChangeThePersonHasSeen() {
        snapshot("{\"A\":[\"192.0.2.1\"]}", T0);
        snapshot("{\"A\":[\"192.0.2.2\"]}", T0.plusSeconds(60));
        FindingRecord finding = store.findings.get(0);
        finding.status = FindingStatus.ACKNOWLEDGED;

        snapshot("{\"A\":[\"192.0.2.2\"]}", T0.plusSeconds(120));
        assertThat(finding.status).as("same change").isEqualTo(FindingStatus.ACKNOWLEDGED);

        snapshot("{\"A\":[\"192.0.2.3\"]}", T0.plusSeconds(180));
        assertThat(finding.status).as("another change").isEqualTo(FindingStatus.OPEN);
    }

    @Test
    void revertToBaselineResolvesTheFinding() {
        snapshot("{\"A\":[\"192.0.2.1\"]}", T0);
        snapshot("{\"A\":[\"192.0.2.2\"]}", T0.plusSeconds(60));

        LifecycleEvent event = snapshot("{\"A\":[\"192.0.2.1\"]}", T0.plusSeconds(120));

        assertThat(event.type()).isEqualTo(LifecycleEvent.Type.FINDING_RESOLVED);
        assertThat(store.findings.get(0).status).isEqualTo(FindingStatus.RESOLVED);
    }

    @Test
    void correlatedChangeIsExpectedAndAcceptedAsBaseline() {
        var correlating = new FindingLifecycle(List.of((check, asset, changes, at, c) -> Optional.of("deploy run 42")));
        snapshot(correlating, DETECT, "{\"html\":\"aaa\"}", T0);

        LifecycleEvent event = snapshot(correlating, DETECT, "{\"html\":\"bbb\"}", T0.plusSeconds(60));

        assertThat(event.type()).isEqualTo(LifecycleEvent.Type.EXPECTED);
        assertThat(event.alert()).isFalse();
        assertThat(event.finding().status).isEqualTo(FindingStatus.EXPECTED);
        assertThat(event.finding().details.get("correlation").asString()).isEqualTo("deploy run 42");
        assertThat(store.baselines.get("dns.records@website:example.test").by()).isEqualTo(AcceptedBy.CORRELATION);
        assertThat(snapshot(correlating, DETECT, "{\"html\":\"bbb\"}", T0.plusSeconds(120)).type())
                .isEqualTo(LifecycleEvent.Type.NONE);
    }

    @Test
    void failingCorrelatorDoesNotSuppressTheAlert() {
        var broken = new FindingLifecycle(List.of((check, asset, changes, at, c) -> {
            throw new IllegalStateException("GitHub down");
        }));
        snapshot(broken, DETECT, "{\"html\":\"aaa\"}", T0);

        assertThat(snapshot(broken, DETECT, "{\"html\":\"bbb\"}", T0.plusSeconds(60)).type())
                .isEqualTo(LifecycleEvent.Type.FINDING_OPENED);
    }

    @Test
    void additionsOnlyModeAcceptsPureRemovalsSilently() {
        var additionsOnly = new AdditionsOnly();
        snapshot(lifecycle, additionsOnly, "{\"certs\":[1,2]}", T0);

        assertThat(snapshot(lifecycle, additionsOnly, "{\"certs\":[2]}", T0.plusSeconds(60)).type())
                .isEqualTo(LifecycleEvent.Type.BASELINE_ACCEPTED);
        assertThat(store.findings).isEmpty();
        assertThat(snapshot(lifecycle, additionsOnly, "{\"certs\":[2,3]}", T0.plusSeconds(120)).type())
                .isEqualTo(LifecycleEvent.Type.FINDING_OPENED);
    }

    @Test
    void postureFailOpensWarnIsOneLevelLowerAndPassResolves() {
        LifecycleEvent warn = lifecycle.onPosture(store, POSTURE, ASSET, Severity.HIGH,
                CheckOutcome.warn("CSP missing", "add CSP"), T0);
        assertThat(warn.type()).isEqualTo(LifecycleEvent.Type.FINDING_OPENED);
        assertThat(warn.finding().severity).isEqualTo(Severity.MEDIUM);

        LifecycleEvent again = lifecycle.onPosture(store, POSTURE, ASSET, Severity.HIGH,
                CheckOutcome.warn("CSP missing", "add CSP"), T0.plusSeconds(60));
        assertThat(again.type()).isEqualTo(LifecycleEvent.Type.FINDING_UPDATED);
        assertThat(again.alert()).isFalse();

        LifecycleEvent fail = lifecycle.onPosture(store, POSTURE, ASSET, Severity.HIGH,
                CheckOutcome.fail("HSTS missing", "add HSTS"), T0.plusSeconds(120));
        assertThat(fail.type()).isEqualTo(LifecycleEvent.Type.FINDING_ESCALATED);
        assertThat(fail.finding().severity).isEqualTo(Severity.HIGH);
        assertThat(store.findings).hasSize(1);

        LifecycleEvent pass = lifecycle.onPosture(store, POSTURE, ASSET, Severity.HIGH, CheckOutcome.pass("ok"),
                T0.plusSeconds(180));
        assertThat(pass.type()).isEqualTo(LifecycleEvent.Type.FINDING_RESOLVED);
        assertThat(store.findings.get(0).status).isEqualTo(FindingStatus.RESOLVED);
    }
}
