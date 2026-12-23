package com.markushennig.homeguard.app.alert;

import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.core.alert.Alert;
import com.markushennig.homeguard.core.alert.AlertRouter;
import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.engine.RunOutcome;
import com.markushennig.homeguard.core.finding.FindingStatus;
import com.markushennig.homeguard.core.inventory.Delivery;
import com.markushennig.homeguard.core.inventory.Inventory;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.scheduler.Scheduler;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;

/**
 * Daily digest and weekly report at the times in {@code alerts.schedules} (owner's time zone). An empty daily digest
 * is not sent. The weekly report lists open findings per area, EXPECTED changes and failed checks of the past week,
 * and also delivers findings routed to {@code weekly}.
 */
@ApplicationScoped
public class DigestService {

    private static final Logger LOG = Logger.getLogger(DigestService.class);
    private static final Duration WEEK = Duration.ofDays(7);
    /** Sorted here, not in SQL: severities are stored as text, so the database would list LOW before MEDIUM. */
    private static final Comparator<FindingEntity> MOST_SEVERE_FIRST =
            Comparator.<FindingEntity, Severity>comparing(f -> f.severity).thenComparing(f -> f.firstSeen);

    @Inject
    Inventory inventory;
    @Inject
    AlertRouter router;
    @Inject
    AlertComposer composer;
    @Inject
    Scheduler scheduler;
    @Inject
    Clock clock;

    void schedule(@Observes StartupEvent event) {
        String zone = inventory.owner().zone().getId();
        scheduler.newJob("daily-digest").setCron(inventory.alerts().schedules().daily()).setTimeZone(zone)
                .setConcurrentExecution(Scheduled.ConcurrentExecution.SKIP).setTask(e -> sendDaily()).schedule();
        scheduler.newJob("weekly-report").setCron(inventory.alerts().schedules().weekly()).setTimeZone(zone)
                .setConcurrentExecution(Scheduled.ConcurrentExecution.SKIP).setTask(e -> sendWeekly()).schedule();
    }

    private List<Severity> routedTo(Delivery delivery) {
        return Arrays.stream(Severity.values()).filter(s -> router.deliveryFor(s) == delivery).toList();
    }

    /** @return true if a digest was sent */
    public boolean sendDaily() {
        List<Severity> daily = routedTo(Delivery.DAILY);
        if (daily.isEmpty()) {
            return false;
        }
        ZoneId zone = inventory.owner().zone();
        record Pending(List<Long> ids, List<Views.FindingView> views) {
        }
        Pending pending = QuarkusTransaction.requiringNew().call(() -> {
            List<FindingEntity> findings = FindingEntity.<FindingEntity>list(
                    "from FindingEntity f join fetch f.asset where f.status = ?1 and f.notifiedAt is null "
                            + "and f.severity in ?2", FindingStatus.OPEN, daily)
                    .stream().sorted(MOST_SEVERE_FIRST).toList();
            return new Pending(findings.stream().map(f -> f.id).toList(),
                    findings.stream().map(f -> Views.of(f, zone)).toList());
        });
        if (pending.ids().isEmpty()) {
            LOG.debug("Daily digest: nothing new, not sent");
            return false;
        }
        AlertRouter.Delivered delivered = router.send(composer.daily(pending.views()));
        if (delivered.anySent()) {
            markNotified(pending.ids());
            LOG.infof("Daily digest sent with %d finding(s)", pending.ids().size());
            return true;
        }
        LOG.warnf("Daily digest not delivered: %s", delivered.failures());
        return false;
    }

    /** @return true if the report was sent */
    public boolean sendWeekly() {
        ZoneId zone = inventory.owner().zone();
        Instant now = clock.instant();
        Instant since = now.minus(WEEK);
        List<Severity> weekly = routedTo(Delivery.WEEKLY);
        record Report(List<Views.AreaGroup> areas, List<Views.FindingView> expected, List<Views.FailedCheck> failed,
                List<Long> toMark) {
        }
        Report report = QuarkusTransaction.requiringNew().call(() -> {
            List<FindingEntity> open = FindingEntity.<FindingEntity>list(
                    "from FindingEntity f join fetch f.asset where f.status in ?1",
                    List.of(FindingStatus.OPEN, FindingStatus.ACKNOWLEDGED));
            Map<String, List<Views.FindingView>> byArea = new LinkedHashMap<>();
            open.stream().sorted(Comparator.<FindingEntity, Area>comparing(f -> f.asset.area)
                            .thenComparing(MOST_SEVERE_FIRST))
                    .forEach(f -> byArea.computeIfAbsent(f.asset.area.name(), k -> new java.util.ArrayList<>())
                            .add(Views.of(f, zone)));
            List<Views.AreaGroup> areas = byArea.entrySet().stream()
                    .map(e -> new Views.AreaGroup(e.getKey(), e.getValue())).toList();

            List<Views.FindingView> expected = FindingEntity.<FindingEntity>list(
                    "from FindingEntity f join fetch f.asset where f.status = ?1 and f.lastSeen >= ?2 order by f.lastSeen",
                    FindingStatus.EXPECTED, since).stream().map(f -> Views.of(f, zone)).toList();

            List<CheckRunEntity> errors = CheckRunEntity.<CheckRunEntity>list(
                    "from CheckRunEntity r join fetch r.asset where r.outcome = ?1 and r.startedAt >= ?2 "
                            + "order by r.startedAt desc", RunOutcome.ERROR, since);
            Map<String, List<CheckRunEntity>> grouped = errors.stream().collect(Collectors.groupingBy(
                    r -> r.checkId + "@" + r.asset.key, LinkedHashMap::new, Collectors.toList()));
            List<Views.FailedCheck> failed = grouped.values().stream().map(runs -> {
                CheckRunEntity last = runs.get(0);
                return new Views.FailedCheck(last.checkId, last.asset.name, runs.size(), last.error,
                        Views.time(last.startedAt, zone));
            }).toList();

            List<Long> toMark = weekly.isEmpty() ? List.of() : open.stream()
                    .filter(f -> f.notifiedAt == null && weekly.contains(f.severity)).map(f -> f.id).toList();
            return new Report(areas, expected, failed, toMark);
        });

        String period = Views.time(since, zone).substring(0, 10) + " to " + Views.time(now, zone).substring(0, 10);
        Alert alert = composer.weekly(period, report.areas(), report.expected(), report.failed());
        AlertRouter.Delivered delivered = router.send(alert);
        if (delivered.anySent()) {
            markNotified(report.toMark());
            LOG.infof("Weekly report sent");
            return true;
        }
        LOG.warnf("Weekly report not delivered: %s", delivered.failures());
        return false;
    }

    private void markNotified(List<Long> ids) {
        if (ids.isEmpty()) {
            return;
        }
        QuarkusTransaction.requiringNew().run(() -> FindingEntity.update("notifiedAt = ?1 where id in ?2",
                clock.instant(), ids));
    }
}
