package com.markushennig.homeguard.core.alert;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Delivery;
import com.markushennig.homeguard.core.inventory.Inventory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;

/**
 * Routes by severity ({@code alerts.routing}: immediate, daily, weekly, off) and sends through every channel whose
 * minimum severity is met. A failing channel never prevents delivery through the others.
 */
public class AlertRouter {

    private static final Logger LOG = Logger.getLogger(AlertRouter.class);

    public record Delivered(int sent, List<String> failures) {
        public boolean anySent() {
            return sent > 0;
        }
    }

    private final Inventory.Alerts config;
    private final List<AlertChannel> channels;

    public AlertRouter(Inventory.Alerts config, List<AlertChannel> channels) {
        this.config = config;
        this.channels = List.copyOf(channels);
    }

    /** Builds the channels from the inventory with the available factories; unknown types are skipped with a warning. */
    public static List<AlertChannel> channels(Inventory inventory, Collection<AlertChannelFactory> factories,
            com.markushennig.homeguard.core.secret.SecretResolver secrets) {
        Map<String, AlertChannelFactory> byType = factories.stream()
                .collect(Collectors.toMap(AlertChannelFactory::type, Function.identity(), (a, b) -> a));
        List<AlertChannel> result = new ArrayList<>();
        for (Inventory.Channel channel : inventory.alerts().channels()) {
            AlertChannelFactory factory = byType.get(channel.type());
            if (factory == null) {
                LOG.warnf("No plugin for alert channel type '%s'; channel ignored", channel.type());
            } else {
                result.add(factory.create(channel, secrets));
            }
        }
        return result;
    }

    public Delivery deliveryFor(Severity severity) {
        return config.deliveryFor(severity);
    }

    public List<AlertChannel> channels() {
        return channels;
    }

    public Delivered send(Alert alert) {
        int sent = 0;
        List<String> failures = new ArrayList<>();
        for (AlertChannel channel : channels) {
            if (alert.kind() == Alert.Kind.IMMEDIATE && !alert.severity().atLeast(channel.minSeverity())) {
                continue;
            }
            try {
                channel.send(alert);
                sent++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failures.add(channel.type() + ": interrupted");
            } catch (Exception e) {
                String reason = channel.type() + ": " + e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")");
                failures.add(reason);
                LOG.errorf("Alert channel failed: %s", reason);
            }
        }
        return new Delivered(sent, failures);
    }
}
