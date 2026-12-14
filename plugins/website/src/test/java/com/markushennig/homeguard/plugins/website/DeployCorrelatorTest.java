package com.markushennig.homeguard.plugins.website;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.finding.FindingLifecycle;
import com.markushennig.homeguard.core.finding.FindingStatus;
import com.markushennig.homeguard.core.finding.LifecycleEvent;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import com.markushennig.homeguard.core.testing.InMemoryLifecycleStore;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

@WireMockTest
class DeployCorrelatorTest {

    private static final Instant DETECTED = Instant.parse("2026-12-01T12:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Inventory INVENTORY = new InventoryLoader().parse("""
            version: 1
            owner: { timezone: UTC }
            alerts:
              channels:
                - type: mail
                  smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                  to: you@example.com
            plugins: { enabled: [website] }
            accounts:
              github: { user: you, token: "${GITHUB_READONLY_TOKEN}" }
            """, "test");

    private static final Inventory.Website SITE = new Inventory.Website("example.test", true, "github-pages", "none",
            null, "you/example-site", "github-actions", List.of("deploy"), List.of("/"), Map.of());
    private static final Asset ASSET = new Asset("website:example.test", Area.WEBSITE, "website", "example.test",
            Map.of(), SITE);

    private final TestContext ctx = TestContext.of(Clock.systemUTC()).withHttp(WebsiteTestSupport.http())
            .withInventory(INVENTORY).withSecrets(ref -> "read-only-token");

    private static void runs(WireMockRuntimeInfo wm, String updatedAt, String conclusion) {
        wm.getWireMock().register(get(urlPathEqualTo("/repos/you/example-site/actions/runs")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json").withBody("""
                        {"total_count":2,"workflow_runs":[
                          {"name":"CI","path":".github/workflows/ci.yml","conclusion":"success","run_number":7,
                           "updated_at":"2026-12-01T11:55:00Z"},
                          {"name":"deploy","path":".github/workflows/deploy.yml","conclusion":"%s","run_number":42,
                           "updated_at":"%s"}]}
                        """.formatted(conclusion, updatedAt))));
    }

    private LifecycleEvent contentChange(WireMockRuntimeInfo wm) throws Exception {
        var check = new ContentCheck(Endpoints.local("localhost", 1, 1));
        var store = new InMemoryLifecycleStore();
        var lifecycle = new FindingLifecycle(List.of(new DeployCorrelator(
                new Sources(wm.getHttpBaseUrl(), wm.getHttpBaseUrl(), wm.getHttpBaseUrl()))));
        lifecycle.onSnapshot(store, check, ASSET, check.defaultSeverity(),
                CheckOutcome.snapshot(JSON.readTree("{\"pages\":{\"/\":{\"html\":\"aaa\"}}}")), ctx, DETECTED.minusSeconds(3600));
        return lifecycle.onSnapshot(store, check, ASSET, check.defaultSeverity(),
                CheckOutcome.snapshot(JSON.readTree("{\"pages\":{\"/\":{\"html\":\"bbb\"}}}")), ctx, DETECTED);
    }

    @Test
    void successfulDeployShortlyBeforeMakesTheChangeExpected(WireMockRuntimeInfo wm) throws Exception {
        runs(wm, "2026-12-01T11:50:00Z", "success");

        LifecycleEvent event = contentChange(wm);

        assertThat(event.type()).isEqualTo(LifecycleEvent.Type.EXPECTED);
        assertThat(event.alert()).isFalse();
        assertThat(event.finding().status).isEqualTo(FindingStatus.EXPECTED);
        assertThat(event.finding().details.get("correlation").asString()).contains("deploy").contains("#42");
        wm.getWireMock().verifyThat(getRequestedFor(urlPathEqualTo("/repos/you/example-site/actions/runs"))
                .withHeader("Authorization", equalTo("Bearer read-only-token")));
    }

    @Test
    void deployOutsideTheWindowDoesNotCorrelate(WireMockRuntimeInfo wm) throws Exception {
        runs(wm, "2026-12-01T11:00:00Z", "success");

        assertThat(contentChange(wm).type()).isEqualTo(LifecycleEvent.Type.FINDING_OPENED);
    }

    @Test
    void failedDeployDoesNotCorrelate(WireMockRuntimeInfo wm) throws Exception {
        runs(wm, "2026-12-01T11:50:00Z", "failure");

        assertThat(contentChange(wm).type()).isEqualTo(LifecycleEvent.Type.FINDING_OPENED);
    }

    @Test
    void manualDeploySitesAreNeverCorrelated(WireMockRuntimeInfo wm) throws Exception {
        var manual = new Inventory.Website("example.org", true, "shared-hosting", "none", null, "you/x", "manual",
                List.of("deploy"), List.of("/"), Map.of());
        var correlator = new DeployCorrelator(new Sources(wm.getHttpBaseUrl(), wm.getHttpBaseUrl(), wm.getHttpBaseUrl()));

        assertThat(correlator.correlate(new ContentCheck(Endpoints.local("localhost", 1, 1)),
                new Asset("website:example.org", Area.WEBSITE, "website", "example.org", Map.of(), manual), List.of(),
                DETECTED, ctx)).isEmpty();
        assertThat(wm.getWireMock().getServeEvents()).isEmpty();
    }
}
