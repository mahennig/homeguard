package com.markushennig.homeguard.app.alert;

import com.markushennig.homeguard.core.alert.AlertChannelFactory;
import com.markushennig.homeguard.core.alert.AlertRouter;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

@Singleton
public class AlertBeans {

    @Produces
    @Singleton
    AlertRouter alertRouter(Inventory inventory, Instance<AlertChannelFactory> factories, SecretResolver secrets) {
        return new AlertRouter(inventory.alerts(), AlertRouter.channels(inventory, factories.stream().toList(), secrets));
    }
}
