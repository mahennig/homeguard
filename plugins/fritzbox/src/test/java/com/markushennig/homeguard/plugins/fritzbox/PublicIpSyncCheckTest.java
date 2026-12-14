package com.markushennig.homeguard.plugins.fritzbox;

import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.patch;
import static com.github.tomakehurst.wiremock.client.WireMock.patchRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import com.markushennig.homeguard.core.plan.AssetCatalog;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

@WireMockTest
class PublicIpSyncCheckTest {

    private static final String SOAP_OK = """
            <?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>
            <u:GetExternalIPAddressResponse xmlns:u="urn:dslforum-org:service:WANIPConnection:1">
            <NewExternalIPAddress>%s</NewExternalIPAddress></u:GetExternalIPAddressResponse></s:Body></s:Envelope>""";

    private static final Map<String, String> SECRETS = Map.of("FRITZ_PASSWORD", "router-secret",
            "GITHUB_WATCHDOG_VARS_TOKEN", "vars-token");

    private static Inventory inventory(int port) {
        return new InventoryLoader().parse("""
                version: 1
                owner: { timezone: UTC }
                alerts:
                  channels:
                    - type: mail
                      smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                      to: you@example.com
                plugins: { enabled: [watchdog-sync] }
                sites:
                  - id: home
                    lan: 192.168.178.0/24
                    trusted: true
                    router: { type: fritzbox, host: "localhost:%d", user: homeguard, password: "${FRITZ_PASSWORD}" }
                  - id: away
                    lan: 192.168.1.0/24
                    trusted: false
                    router: { type: unmanaged }
                accounts:
                  github:
                    user: you
                    token: "${GITHUB_READONLY_TOKEN}"
                    watchdog: { repo: you/homeguard-watchdog, token: "${GITHUB_WATCHDOG_VARS_TOKEN}" }
                """.formatted(port), "test");
    }

    private static CheckOutcome.Posture run(WireMockRuntimeInfo wm) throws Exception {
        Inventory inventory = inventory(wm.getHttpPort());
        Asset home = AssetCatalog.from(inventory).stream().filter(a -> a.name().equals("home")).findFirst().orElseThrow();
        var check = new PublicIpSyncCheck(wm.getHttpBaseUrl());
        assertThat(check.appliesTo(home)).isTrue();
        var http = HttpFetcher.builder().maxAttempts(1).requestTimeout(Duration.ofSeconds(5)).build();
        var ctx = TestContext.of(Clock.systemUTC()).withHttp(http).withInventory(inventory)
                .withSecrets(ref -> SECRETS.get(ref.name()));
        return (CheckOutcome.Posture) check.run(home, ctx);
    }

    private static void router(WireMockRuntimeInfo wm, String ip) {
        wm.getWireMock().register(post("/upnp/control/wanipconnection1").withHeader("Authorization", absent())
                .willReturn(aResponse().withStatus(401).withHeader("WWW-Authenticate",
                        "Digest realm=\"F!Box SOAP-Auth\", nonce=\"ABC123\", algorithm=MD5, qop=\"auth\"")));
        wm.getWireMock().register(post("/upnp/control/wanipconnection1")
                .withHeader("Authorization", containing("Digest username=\"homeguard\""))
                .withHeader("SOAPAction", equalTo("urn:dslforum-org:service:WANIPConnection:1#GetExternalIPAddress"))
                .willReturn(aResponse().withStatus(200).withBody(SOAP_OK.formatted(ip))));
    }

    private static void variable(WireMockRuntimeInfo wm, String value) {
        var stub = get("/repos/you/homeguard-watchdog/actions/variables/HOME_PUBLIC_IP")
                .withHeader("Authorization", equalTo("Bearer vars-token"));
        wm.getWireMock().register(value == null ? stub.willReturn(aResponse().withStatus(404))
                : stub.willReturn(aResponse().withBody("{\"name\":\"HOME_PUBLIC_IP\",\"value\":\"" + value + "\"}")));
        wm.getWireMock().register(patch(urlEqualTo("/repos/you/homeguard-watchdog/actions/variables/HOME_PUBLIC_IP"))
                .willReturn(aResponse().withStatus(204)));
        wm.getWireMock().register(post(urlEqualTo("/repos/you/homeguard-watchdog/actions/variables"))
                .willReturn(aResponse().withStatus(201)));
    }

