package com.markushennig.homeguard.core.http;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

@WireMockTest
class HttpFetcherTest {

    private final List<Duration> sleeps = new ArrayList<>();

    private HttpFetcher.Builder fetcher() {
        return HttpFetcher.builder().sleeper(sleeps::add).initialBackoff(Duration.ofSeconds(1))
                .maxBackoff(Duration.ofSeconds(30)).requestTimeout(Duration.ofSeconds(5));
    }

    @Test
    void retriesServerErrorsWithExponentialBackoff(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/x").inScenario("s").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(503)).willSetStateTo("second"));
        wm.getWireMock().register(get("/x").inScenario("s").whenScenarioStateIs("second")
                .willReturn(aResponse().withStatus(502)).willSetStateTo("third"));
        wm.getWireMock().register(get("/x").inScenario("s").whenScenarioStateIs("third")
                .willReturn(aResponse().withStatus(200).withBody("ok")));

        var response = fetcher().build().get(URI.create(wm.getHttpBaseUrl() + "/x"));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("ok");
        assertThat(sleeps).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
    }

    @Test
    void honoursRetryAfterOn429(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/x").inScenario("s").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "7")).willSetStateTo("ok"));
        wm.getWireMock().register(get("/x").inScenario("s").whenScenarioStateIs("ok")
                .willReturn(aResponse().withStatus(200)));

        fetcher().build().get(URI.create(wm.getHttpBaseUrl() + "/x"));

        assertThat(sleeps).containsExactly(Duration.ofSeconds(7));
    }

    @Test
    void doesNotRetryClientErrors(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/x").willReturn(aResponse().withStatus(404)));

        var response = fetcher().build().get(URI.create(wm.getHttpBaseUrl() + "/x"));

        assertThat(response.status()).isEqualTo(404);
        wm.getWireMock().verifyThat(1, getRequestedFor(urlEqualTo("/x")));
    }

    @Test
    void networkErrorsFailAfterMaxAttempts(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(get(urlPathEqualTo("/x")).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));

        assertThatThrownBy(() -> fetcher().maxAttempts(3).build().get(URI.create(wm.getHttpBaseUrl() + "/x?token=abc")))
                .isInstanceOf(HttpFetcher.FetchException.class)
                .hasMessageContaining("failed after 3 attempts")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("token=abc"));
        wm.getWireMock().verifyThat(3, getRequestedFor(urlEqualTo("/x?token=abc")));
    }

    @Test
    void keepsMinimumIntervalPerHost(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/x").willReturn(aResponse().withStatus(200)));
        var http = fetcher().rateLimit("localhost", Duration.ofSeconds(5)).build();

        http.get(URI.create(wm.getHttpBaseUrl() + "/x"));
        http.get(URI.create(wm.getHttpBaseUrl() + "/x"));

        assertThat(sleeps).hasSize(1);
        assertThat(sleeps.get(0)).isGreaterThan(Duration.ofSeconds(4)).isLessThanOrEqualTo(Duration.ofSeconds(5));
    }

    @Test
    void canSkipRedirects(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/old").willReturn(aResponse().withStatus(301).withHeader("Location", "/new")));

        var response = fetcher().build().send(HttpFetcher.Request.get(URI.create(wm.getHttpBaseUrl() + "/old")).noRedirects());

        assertThat(response.status()).isEqualTo(301);
        assertThat(response.header("Location")).contains("/new");
    }
}
