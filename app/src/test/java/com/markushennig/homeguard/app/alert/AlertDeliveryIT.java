package com.markushennig.homeguard.app.alert;

import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.markushennig.homeguard.app.persistence.AssetEntity;
import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.engine.RunOutcome;
import com.markushennig.homeguard.core.finding.FindingStatus;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** Alerts end to end: findings in PostgreSQL, mails to a GreenMail SMTP server (test inventory: localhost:3025). */
@QuarkusTest
class AlertDeliveryIT {

    @RegisterExtension
    static GreenMailExtension smtp = new GreenMailExtension(ServerSetupTest.SMTP)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("alerts@example.test", "test-password"));

    @Inject
    AlertService alertService;
    @Inject
    DigestService digestService;

    @BeforeEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> FindingEntity.update("status = ?1 where status in ?2",
                FindingStatus.RESOLVED, java.util.List.of(FindingStatus.OPEN, FindingStatus.ACKNOWLEDGED)));
    }

    private static long finding(String checkId, Severity severity, FindingStatus status) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var f = new FindingEntity();
            f.checkId = checkId;
            f.asset = AssetEntity.findByKey("site:lab").orElseThrow();
            f.severity = severity;
            f.title = checkId + " test finding";
            f.details = "{\"diff\":[{\"op\":\"ADDED\",\"path\":\"devices[]\",\"after\":\"cc:dd\"}]}";
            f.status = status;
            f.firstSeen = Instant.now();
            f.lastSeen = Instant.now();
            f.persist();
            return f.id;
        });
    }

    @Test
    void criticalFindingIsMailedImmediatelyWithFilterableSubject() {
        long id = finding("test.immediate", Severity.CRITICAL, FindingStatus.OPEN);

        assertThat(alertService.sendImmediate(id)).isTrue();

        MimeMessage[] mails = smtp.getReceivedMessages();
        assertThat(mails).hasSize(1);
        assertThat(subject(mails[0])).startsWith("[homeguard][CRITICAL] test.immediate test finding");
        assertThat(GreenMailUtil.getBody(mails[0])).contains("cc:dd");
        assertThat(QuarkusTransaction.requiringNew().call(() -> FindingEntity.<FindingEntity>findById(id).notifiedAt))
                .isNotNull();
    }

    @Test
    void dailyDigestContainsHighFindingsAndIsNotSentWhenEmpty() {
        finding("test.daily", Severity.HIGH, FindingStatus.OPEN);

        assertThat(digestService.sendDaily()).isTrue();
        assertThat(smtp.getReceivedMessages()).hasSize(1);
        assertThat(subject(smtp.getReceivedMessages()[0])).startsWith("[homeguard][digest] 1 new finding(s)");

        assertThat(digestService.sendDaily()).as("nothing new: no empty digest").isFalse();
        assertThat(smtp.getReceivedMessages()).hasSize(1);
    }

    @Test
    void weeklyReportListsOpenExpectedAndFailed() {
        finding("test.weekly", Severity.MEDIUM, FindingStatus.OPEN);
        finding("test.expected", Severity.CRITICAL, FindingStatus.EXPECTED);
        QuarkusTransaction.requiringNew().run(() -> {
            var run = new CheckRunEntity();
            run.checkId = "test.failing";
            run.asset = AssetEntity.findByKey("site:lab").orElseThrow();
            run.startedAt = Instant.now();
            run.durationMs = 5;
            run.outcome = RunOutcome.ERROR;
            run.error = "FetchException: timeout";
            run.persist();
        });

        assertThat(digestService.sendWeekly()).isTrue();

        String body = GreenMailUtil.getBody(smtp.getReceivedMessages()[0]);
        assertThat(body).contains("test.weekly test finding").contains("test.expected test finding")
                .contains("test.failing").contains("FetchException: timeout");
    }

    private static String subject(MimeMessage message) {
        try {
            return message.getSubject();
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
    }
}
