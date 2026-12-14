package com.markushennig.homeguard.app.finding;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.app.engine.CheckScheduler;
import com.markushennig.homeguard.app.engine.TestChecks;
import com.markushennig.homeguard.app.persistence.BaselineEntity;
import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.finding.AcceptedBy;
import com.markushennig.homeguard.core.finding.FindingStatus;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** AC of E1-5 against PostgreSQL: baseline, exactly one finding per change, repeat only updates lastSeen. */
@QuarkusTest
class FindingLifecycleIT {

    private static final String JOB = "test.detecting@site:lab";

    @Inject
    CheckScheduler scheduler;

    private static List<FindingEntity> findings() {
        return QuarkusTransaction.requiringNew().call(() -> FindingEntity.<FindingEntity>list("checkId", "test.detecting"));
    }

    @Test
    void baselineThenOneFindingThenOnlyLastSeen() {
        TestChecks.Detecting.content = "{\"devices\":[\"aa:bb\"]}";
        scheduler.runNow(JOB);
        assertThat(findings()).isEmpty();
        QuarkusTransaction.requiringNew().run(() -> assertThat(
                BaselineEntity.<BaselineEntity>find("checkId", "test.detecting").firstResult().acceptedBy)
                .isEqualTo(AcceptedBy.SYSTEM));

        TestChecks.Detecting.content = "{\"devices\":[\"aa:bb\",\"cc:dd\"]}";
        scheduler.runNow(JOB);
        List<FindingEntity> afterChange = findings();
        assertThat(afterChange).hasSize(1);
        assertThat(afterChange.get(0).status).isEqualTo(FindingStatus.OPEN);
        assertThat(afterChange.get(0).severity).isEqualTo(Severity.CRITICAL);
        assertThat(afterChange.get(0).details).contains("cc:dd");
        Instant firstLastSeen = afterChange.get(0).lastSeen;

        scheduler.runNow(JOB);
        List<FindingEntity> afterRepeat = findings();
        assertThat(afterRepeat).hasSize(1);
        assertThat(afterRepeat.get(0).lastSeen).isAfterOrEqualTo(firstLastSeen);
        assertThat(afterRepeat.get(0).firstSeen).isEqualTo(afterChange.get(0).firstSeen);
    }
}
