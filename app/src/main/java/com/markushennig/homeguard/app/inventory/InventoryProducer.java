package com.markushennig.homeguard.app.inventory;

import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryException;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import com.markushennig.homeguard.core.secret.EnvSecretResolver;
import com.markushennig.homeguard.core.secret.SecretResolver;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import java.nio.file.Path;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Loads and validates the inventory on startup. An invalid inventory stops the hub with a message that names each
 * problem's location (see {@link InventoryLoader}).
 */
@Singleton
public class InventoryProducer {

    private static final Logger LOG = Logger.getLogger(InventoryProducer.class);

    @ConfigProperty(name = "homeguard.inventory", defaultValue = "config/inventory.yaml")
    Path location;

    @Produces
    @Singleton
    @Startup
    Inventory inventory() {
        try {
            Inventory inventory = new InventoryLoader().load(location);
            LOG.infof("Inventory loaded from %s: %d site(s), %d website(s), plugins %s", location,
                    inventory.sites().size(), inventory.websites().size(), inventory.plugins().enabled());
            return inventory;
        } catch (InventoryException e) {
            LOG.error(e.getMessage());
            throw e;
        }
    }

    @Produces
    @Singleton
    SecretResolver secretResolver() {
        return new EnvSecretResolver();
    }
}
