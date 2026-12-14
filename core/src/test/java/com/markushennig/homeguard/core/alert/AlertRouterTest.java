package com.markushennig.homeguard.core.alert;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Delivery;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlertRouterTest {

    private static final String YAML = """
            version: 1
            owner: { timezone: UTC }
            alerts:
              channels:
                - type: mail
                  smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                  to: you@example.com
              routing:
                HIGH: immediate
                LOW: "off"
            plugins: { enabled: [] }
            """;

    private final Inventory inventory = new InventoryLoader().parse(YAML, "test");

    record Recording(String type, Severity minSeverity, List<Alert> sent, boolean fail) implements AlertChannel {
        @Override
        public void send(Alert alert) {
            if (fail) {
                throw new IllegalStateException("smtp down");
            }
            sent.add(alert);
        }
    }

    private static Alert immediate(Severity severity) {
        return new Alert(Alert.Kind.IMMEDIATE, severity, "s", "t", null);
    }

    @Test
    void routingFollowsInventoryWithDefaults() {
        var router = new AlertRouter(inventory.alerts(), List.of());

        assertThat(router.deliveryFor(Severity.CRITICAL)).isEqualTo(Delivery.IMMEDIATE);
        assertThat(router.deliveryFor(Severity.HIGH)).isEqualTo(Delivery.IMMEDIATE);
        assertThat(router.deliveryFor(Severity.MEDIUM)).isEqualTo(Delivery.WEEKLY);
        assertThat(router.deliveryFor(Severity.LOW)).isEqualTo(Delivery.OFF);
    }

    @Test
    void channelMinimumSeverityFiltersImmediateAlertsButNotDigests() {
        List<Alert> push = new ArrayList<>();
        List<Alert> mail = new ArrayList<>();
        var router = new AlertRouter(inventory.alerts(), List.of(
                new Recording("push", Severity.CRITICAL, push, false),
                new Recording("mail", Severity.LOW, mail, false)));

        router.send(immediate(Severity.HIGH));
        router.send(new Alert(Alert.Kind.DAILY_DIGEST, Severity.MEDIUM, "digest", "t", null));

        assertThat(push).extracting(Alert::subject).containsExactly("digest");
        assertThat(mail).extracting(Alert::subject).containsExactly("s", "digest");
    }

    @Test
    void failingChannelDoesNotStopTheOthers() {
        List<Alert> mail = new ArrayList<>();
        var router = new AlertRouter(inventory.alerts(), List.of(
                new Recording("broken", Severity.LOW, new ArrayList<>(), true),
                new Recording("mail", Severity.LOW, mail, false)));

        AlertRouter.Delivered delivered = router.send(immediate(Severity.CRITICAL));

        assertThat(delivered.sent()).isEqualTo(1);
        assertThat(delivered.failures()).containsExactly("broken: IllegalStateException (smtp down)");
        assertThat(mail).hasSize(1);
    }

    @Test
    void unknownChannelTypeIsSkipped() {
        assertThat(AlertRouter.channels(inventory, List.of(), ref -> "x")).isEmpty();
    }
}
