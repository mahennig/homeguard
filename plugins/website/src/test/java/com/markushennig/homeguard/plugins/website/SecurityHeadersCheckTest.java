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
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class SecurityHeadersCheckTest {

    @RegisterExtension
    static WireMockExtension wm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().dynamicHttpsPort()).build();

    private CheckOutcome.Posture run(String hosting, String proxy) throws Exception {
        var check = new SecurityHeadersCheck(Endpoints.local("localhost", wm.getPort(), wm.getHttpsPort()));
        var site = WebsiteTestSupport.site("example.test", hosting, proxy, List.of("/"));
        var ctx = TestContext.of(Clock.systemUTC()).withHttp(WebsiteTestSupport.http());
        return (CheckOutcome.Posture) check.run(WebsiteTestSupport.asset(site), ctx);
    }

    @Test
    void passesWithAllHeaders() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(200)
                .withHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
                .withHeader("Content-Security-Policy", "default-src 'self'; frame-ancestors 'none'")
                .withHeader("X-Content-Type-Options", "nosniff")
                .withHeader("Referrer-Policy", "no-referrer")
                .withHeader("Permissions-Policy", "camera=()")));

        assertThat(run("other", "none").status()).isEqualTo(Status.PASS);
    }

    @Test
    void missingHstsFailsWithCloudflareTransformRuleHint() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(200)));

        var outcome = run("github-pages", "cloudflare");

        assertThat(outcome.status()).isEqualTo(Status.FAIL);
        assertThat(outcome.message()).contains("Strict-Transport-Security missing").contains("Referrer-Policy missing");
        assertThat(outcome.fixHint()).contains("Transform Rules").contains("Strict-Transport-Security: max-age=31536000");
    }

    @Test
    void otherMissingHeadersWarnWithHtaccessHintOnSharedHosting() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(200)
                .withHeader("Strict-Transport-Security", "max-age=31536000")));

        var outcome = run("shared-hosting", "none");

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.fixHint()).contains("Header always set X-Content-Type-Options \"nosniff\"");
    }

    @Test
    void shortHstsMaxAgeWarns() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(200)
                .withHeader("Strict-Transport-Security", "max-age=300")
                .withHeader("Content-Security-Policy", "default-src 'self'; frame-ancestors 'none'")
                .withHeader("X-Content-Type-Options", "nosniff")
                .withHeader("Referrer-Policy", "no-referrer")
                .withHeader("Permissions-Policy", "camera=()")));

        var outcome = run("other", "none");

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).contains("max-age 300 is below 180 days");
    }

    @Test
    void githubPagesHintExplainsThatHeadersNeedACdn() throws Exception {
        wm.stubFor(get("/").willReturn(aResponse().withStatus(200)));

        assertThat(run("github-pages", "none").fixHint()).contains("GitHub Pages cannot set response headers");
    }
}
