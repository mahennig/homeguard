package com.markushennig.homeguard.core.heartbeat;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.secret.SecretRef;
import java.time.Duration;
import org.junit.jupiter.api.Test;

@WireMockTest
class HeartbeatTest {

    private final HttpFetcher http = HttpFetcher.builder().maxAttempts(2).sleeper(d -> { }).initialBackoff(Duration.ZERO).build();

    @Test
    void pingsTheConfiguredUrl(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(get("/ping/uuid-123").willReturn(aResponse().withStatus(200).withBody("OK")));
        var heartbeat = new Heartbeat(http, ref -> wm.getHttpBaseUrl() + "/ping/uuid-123");

        assertThat(heartbeat.ping(SecretRef.parse("${HEARTBEAT_PING_URL}"))).isTrue();
        wm.getWireMock().verifyThat(getRequestedFor(urlEqualTo("/ping/uuid-123")));
    }

    @Test
    void failureIsReportedNotThrown(WireMockRuntimeInfo wm) {
        wm.getWireMock().register(get("/ping/uuid-123").willReturn(aResponse().withStatus(404)));
        var heartbeat = new Heartbeat(http, ref -> wm.getHttpBaseUrl() + "/ping/uuid-123");

        assertThat(heartbeat.ping(SecretRef.parse("${HEARTBEAT_PING_URL}"))).isFalse();
    }

    @Test
    void missingSecretIsReportedNotThrown() {
        var heartbeat = new Heartbeat(http, ref -> {
            throw new com.markushennig.homeguard.core.secret.SecretMissingException(ref);
        });

        assertThat(heartbeat.ping(SecretRef.parse("${HEARTBEAT_PING_URL}"))).isFalse();
    }
}
