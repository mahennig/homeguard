package com.markushennig.homeguard.core.alert;

import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;

/** Creates channel instances from {@code alerts.channels} entries. Implemented by channel plugins as CDI beans. */
public interface AlertChannelFactory {

    String type();

    AlertChannel create(Inventory.Channel config, SecretResolver secrets);
}
