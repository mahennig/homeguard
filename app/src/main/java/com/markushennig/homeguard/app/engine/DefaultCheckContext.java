package com.markushennig.homeguard.app.engine;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckSettings;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;
import java.time.Clock;
import org.jboss.logging.Logger;

record DefaultCheckContext(CheckSettings settings, SecretResolver secrets, HttpFetcher http, Clock clock,
        Inventory inventory, Logger log) implements CheckContext {
}