    @Test
    void changedIpIsWrittenToTheWatchdogRepo(WireMockRuntimeInfo wm) throws Exception {
        router(wm, "203.0.113.7");
        variable(wm, "198.51.100.1");

        var outcome = run(wm);

        assertThat(outcome.status()).isEqualTo(Status.PASS);
        assertThat(outcome.message()).contains("updated");
        wm.getWireMock().verifyThat(patchRequestedFor(urlEqualTo("/repos/you/homeguard-watchdog/actions/variables/HOME_PUBLIC_IP"))
                .withRequestBody(equalToJson("{\"name\":\"HOME_PUBLIC_IP\",\"value\":\"203.0.113.7\"}")));
    }

    @Test
    void unchangedIpIsNotWritten(WireMockRuntimeInfo wm) throws Exception {
        router(wm, "203.0.113.7");
        variable(wm, "203.0.113.7");

        assertThat(run(wm).message()).contains("up to date");
        wm.getWireMock().verifyThat(0, patchRequestedFor(urlEqualTo("/repos/you/homeguard-watchdog/actions/variables/HOME_PUBLIC_IP")));
    }

    @Test
    void missingVariableIsCreated(WireMockRuntimeInfo wm) throws Exception {
        router(wm, "203.0.113.7");
        variable(wm, null);

        run(wm);

        wm.getWireMock().verifyThat(postRequestedFor(urlEqualTo("/repos/you/homeguard-watchdog/actions/variables")));
    }

    @Test
    void privateWanAddressIsNotWritten(WireMockRuntimeInfo wm) throws Exception {
        router(wm, "100.72.1.5");
        variable(wm, "203.0.113.7");

        var outcome = run(wm);

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).contains("not public");
        wm.getWireMock().verifyThat(0, patchRequestedFor(urlEqualTo("/repos/you/homeguard-watchdog/actions/variables/HOME_PUBLIC_IP")));
    }

    @Test
    void digestResponseIsComputedPerRfc(WireMockRuntimeInfo wm) throws Exception {
        router(wm, "203.0.113.7");
        variable(wm, "203.0.113.7");

        run(wm);

        LoggedRequest authorized = wm.getWireMock().find(com.github.tomakehurst.wiremock.client.WireMock
                .postRequestedFor(urlEqualTo("/upnp/control/wanipconnection1"))
                .withHeader("Authorization", containing("Digest"))).get(0);
        String header = authorized.getHeader("Authorization");
        String cnonce = param(header, "cnonce");
        String ha1 = Tr064Client.md5("homeguard:F!Box SOAP-Auth:router-secret");
        String ha2 = Tr064Client.md5("POST:/upnp/control/wanipconnection1");
        String expected = Tr064Client.md5(ha1 + ":ABC123:00000001:" + cnonce + ":auth:" + ha2);
        assertThat(param(header, "response")).isEqualTo(expected);
        assertThat(header).doesNotContain("router-secret");
    }

    @Test
    void wrongRouterPasswordIsAnError(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(post("/upnp/control/wanipconnection1").willReturn(aResponse().withStatus(401)
                .withHeader("WWW-Authenticate", "Digest realm=\"F!Box SOAP-Auth\", nonce=\"X\", qop=\"auth\"")));

        assertThatThrownBy(() -> run(wm)).hasMessageContaining("authentication failed")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("router-secret"));
    }

    private static String param(String header, String name) {
        Matcher m = Pattern.compile(name + "=\"?([^\",]+)").matcher(header);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
