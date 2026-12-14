package com.markushennig.homeguard.app.alert;

import com.markushennig.homeguard.app.finding.FindingAlert;
import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.core.alert.Alert;
import com.markushennig.homeguard.core.alert.AlertRouter;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.finding.FindingStatus;
import com.markushennig.homeguard.core.inventory.Delivery;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import org.jboss.logging.Logger;

/**
 * Sends immediate alerts. Findings routed to {@code daily} or {@code weekly} wait for the digest; {@code off} is never
 * sent. An immediate alert that could not be delivered is retried every 5 minutes.
 */
@ApplicationScoped
public class AlertService {

    private static final Logger LOG = Logger.getLogger(AlertService.class);

    @Inject
    AlertRouter router;
    @Inject
    AlertComposer composer;
    @Inject
    Clock clock;

    void onFinding(@Observes(during = TransactionPhase.AFTER_SUCCESS) FindingAlert event) {
        try {
            sendImmediate(event.findingId());
        } catch (RuntimeException e) {
            LOG.errorf(e, "Cannot send alert for finding %d", event.findingId());
        }
    }

    /** @return true if the finding was sent or does not need an immediate alert */
    public boolean sendImmediate(long findingId) {
        FindingEntity finding = QuarkusTransaction.requiringNew().call(() -> FindingEntity.findWithAsset(findingId));
        if (finding == null || !finding.status.active() || finding.notifiedAt != null
                || router.deliveryFor(finding.severity) != Delivery.IMMEDIATE) {
            return true;
        }
        Alert alert = composer.immediate(finding);
        AlertRouter.Delivered delivered = router.send(alert);
        if (delivered.anySent()) {
            QuarkusTransaction.requiringNew().run(() -> FindingEntity.update("notifiedAt = ?1 where id = ?2",
                    clock.instant(), findingId));
            LOG.infof("Alert sent for finding %d (%s)", findingId, finding.severity);
            return true;
        }
        LOG.warnf("Alert for finding %d not delivered (%s); will retry", findingId,
                delivered.failures().isEmpty() ? "no channel accepts it" : String.join("; ", delivered.failures()));
        return false;
    }

    @Scheduled(every = "5m", delayed = "2m", identity = "alert-retry")
    void retryPending() {
        List<Severity> immediate = Arrays.stream(Severity.values())
                .filter(s -> router.deliveryFor(s) == Delivery.IMMEDIATE).toList();
        if (immediate.isEmpty()) {
            return;
        }
        List<Long> pending = QuarkusTransaction.requiringNew().call(() -> FindingEntity
                .<FindingEntity>list("notifiedAt is null and status = ?1 and severity in ?2", FindingStatus.OPEN, immediate)
                .stream().map(f -> f.id).toList());
        for (Long id : pending) {
            if (!sendImmediate(id)) {
                break; // channels are down; try again next round
            }
        }
    }
}
