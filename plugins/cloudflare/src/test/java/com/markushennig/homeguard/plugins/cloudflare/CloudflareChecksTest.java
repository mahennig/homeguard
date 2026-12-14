package com.markushennig.homeguard.plugins.cloudflare;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

@WireMockTest
class CloudflareChecksTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    private static final String RULES = "/zones/z1/rulesets/phases/http_response_headers_transform/entrypoint";

    private static Inventory inventory(String user) {
        return new InventoryLoader().parse("""
                version: 1
                owner: { timezone: UTC }
                alerts:
                  channels:
                    - type: mail
                      smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                      to: you@example.com
                plugins: { enabled: [cloudflare] }
                accounts:
                  cloudflare: { token: "${CLOUDFLARE_READONLY_TOKEN}", %s zones: [example.com] }
                """.formatted(user), "test");
    }

    @BeforeEach
    void zone(WireMockRuntimeInfo wm) {
        answer(wm, "/zones", "[{\"id\":\"z1\",\"name\":\"example.com\",\"account\":{\"id\":\"acc\"}}]");
    }

    private static CheckOutcome run(CloudflareCheck check, String user) throws Exception {
        Inventory inventory = inventory(user);
        Asset account = AssetCatalog.from(inventory).stream().filter(check::appliesTo).findFirst().orElseThrow();
        return check.run(account, TestContext.of(CLOCK).withHttp(HttpFetcher.builder().maxAttempts(1).build())
                .withInventory(inventory).withSecrets(ref -> "cf-token"));
    }

    private static CheckOutcome run(CloudflareCheck check) throws Exception {
        return run(check, "user: you@example.com,");
    }

    private static CloudflareSource source(WireMockRuntimeInfo wm) {
        return new CloudflareSource(wm.getHttpBaseUrl());
    }

    private static void answer(WireMockRuntimeInfo wm, String path, String result) {
        wm.getWireMock().register(get(urlPathEqualTo(path)).withHeader("Authorization", equalTo("Bearer cf-token"))
                .willReturn(aResponse().withBody("{\"success\":true,\"result\":" + result + "}")));
    }

    private static void settings(WireMockRuntimeInfo wm, String ssl, String https, String hsts) {
        answer(wm, "/zones/z1/settings/ssl", "{\"value\":\"" + ssl + "\"}");
        answer(wm, "/zones/z1/settings/always_use_https", "{\"value\":\"" + https + "\"}");
        answer(wm, "/zones/z1/settings/security_header", "{\"value\":{\"strict_transport_security\":" + hsts + "}}");
    }

    @Test
    void dnsRecordsIncludeHiddenOrigins(WireMockRuntimeInfo wm) throws Exception {
        answer(wm, "/zones/z1/dns_records", """
                [{"id":"r1","type":"A","name":"example.com","content":"192.0.2.1","proxied":true,"ttl":1,
                  "modified_on":"2026-11-30T00:00:00Z"},
                 {"id":"r2","type":"MX","name":"example.com","content":"mx.example.net","ttl":300,"priority":10}]""");

        JsonNode records = ((CheckOutcome.Snapshot) run(new CloudflareDnsCheck(source(wm)))).content().get("records");

        assertThat(records.size()).isEqualTo(2);
        assertThat(records.toString()).contains("192.0.2.1", "\"proxied\":true", "\"priority\":10")
                .doesNotContain("modified_on");
    }

    @Test
    void goodSettingsPass(WireMockRuntimeInfo wm) throws Exception {
        settings(wm, "strict", "on", "{\"enabled\":true,\"max_age\":31536000}");
        answer(wm, RULES, "{\"rules\":[{\"enabled\":true,\"action_parameters\":{\"headers\":{}}}]}");

        assertThat(((CheckOutcome.Posture) run(new CloudflareSettingsCheck(source(wm)))).status()).isEqualTo(Status.PASS);
    }

    @Test
    void hstsFromATransformRuleCounts(WireMockRuntimeInfo wm) throws Exception {
        settings(wm, "strict", "on", "{\"enabled\":false,\"max_age\":0}");
        answer(wm, RULES, """
                {"rules":[{"enabled":true,"action_parameters":{"headers":{
                  "strict-transport-security":{"operation":"set","value":"max-age=31536000"}}}}]}""");

        assertThat(((CheckOutcome.Posture) run(new CloudflareSettingsCheck(source(wm)))).status()).isEqualTo(Status.PASS);
    }

    @Test
    void weakSettingsAreListed(WireMockRuntimeInfo wm) throws Exception {
        settings(wm, "full", "off", "{\"enabled\":true,\"max_age\":3600}");
        wm.getWireMock().register(get(urlPathEqualTo(RULES)).willReturn(aResponse().withStatus(404)));

        var outcome = (CheckOutcome.Posture) run(new CloudflareSettingsCheck(source(wm)));
        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).contains("\"full\"", "Always Use HTTPS", "transform rule", "HSTS");

        settings(wm, "flexible", "on", "{\"enabled\":true,\"max_age\":31536000}");
        assertThat(((CheckOutcome.Posture) run(new CloudflareSettingsCheck(source(wm)))).status()).isEqualTo(Status.FAIL);
    }

    @Test
    void auditKeepsForeignActorsOnly(WireMockRuntimeInfo wm) throws Exception {
        answer(wm, "/accounts/acc/audit_logs", """
                [{"id":"1","when":"2026-11-30T10:00:00Z","actor":{"email":"You@example.com","ip":"192.0.2.9"},
                  "action":{"type":"rec_set"},"resource":{"type":"dns_record"}},
                 {"id":"2","when":"2026-11-30T11:00:00Z","actor":{"email":"evil@example.net","ip":"192.0.2.6"},
                  "action":{"type":"rec_del"},"resource":{"type":"dns_record"}}]""");

        JsonNode entries = ((CheckOutcome.Snapshot) run(new CloudflareAuditCheck(source(wm)))).content().get("entries");

        assertThat(entries.size()).isEqualTo(1);
        assertThat(entries.get(0).get("actor").asString()).isEqualTo("evil@example.net");
        assertThat(entries.toString()).doesNotContain("192.0.2");
        wm.getWireMock().verifyThat(getRequestedFor(urlPathEqualTo("/accounts/acc/audit_logs"))
                .withQueryParam("since", equalTo("2026-11-01T12:00:00Z")));
    }

    @Test
    void auditNeedsTheOwnLogin(WireMockRuntimeInfo wm) {
        assertThatThrownBy(() -> run(new CloudflareAuditCheck(source(wm)), ""))
                .hasMessageContaining("accounts.cloudflare.user");
    }

    @Test
    void missingPermissionIsAnError(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(get(urlPathEqualTo("/zones/z1/dns_records")).willReturn(aResponse().withStatus(403)));

        assertThatThrownBy(() -> run(new CloudflareDnsCheck(source(wm)))).hasMessageContaining("HTTP 403")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("cf-token"));
    }
}
