package com.markushennig.homeguard.plugins.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.markushennig.homeguard.core.alert.Alert;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretRef;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class MailChannelTest {

    @RegisterExtension
    static GreenMailExtension smtp = new GreenMailExtension(ServerSetupTest.SMTP)
            .withConfiguration(com.icegreen.greenmail.configuration.GreenMailConfiguration.aConfig()
                    .withUser("alerts@example.test", "app-password"));

    private static Inventory.Channel channel(Severity min) {
        return new Inventory.Channel("mail", min,
                new Inventory.Smtp("localhost", ServerSetupTest.SMTP.getPort(), "alerts@example.test",
                        SecretRef.parse("${SMTP_PASSWORD}"), false),
                "you@example.test", null);
    }

    @Test
    void sendsWithFilterableSubjectAndBothBodies() throws Exception {
        var mail = new MailChannel(channel(Severity.LOW), ref -> "app-password");

        mail.send(new Alert(Alert.Kind.IMMEDIATE, Severity.CRITICAL, "[CRITICAL] web.content changed on example.test",
                "plain body", "<p>html body</p>"));

        MimeMessage[] received = smtp.getReceivedMessages();
        assertThat(received).hasSize(1);
        assertThat(received[0].getSubject()).isEqualTo("[homeguard][CRITICAL] web.content changed on example.test");
        assertThat(received[0].getAllRecipients()[0].toString()).isEqualTo("you@example.test");
        assertThat(received[0].getHeader("X-Homeguard-Severity")[0]).isEqualTo("CRITICAL");
        String body = GreenMailUtil.getBody(received[0]);
        assertThat(body).contains("plain body").contains("<p>html body</p>");
    }

    @Test
    void wrongPasswordFailsWithoutLeakingIt() {
        var mail = new MailChannel(channel(Severity.LOW), ref -> "wrong-secret-value");

        assertThatThrownBy(() -> mail.send(new Alert(Alert.Kind.IMMEDIATE, Severity.HIGH, "x", "y", null)))
                .satisfies(e -> assertThat(String.valueOf(e.getMessage())).doesNotContain("wrong-secret-value"));
    }

    @Test
    void factoryProvidesMailType() {
        var factory = new MailChannelFactory();
        assertThat(factory.type()).isEqualTo("mail");
        assertThat(factory.create(channel(Severity.HIGH), ref -> "x").minSeverity()).isEqualTo(Severity.HIGH);
    }
}
