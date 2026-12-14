package com.markushennig.homeguard.app.agent;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.markushennig.homeguard.app.persistence.AgentDeviceEntity;
import com.markushennig.homeguard.core.agent.AgentReport;
import com.markushennig.homeguard.core.agent.AgentReports;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Test inventory: "laptop" has a token hash, the hash of "broken" is missing and must not affect others. */
@QuarkusTest
class AgentReportIT {

    @Inject
    AgentReports reports;

    @BeforeEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> AgentDeviceEntity.deleteAll());
    }

    private static int send(String token, String body) {
        var request = given().contentType("application/json; charset=utf-8").body(body);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return request.when().post("/api/agent/report").statusCode();
    }

    private static String report(String device, String build) {
        return """
                {"device":"%s","agent_version":"0.1.0","collected_at":"2026-12-01T00:00:00Z",
                 "results":{"os_version":[{"name":"Windows 11 ü","build":"%s"}]},
                 "errors":{"patches":"osqueryi exit code 1"}}""".formatted(device, build);
    }

    @Test
    void latestReportIsStored() {
        assertThat(send("test-device-token", report("laptop", "1"))).isEqualTo(204);
        assertThat(send("test-device-token", report("laptop", "2"))).isEqualTo(204);

        AgentReport latest = reports.latest("laptop").orElseThrow();
        assertThat(latest.receivedAt()).isNotNull();
        assertThat(latest.rows("os_version")).hasSize(1);
        assertThat(latest.rows("os_version").get(0).get("build").asString()).isEqualTo("2");
        assertThat(latest.rows("os_version").get(0).get("name").asString()).isEqualTo("Windows 11 ü");
        assertThatThrownBy(() -> latest.rows("patches")).hasMessageContaining("failed on the PC");
        long devices = QuarkusTransaction.requiringNew().call(() -> AgentDeviceEntity.count());
        assertThat(devices).isEqualTo(1);
    }

    @Test
    void withoutValidTokenNothingIsStored() {
        assertThat(send(null, report("laptop", "1"))).isEqualTo(401);
        assertThat(send("wrong", report("laptop", "1"))).isEqualTo(401);
        assertThat(send("wrong", "not json")).as("the body is not parsed").isEqualTo(401);
        assertThat(reports.latest("laptop")).isEmpty();
    }

    @Test
    void brokenOrForeignReportsAreRejected() {
        assertThat(send("test-device-token", "not json")).isEqualTo(400);
        assertThat(send("test-device-token", "{\"device\":\"laptop\"}")).isEqualTo(400);
        assertThat(send("test-device-token", report("broken", "1"))).isEqualTo(400);
        assertThat(reports.latest("laptop")).isEmpty();
        assertThat(reports.latest("broken")).isEmpty();
    }
}
