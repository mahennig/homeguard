package com.markushennig.homeguard.core.heartbeat;

import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.secret.SecretRef;
import com.markushennig.homeguard.core.secret.SecretResolver;
import java.net.URI;
import java.time.Duration;
import org.jboss.logging.Logger;

/**
 * Pings the external heartbeat service (e.g. healthchecks.io). If the pings stop, the service alerts by itself, so a
 * stopped or tampered hub gets noticed. The ping URL is a secret: it is never logged.
 */
public class Heartbeat {

    private static final Logger LOG = Logger.getLogger(Heartbeat.class);

    private final HttpFetcher http;
    private final SecretResolver secrets;

    public Heartbeat(HttpFetcher http, SecretResolver secrets) {
        this.http = http;
        this.secrets = secrets;
    }

    /** @return true if the service acknowledged the ping */
    public boolean ping(SecretRef url) {
        try {
            URI uri = URI.create(secrets.resolve(url));
            var response = http.send(HttpFetcher.Request.get(uri).withTimeout(Duration.ofSeconds(10)));
            if (response.ok()) {
                LOG.debug("Heartbeat sent");
                return true;
            }
            LOG.warnf("Heartbeat rejected with HTTP %d", response.status());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // the message could contain the URL; log the type only
            LOG.warnf("Heartbeat failed: %s", e.getClass().getSimpleName());
        }
        return false;
    }
}
