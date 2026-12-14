package com.markushennig.homeguard.core.testing;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckSettings;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;
import java.time.Clock;
import java.util.Map;
import org.jboss.logging.Logger;

/** Simple check context for tests. */
public record TestContext(CheckSettings settings, SecretResolver secrets, HttpFetcher http, Clock clock,
        Inventory inventory) implements CheckContext {

    public static TestContext of(Clock clock) {
        return new TestContext(new CheckSettings(true, Severity.HIGH, "0 * * * *", Map.of()), ref -> "secret",
                HttpFetcher.builder().maxAttempts(1).build(), clock, null);
    }

    public TestContext withParams(Map<String, Object> params) {
        return new TestContext(new CheckSettings(true, settings.severity(), settings.schedule(), params), secrets, http,
                clock, inventory);
    }

    public TestContext withHttp(HttpFetcher fetcher) {
        return new TestContext(settings, secrets, fetcher, clock, inventory);
    }

    public TestContext withInventory(Inventory inv) {
        return new TestContext(settings, secrets, http, clock, inv);
    }

    public TestContext withSecrets(SecretResolver resolver) {
        return new TestContext(settings, resolver, http, clock, inventory);
    }

    @Override
    public Logger log() {
        return Logger.getLogger("test");
    }
}
