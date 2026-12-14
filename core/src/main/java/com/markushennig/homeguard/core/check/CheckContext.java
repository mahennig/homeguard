package com.markushennig.homeguard.core.check;

import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;
import java.time.Clock;
import org.jboss.logging.Logger;

/** What a check gets to do its work. */
public interface CheckContext {

    /** Effective settings including check-specific parameters such as {@code warn_days}. */
    CheckSettings settings();

    /** Resolves {@code ${ENV}} references. Never log what it returns. */
    SecretResolver secrets();

    /** HTTP client with timeouts, retry, backoff and rate limits. */
    HttpFetcher http();

    Clock clock();

    Inventory inventory();

    Logger log();
}
