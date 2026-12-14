package com.markushennig.homeguard.app.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import com.markushennig.homeguard.app.persistence.PostureResultEntity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.engine.RunOutcome;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

@QuarkusTest
class CheckEngineIT {

    @Inject
    CheckScheduler scheduler;

    @Test
    void brokenCheckIsRecordedAsErrorAndOthersStillRun() {
        assertThat(scheduler.entries()).extracting(e -> e.jobId())
                .contains("test.broken@site:lab", "test.passing@site:lab");

        scheduler.runNow("test.broken@site:lab");
        scheduler.runNow("test.passing@site:lab");

        QuarkusTransaction.requiringNew().run(() -> {
            CheckRunEntity broken = CheckRunEntity.find("checkId", "test.broken").firstResult();
            assertThat(broken.outcome).isEqualTo(RunOutcome.ERROR);
            assertThat(broken.error).contains("deliberately broken");

            CheckRunEntity passing = CheckRunEntity.find("checkId", "test.passing").firstResult();
            assertThat(passing.outcome).isEqualTo(RunOutcome.OK);
            PostureResultEntity posture = PostureResultEntity.find("checkRun", passing).firstResult();
            assertThat(posture.status).isEqualTo(Status.PASS);
        });
    }
}
