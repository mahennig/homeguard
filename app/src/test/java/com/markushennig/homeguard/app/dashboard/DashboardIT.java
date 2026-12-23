package com.markushennig.homeguard.app.dashboard;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.app.engine.CheckScheduler;
import com.markushennig.homeguard.app.engine.TestChecks;
import com.markushennig.homeguard.app.persistence.BaselineEntity;
import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.core.finding.AcceptedBy;
import com.markushennig.homeguard.core.finding.FindingStatus;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** AC of E9-1 and E9-2 against PostgreSQL. */
@QuarkusTest
class DashboardIT {

    private static final String JOB = "test.changing@site:lab";

    @Inject
    CheckScheduler scheduler;

    @BeforeEach
    void baselineOnly() {
        QuarkusTransaction.requiringNew().run(() -> {
            FindingEntity.delete("checkId", "test.changing");
            BaselineEntity.delete("checkId", "test.changing");
        });
        change("aa:bb");
    }

    private void change(String device) {
        TestChecks.Changing.device = device;
        scheduler.runNow(JOB);
    }

    private static List<FindingEntity> findings() {
        return QuarkusTransaction.requiringNew()
                .call(() -> FindingEntity.<FindingEntity>list("checkId = ?1 order by id", "test.changing"));
    }

    private static FindingEntity only() {
        assertThat(findings()).hasSize(1);
        return findings().get(0);
    }

    private static Response act(long id, String action, String snapshot, String fetchSite) {
        var request = given().redirects().follow(false).formParam("snapshot", snapshot);
        if (fetchSite != null) {
            request.header("Sec-Fetch-Site", fetchSite);
        }
        return request.when().post("/findings/" + id + "/" + action);
    }

    private static Response act(FindingEntity f, String action) {
        return act(f.id, action, f.snapshotHash, "same-origin");
    }

    @Test
    void overviewShowsFindingsScoresAndFailedChecks() {
        change("cc:dd");
        scheduler.runNow("test.passing@site:lab");
        scheduler.runNow("test.broken@site:lab");

        Response page = given().when().get("/");

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.contentType()).startsWith("text/html");
        assertThat(page.header("Content-Security-Policy")).contains("default-src 'none'", "frame-ancestors 'none'");
        assertThat(page.asString()).contains("/findings/" + only().id, "test.changing changed on", "100 / 100",
                "test.broken", "deliberately broken");
    }

    @Test
    void acceptedChangeIsTheNewBaseline() {
        change("cc:dd");
        FindingEntity finding = only();
        assertThat(given().when().get("/findings/" + finding.id).asString())
                .contains("I made this change", "cc:dd", finding.snapshotHash);

        Response response = act(finding, "accept");

        assertThat(response.statusCode()).isEqualTo(303);
        assertThat(response.header("Location")).isEqualTo("/findings/" + finding.id);
        assertThat(only().status).isEqualTo(FindingStatus.EXPECTED);
        QuarkusTransaction.requiringNew().run(() -> {
            BaselineEntity baseline = BaselineEntity.<BaselineEntity>find("checkId", "test.changing").firstResult();
            assertThat(baseline.acceptedBy).isEqualTo(AcceptedBy.USER);
            assertThat(baseline.snapshot.contentHash).isEqualTo(finding.snapshotHash);
        });

        change("cc:dd");
        assertThat(findings()).as("no finding on the next run").hasSize(1);
        change("aa:bb");
        assertThat(findings()).as("the old state is a change now").hasSize(2);
    }

    @Test
    void aChangeAfterThePageWasLoadedIsNotAccepted() {
        change("cc:dd");
        FindingEntity seen = only();
        change("ee:ff");

        assertThat(act(seen, "accept").statusCode()).isEqualTo(409);

        assertThat(only().status).isEqualTo(FindingStatus.OPEN);
        change("cc:dd");
        assertThat(only().status).as("baseline unchanged").isEqualTo(FindingStatus.OPEN);
    }

    @Test
    void requestsFromOtherWebsitesAreRejected() {
        change("cc:dd");
        FindingEntity finding = only();

        for (String site : new String[] {null, "cross-site", "same-site", "none"}) {
            assertThat(act(finding.id, "accept", finding.snapshotHash, site).statusCode()).as("%s", site).isEqualTo(403);
        }
        assertThat(only().status).isEqualTo(FindingStatus.OPEN);
    }

    @Test
    void acknowledgeKeepsTheFindingUntilSomethingElseChanges() {
        change("cc:dd");
        assertThat(act(only(), "acknowledge").statusCode()).isEqualTo(303);
        change("cc:dd");
        assertThat(only().status).isEqualTo(FindingStatus.ACKNOWLEDGED);

        change("ee:ff");
        assertThat(only().status).isEqualTo(FindingStatus.OPEN);
    }

    @Test
    void aClosedFindingComesBackIfTheChangeIsStillThere() {
        change("cc:dd");
        FindingEntity finding = only();
        assertThat(act(finding, "close").statusCode()).isEqualTo(303);
        assertThat(only().status).isEqualTo(FindingStatus.RESOLVED);
        assertThat(act(finding, "accept").statusCode()).as("already closed").isEqualTo(409);

        change("cc:dd");
        assertThat(findings()).hasSize(2);
    }

    @Test
    void contentFromTheOutsideIsEscaped() {
        change("<script>alert(1)</script>");

        assertThat(given().when().get("/findings/" + only().id).asString())
                .doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    void unknownFindingsAndTheStylesheet() {
        assertThat(given().when().get("/findings/999999999").statusCode()).isEqualTo(404);
        assertThat(act(999999999L, "close", "", "same-origin").statusCode()).isEqualTo(404);
        assertThat(given().when().get("/dashboard.css").statusCode()).isEqualTo(200);
    }
}
