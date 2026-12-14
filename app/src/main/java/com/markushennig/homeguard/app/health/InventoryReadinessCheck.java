package com.markushennig.homeguard.app.health;

import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

/** Ready once the inventory has been loaded and validated. */
@Readiness
@ApplicationScoped
public class InventoryReadinessCheck implements HealthCheck {

    @Inject
    Inventory inventory;

    @Override
    public HealthCheckResponse call() {
        return HealthCheckResponse.named("inventory").up()
                .withData("sites", inventory.sites().size())
                .withData("websites", inventory.websites().size())
                .build();
    }
}
