package com.markushennig.homeguard.plugins.tailscale;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import com.markushennig.homeguard.core.plan.AssetCatalog;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

@WireMockTest
class TailscaleChecksTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
    private static final Map<String, String> SECRETS = Map.of("TS_CLIENT_ID", "client", "TS_CLIENT_SECRET", "s3cr3t&x");

    private static final Inventory INVENTORY = new InventoryLoader().parse("""
            version: 1
            owner: { timezone: UTC }
            alerts:
              channels:
                - type: mail
                  smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                  to: you@example.com
            plugins: { enabled: [tailscale] }
            sites:
              - { id: home, lan: 10.0.0.0/24, trusted: true, router: { type: unmanaged } }
            nas:
              - { name: nas, type: synology, site: home }
            vpn:
              type: tailscale
              tailnet: example-tailnet.ts.net
              client_id: "${TS_CLIENT_ID}"
              client_secret: "${TS_CLIENT_SECRET}"
              expected_devices: [nas, laptop]
            """, "test");

    @BeforeEach
    void token(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(post("/api/v2/oauth/token")
                .withRequestBody(equalTo("client_id=client&client_secret=s3cr3t%26x"))
                .willReturn(aResponse().withBody("{\"access_token\":\"short-lived\",\"expires_in\":3600}")));
    }

    private static CheckOutcome run(TailscaleCheck check) throws Exception {
        Asset tailnet = AssetCatalog.from(INVENTORY).stream().filter(check::appliesTo).findFirst().orElseThrow();
        assertThat(tailnet.key()).isEqualTo("account:tailscale");
        return check.run(tailnet, TestContext.of(CLOCK).withHttp(HttpFetcher.builder().maxAttempts(1).build())
                .withInventory(INVENTORY).withSecrets(ref -> SECRETS.get(ref.name())));
    }

    private static CheckOutcome.Posture posture(TailscaleCheck check) throws Exception {
        return (CheckOutcome.Posture) run(check);
    }

    private static TailscaleSource source(WireMockRuntimeInfo wm) {
        return new TailscaleSource(wm.getHttpBaseUrl());
    }

    private static void answer(WireMockRuntimeInfo wm, String path, int status, String body) {
        wm.getWireMock().register(get(urlPathEqualTo("/api/v2/tailnet/-" + path))
                .withHeader("Authorization", equalTo("Bearer short-lived"))
                .willReturn(aResponse().withStatus(status).withBody(body)));
    }

    private static String device(String name, String extra) {
        return """
                {"nodeId":"n-%1$s","name":"%1$s.example-tailnet.ts.net","hostname":"%1$s","user":"you@example.com",
                 "os":"linux","authorized":true,"clientVersion":"1.90","lastSeen":"2026-11-30T00:00:00Z",
                 "addresses":["100.64.0.1"]%2$s}""".formatted(name, extra);
    }

    @Test
    void devicesWithoutVolatileFields(WireMockRuntimeInfo wm) throws Exception {
        answer(wm, "/devices", 200, "{\"devices\":[" + device("nas", "") + "," + device("stranger", "") + "]}");

        JsonNode devices = ((CheckOutcome.Snapshot) run(new DevicesCheck(source(wm)))).content().get("devices");

        assertThat(devices.size()).isEqualTo(2);
        assertThat(devices.toString()).doesNotContain("lastSeen", "clientVersion", "100.64");
        for (JsonNode d : devices) {
            assertThat(d.get("expected").asBoolean()).isEqualTo("nas".equals(d.get("name").asString()));
        }
    }

    @Test
    void keyExpiryAllowsServersOnly(WireMockRuntimeInfo wm) throws Exception {
        answer(wm, "/devices", 200, "{\"devices\":["
                + device("nas", ",\"keyExpiryDisabled\":true") + ","
                + device("tagged", ",\"keyExpiryDisabled\":true,\"tags\":[\"tag:ci\"]") + ","
                + device("shared", ",\"keyExpiryDisabled\":true,\"isExternal\":true") + ","
                + device("fine", ",\"expires\":\"2027-03-01T00:00:00Z\"") + "]}");
        assertThat(posture(new KeyExpiryCheck(source(wm))).status()).isEqualTo(Status.PASS);

        answer(wm, "/devices", 200, "{\"devices\":["
                + device("laptop", ",\"keyExpiryDisabled\":true") + ","
                + device("phone", ",\"expires\":\"2026-12-05T00:00:00Z\"") + ","
                + device("old", ",\"expires\":\"2026-10-05T00:00:00Z\"") + "]}");
        var outcome = posture(new KeyExpiryCheck(source(wm)));

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).isEqualTo(
                "laptop: key expiry is disabled; old: key has expired; phone: key expires on 2026-12-05");
    }

    @Test
    void aclChangeIsVisibleAndOrderIsNot(WireMockRuntimeInfo wm) throws Exception {
        String rule = "{\"action\":\"accept\",\"src\":[\"%s\"],\"dst\":[\"*:*\"]}";
        answer(wm, "/acl", 200, "{\"acls\":[" + rule.formatted("a") + "," + rule.formatted("b") + "]}");
        var first = run(new AclCheck(source(wm)));
        answer(wm, "/acl", 200, "{\"acls\":[" + rule.formatted("b") + "," + rule.formatted("a") + "]}");
        assertThat(run(new AclCheck(source(wm)))).isEqualTo(first);
        answer(wm, "/acl", 200, "{\"acls\":[" + rule.formatted("*") + "]}");
        assertThat(run(new AclCheck(source(wm)))).isNotEqualTo(first);
    }

    @Test
    void deviceApproval(WireMockRuntimeInfo wm) throws Exception {
        answer(wm, "/settings", 200, "{\"devicesApprovalOn\":true}");
        assertThat(posture(new DeviceApprovalCheck(source(wm))).status()).isEqualTo(Status.PASS);
        answer(wm, "/settings", 200, "{\"devicesApprovalOn\":false}");
        assertThat(posture(new DeviceApprovalCheck(source(wm))).status()).isEqualTo(Status.FAIL);
        answer(wm, "/settings", 200, "{}");
        assertThatThrownBy(() -> run(new DeviceApprovalCheck(source(wm)))).hasMessageContaining("feature_settings:read");
    }

    @Test
    void rejectedClientIsAnErrorWithoutSecrets(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(post("/api/v2/oauth/token").willReturn(aResponse().withStatus(401)));

        assertThatThrownBy(() -> run(new DevicesCheck(source(wm)))).hasMessageContaining("HTTP 401")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("s3cr3t"));
    }
}
