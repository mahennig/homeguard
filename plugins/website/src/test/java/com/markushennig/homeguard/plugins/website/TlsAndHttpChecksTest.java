package com.markushennig.homeguard.plugins.website;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class TlsAndHttpChecksTest {

    @RegisterExtension
    static WireMockExtension wm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().dynamicHttpsPort()).build();

    private Endpoints endpoints;
    private final TlsProbe probe = new TlsProbe();

    @BeforeEach
    void setUp() {
        endpoints = Endpoints.local("localhost", wm.getPort(), wm.getHttpsPort());
    }

    private TestContext ctxAt(Instant now) {
        return TestContext.of(Clock.fixed(now, ZoneOffset.UTC)).withHttp(WebsiteTestSupport.http());
    }

    private Instant certificateNotAfter() throws Exception {
        return probe.inspect("localhost", wm.getHttpsPort(), "example.test").leaf().getNotAfter().toInstant();
    }

    @Test
    void tlsExpiryPassWarnFailByRemainingDays() throws Exception {
        Instant notAfter = certificateNotAfter();
        var check = new TlsExpiryCheck(endpoints, probe);
        var asset = WebsiteTestSupport.asset("example.test");

        assertThat(status(check.run(asset, ctxAt(notAfter.minus(Duration.ofDays(60)))))).isEqualTo(Status.PASS);
        assertThat(status(check.run(asset, ctxAt(notAfter.minus(Duration.ofDays(10)))))).isEqualTo(Status.WARN);
        assertThat(status(check.run(asset, ctxAt(notAfter.minus(Duration.ofDays(2)))))).isEqualTo(Status.FAIL);
        assertThat(((CheckOutcome.Posture) check.run(asset, ctxAt(notAfter.plus(Duration.ofDays(1))))).message())
                .contains("expired");
    }

    @Test
    void tlsExpiryHonoursWarnDaysOverride() throws Exception {
        Instant notAfter = certificateNotAfter();
        var check = new TlsExpiryCheck(endpoints, probe);
        var ctx = ctxAt(notAfter.minus(Duration.ofDays(20))).withParams(Map.of("warn_days", 21));

        assertThat(status(check.run(WebsiteTestSupport.asset("example.test"), ctx))).isEqualTo(Status.WARN);
    }

    @Test
    void tlsConfigFailsOnUntrustedChainWithHint() throws Exception {
        var check = new TlsConfigCheck(endpoints, probe);

        var outcome = (CheckOutcome.Posture) check.run(WebsiteTestSupport.asset("example.test"), ctxAt(Instant.now()));

        assertThat(outcome.status()).isEqualTo(Status.FAIL);
        assertThat(outcome.message()).contains("not valid");
        assertThat(outcome.fixHint()).contains("certificate chain");
    }

    @Test
    void httpsRedirectPassesFor301ToHttps() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(301)
                .withHeader("Location", "https://localhost:" + wm.getHttpsPort() + "/")));

        var outcome = new HttpsRedirectCheck(endpoints).run(WebsiteTestSupport.asset("example.test"), ctxAt(Instant.now()));

        assertThat(status(outcome)).isEqualTo(Status.PASS);
    }

    @Test
    void httpsRedirectFailsWhenHttpServesContentWithHostingHint() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(200).withBody("hello")));
        var site = WebsiteTestSupport.site("example.test", "shared-hosting", "none", List.of("/"));

        var outcome = (CheckOutcome.Posture) new HttpsRedirectCheck(endpoints).run(WebsiteTestSupport.asset(site),
                ctxAt(Instant.now()));

        assertThat(outcome.status()).isEqualTo(Status.FAIL);
        assertThat(outcome.fixHint()).contains(".htaccess");
    }

    @Test
    void httpsRedirectFailsForRedirectToPlainHttp() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(302).withHeader("Location", "http://localhost/other")));

        assertThat(status(new HttpsRedirectCheck(endpoints).run(WebsiteTestSupport.asset("example.test"),
                ctxAt(Instant.now())))).isEqualTo(Status.FAIL);
    }

    @Test
    void uptimePassesOn200AndFailsOn503() throws Exception {
        var check = new UptimeCheck(endpoints);
        var asset = WebsiteTestSupport.asset("example.test");

        wm.stubFor(get("/").willReturn(aResponse().withStatus(200)));
        assertThat(status(check.run(asset, ctxAt(Instant.now())))).isEqualTo(Status.PASS);

        wm.resetAll();
        wm.stubFor(get("/").willReturn(aResponse().withStatus(503)));
        var outcome = (CheckOutcome.Posture) check.run(asset, ctxAt(Instant.now()));
        assertThat(outcome.status()).isEqualTo(Status.FAIL);
        assertThat(outcome.message()).contains("503");
    }

    @Test
    void uptimeFailsWhenUnreachable() throws Exception {
        var check = new UptimeCheck(Endpoints.local("localhost", 1, 1));

        assertThat(status(check.run(WebsiteTestSupport.asset("example.test"), ctxAt(Instant.now()))))
                .isEqualTo(Status.FAIL);
    }

    private static Status status(CheckOutcome outcome) {
        return ((CheckOutcome.Posture) outcome).status();
    }
}
