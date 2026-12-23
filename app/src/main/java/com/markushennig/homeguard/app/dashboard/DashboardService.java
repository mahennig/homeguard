package com.markushennig.homeguard.app.dashboard;

import com.markushennig.homeguard.app.alert.Views;
import com.markushennig.homeguard.app.engine.CheckScheduler;
import com.markushennig.homeguard.app.finding.JpaLifecycleStore;
import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.app.persistence.PostureResultEntity;
import com.markushennig.homeguard.app.persistence.SnapshotEntity;
import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.engine.RunOutcome;
import com.markushennig.homeguard.core.finding.AcceptedBy;
import com.markushennig.homeguard.core.finding.FindingStatus;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.plan.CheckPlan;
import com.markushennig.homeguard.core.score.PostureScore;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;
import tools.jackson.databind.json.JsonMapper;

/** Reads the overview and applies the actions a person takes on a finding. */
@ApplicationScoped
public class DashboardService {

    private static final Logger LOG = Logger.getLogger(DashboardService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** What a person can do with an active finding. */
    public enum Action {
        /** Known and being worked on: no more reminders until something else changes. */
        ACKNOWLEDGE,
        /** The change was intended: the state shown becomes the new baseline. */
        ACCEPT,
        /** Done or no longer relevant. Comes back if the next run still finds it. */
        CLOSE
    }

    public enum Result {
        DONE, NOT_FOUND,
        /** The finding is closed or has changed since the page was loaded. */
        CONFLICT
    }

    @Inject
    Inventory inventory;
    @Inject
    CheckScheduler scheduler;
    @Inject
    Clock clock;

    @Transactional
    public DashboardViews.Overview overview() {
        ZoneId zone = inventory.owner().zone();
        Map<String, CheckPlan.Entry> planned = scheduler.entries().stream()
                .collect(Collectors.toMap(CheckPlan.Entry::jobId, Function.identity()));

        // the latest run of every check that is still planned
        List<CheckRunEntity> runs = CheckRunEntity.<CheckRunEntity>list("from CheckRunEntity r join fetch r.asset "
                        + "where r.id in (select max(x.id) from CheckRunEntity x group by x.checkId, x.asset.id)").stream()
                .filter(r -> planned.containsKey(jobId(r)))
                .sorted(Comparator.comparing(DashboardService::jobId)).toList();

        Map<Area, List<PostureScore.Item>> items = new EnumMap<>(Area.class);
        planned.values().forEach(e -> items.computeIfAbsent(e.asset().area(), a -> new ArrayList<>()));
        if (!runs.isEmpty()) {
            PostureResultEntity.<PostureResultEntity>list("from PostureResultEntity p join fetch p.checkRun r "
                    + "join fetch r.asset where r.id in ?1", runs.stream().map(r -> r.id).toList())
                    .forEach(p -> items.get(planned.get(jobId(p.checkRun)).asset().area()).add(new PostureScore.Item(
                            planned.get(jobId(p.checkRun)).settings().severity(), p.status)));
        }

        List<FindingEntity> open = FindingEntity.<FindingEntity>list(
                "from FindingEntity f join fetch f.asset where f.status in ?1",
                List.of(FindingStatus.OPEN, FindingStatus.ACKNOWLEDGED)).stream()
                // sorted here: the database stores severities as text
                .sorted(Comparator.<FindingEntity, Severity>comparing(f -> f.severity)
                        .thenComparing(f -> f.firstSeen, Comparator.reverseOrder()))
                .toList();
        open.forEach(f -> items.computeIfAbsent(f.asset.area, a -> new ArrayList<>()));

        List<DashboardViews.AreaScore> areas = items.entrySet().stream().map(e -> {
            OptionalInt score = PostureScore.of(e.getValue());
            return new DashboardViews.AreaScore(e.getKey().name(), score.isPresent() ? score.getAsInt() : null,
                    open.stream().filter(f -> f.asset.area == e.getKey()).count());
        }).toList();

        return new DashboardViews.Overview(areas,
                open.stream().map(f -> new DashboardViews.Row(f.id, f.severity.name(), f.title, f.asset.name,
                        Views.time(f.firstSeen, zone), f.status == FindingStatus.ACKNOWLEDGED)).toList(),
                runs.stream().filter(r -> r.outcome == RunOutcome.ERROR).map(r -> new Views.FailedCheck(r.checkId,
                        r.asset.name, 1, r.error, Views.time(r.startedAt, zone))).toList(),
                planned.size());
    }

    private static String jobId(CheckRunEntity run) {
        return run.checkId + "@" + run.asset.key;
    }

    @Transactional
    public Optional<DashboardViews.Detail> detail(long id) {
        ZoneId zone = inventory.owner().zone();
        return Optional.ofNullable(FindingEntity.findWithAsset(id)).map(f -> new DashboardViews.Detail(
                Views.of(f, zone), f.status.name(), Views.time(f.resolvedAt, zone), f.status.active(),
                f.status == FindingStatus.ACKNOWLEDGED, f.status.active() && f.snapshotHash != null,
                f.snapshotHash == null ? "" : f.snapshotHash));
    }

    /**
     * @param seenSnapshot the snapshot hash from the page the person acted on. If the finding has changed since then,
     *                     nothing happens: otherwise a second, unseen change would be accepted along with the first.
     */
    @Transactional
    public Result apply(long id, Action action, String seenSnapshot) {
        FindingEntity finding = FindingEntity.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (finding == null) {
            return Result.NOT_FOUND;
        }
        String current = Objects.requireNonNullElse(finding.snapshotHash, "");
        if (!finding.status.active() || !current.equals(Objects.requireNonNullElse(seenSnapshot, ""))) {
            return Result.CONFLICT;
        }
        Instant now = clock.instant();
        switch (action) {
            case ACKNOWLEDGE -> finding.status = FindingStatus.ACKNOWLEDGED;
            case ACCEPT -> {
                Optional<SnapshotEntity> snapshot = snapshotOf(finding);
                if (snapshot.isEmpty()) {
                    return Result.CONFLICT;
                }
                new JpaLifecycleStore(null).acceptBaseline(finding.checkId, finding.asset.key, snapshot.get().id,
                        AcceptedBy.USER, now);
                finding.status = FindingStatus.EXPECTED;
                finding.resolvedAt = now;
            }
            case CLOSE -> {
                finding.status = FindingStatus.RESOLVED;
                finding.resolvedAt = now;
            }
        }
        LOG.infof("Dashboard: %s finding %d (%s on %s)", action, id, finding.checkId, finding.asset.key);
        return Result.DONE;
    }

    /** The snapshot the finding shows; checked against check, asset and hash before it can become a baseline. */
    private static Optional<SnapshotEntity> snapshotOf(FindingEntity finding) {
        if (finding.snapshotHash == null) {
            return Optional.empty();
        }
        long snapshotId = JSON.readTree(finding.details).path("snapshotId").asLong(-1);
        SnapshotEntity snapshot = SnapshotEntity.findById(snapshotId);
        return Optional.ofNullable(snapshot).filter(s -> s.checkId.equals(finding.checkId)
                && s.asset.id.equals(finding.asset.id) && s.contentHash.equals(finding.snapshotHash));
    }
}
