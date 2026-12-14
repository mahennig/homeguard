package com.markushennig.homeguard.plugins.hibp;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import com.markushennig.homeguard.core.plan.AssetCatalog;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

@WireMockTest
class HibpCheckTest {

    private static final Instant NOW = Instant.parse("2026-12-01T06:20:00Z");

    private static final Inventory INVENTORY = new InventoryLoader().parse("""
            version: 1
            owner: { timezone: UTC }
            alerts:
              channels:
                - type: mail
                  smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                  to: you@example.com
            plugins: { enabled: [hibp] }
            accounts:
              hibp: { api_key: "${HIBP_API_KEY}", emails: [you+x@example.com, clean@example.com] }
            """, "test");

    private static JsonNode run(HibpCheck check, Instant now) throws Exception {
        Asset asset = AssetCatalog.from(INVENTORY).stream().filter(check::appliesTo).findFirst().orElseThrow();
        return ((CheckOutcome.Snapshot) check.run(asset, TestContext.of(Clock.fixed(now, ZoneOffset.UTC))
                .withHttp(HttpFetcher.builder().maxAttempts(1).build()).withInventory(INVENTORY)
                .withSecrets(ref -> "hibp-key"))).content();
    }

    private static void breaches(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(get(urlEqualTo("/api/v3/breachedaccount/you%2Bx%40example.com?truncateResponse=false"))
                .withHeader("hibp-api-key", equalTo("hibp-key")).willReturn(aResponse().withBody("""
                        [{"Name":"Shop","Domain":"shop.example","BreachDate":"2025-03-01","ModifiedDate":"2026-01-01",
                          "IsVerified":true,"PwnCount":5,"DataClasses":["Passwords","Email addresses"]}]""")));
        wm.getWireMock().register(get(urlEqualTo("/api/v3/breachedaccount/clean%40example.com?truncateResponse=false"))
                .willReturn(aResponse().withStatus(404)));
    }

    @Test
    void breachesWithStableFieldsOnly(WireMockRuntimeInfo wm) throws Exception {
        breaches(wm);

        assertThat(run(new HibpCheck(wm.getHttpBaseUrl()), NOW).toString()).isEqualTo("{\"breaches\":[{"
                + "\"breach\":\"Shop\",\"breached_on\":\"2025-03-01\",\"data\":[\"Email addresses\",\"Passwords\"],"
                + "\"domain\":\"shop.example\",\"email\":\"you+x@example.com\",\"verified\":true}]}");
    }

    @Test
    void atMostOneQueryPerDay(WireMockRuntimeInfo wm) throws Exception {
        breaches(wm);
        var check = new HibpCheck(wm.getHttpBaseUrl());

        JsonNode first = run(check, NOW);
        assertThat(run(check, NOW.plus(Duration.ofHours(1)))).isEqualTo(first);
        wm.getWireMock().verifyThat(2, getRequestedFor(anyUrl()));

        run(check, NOW.plus(Duration.ofDays(1)));
        wm.getWireMock().verifyThat(4, getRequestedFor(anyUrl()));
    }

    @Test
    void errorsNeverNameAddressOrKey(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(get(anyUrl()).willReturn(aResponse().withStatus(401)));

        assertThatThrownBy(() -> run(new HibpCheck(wm.getHttpBaseUrl()), NOW)).hasMessageContaining("HTTP 401")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("example.com").doesNotContain("hibp-key"));
    }
}
