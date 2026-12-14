package com.markushennig.homeguard.app.alert;

import com.markushennig.homeguard.core.heartbeat.Heartbeat;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Pings {@code alerts.heartbeat_url} every 15 minutes (ext.hub.heartbeat). */
@ApplicationScoped
public class HeartbeatJob {

    @Inject
    Inventory inventory;
    @Inject
    HttpFetcher http;
    @Inject
    SecretResolver secrets;

    @ConfigProperty(name = "homeguard.heartbeat.enabled", defaultValue = "true")
    boolean enabled;

    @Scheduled(every = "15m", delayed = "30s", identity = "heartbeat")
    void ping() {
        if (enabled && inventory.alerts().heartbeatUrl() != null) {
            new Heartbeat(http, secrets).ping(inventory.alerts().heartbeatUrl());
        }
    }
}
