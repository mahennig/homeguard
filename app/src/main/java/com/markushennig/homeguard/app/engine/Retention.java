package com.markushennig.homeguard.app.engine;

import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Duration;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Deletes old check runs; posture results go with them, snapshots and findings stay. */
@ApplicationScoped
public class Retention {

    private static final Logger LOG = Logger.getLogger(Retention.class);

    @Inject
    Clock clock;

    @ConfigProperty(name = "homeguard.retention.check-runs", defaultValue = "90d")
    Duration keep;

    @Scheduled(cron = "17 3 * * *", identity = "retention")
    @Transactional
    void purge() {
        long deleted = CheckRunEntity.delete("startedAt < ?1", clock.instant().minus(keep));
        if (deleted > 0) {
            LOG.infof("Retention: deleted %d check run(s) older than %s", deleted, keep);
        }
    }
}
