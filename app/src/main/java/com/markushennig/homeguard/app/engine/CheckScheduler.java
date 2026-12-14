package com.markushennig.homeguard.app.engine;

import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.engine.CheckEngine;
import com.markushennig.homeguard.core.engine.CheckRunner;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.plan.CheckPlan;
import com.markushennig.homeguard.core.secret.SecretResolver;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.scheduler.Scheduler;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Builds the check plan from the inventory and the check beans, and schedules one job per (check, asset) with its
 * cron expression in the owner's time zone. Optionally runs every entry once shortly after startup.
 */
@ApplicationScoped
public class CheckScheduler {

    private static final Logger LOG = Logger.getLogger(CheckScheduler.class);

    @Inject
    Inventory inventory;
    @Inject
    Instance<Check> checks;
    @Inject
    Scheduler scheduler;
    @Inject
    CheckRunner runner;
    @Inject
    RunRecorder recorder;
    @Inject
    SecretResolver secrets;
    @Inject
    HttpFetcher http;
    @Inject
    Clock clock;

    @ConfigProperty(name = "homeguard.engine.enabled", defaultValue = "true")
    boolean enabled;

    @ConfigProperty(name = "homeguard.engine.run-on-start", defaultValue = "true")
    boolean runOnStart;

    @ConfigProperty(name = "homeguard.engine.start-delay", defaultValue = "20s")
    Duration startDelay;

    private CheckPlan plan;
    private CheckEngine engine;
    private ScheduledExecutorService startupRuns;

    /** Runs after asset synchronization (priority 100). */
    void onStart(@Observes @Priority(200) StartupEvent event) {
        plan = CheckPlan.build(inventory, checks.stream().toList());
        engine = new CheckEngine(runner, entry -> new DefaultCheckContext(entry.settings(), secrets, http, clock,
                inventory, Logger.getLogger("homeguard.check." + entry.check().id())), recorder);
        if (!enabled) {
            LOG.infof("Check engine disabled (homeguard.engine.enabled=false); %d job(s) planned", plan.entries().size());
            return;
        }
        String zone = inventory.owner().zone().getId();
        for (CheckPlan.Entry entry : plan.entries()) {
            scheduler.newJob(entry.jobId())
                    .setCron(entry.settings().schedule())
                    .setTimeZone(zone)
                    .setConcurrentExecution(Scheduled.ConcurrentExecution.SKIP)
                    .setTask(execution -> engine.execute(entry), true)
                    .schedule();
        }
        LOG.infof("Scheduled %d check job(s) in time zone %s", plan.entries().size(), zone);
        if (runOnStart && !plan.entries().isEmpty()) {
            startupRuns = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory());
            startupRuns.schedule(this::runAllOnce, startDelay.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private void runAllOnce() {
        LOG.infof("Initial run of %d check job(s)", plan.entries().size());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            plan.entries().forEach(entry -> executor.submit(() -> engine.execute(entry)));
        }
        startupRuns.shutdown();
    }

    public List<CheckPlan.Entry> entries() {
        return plan == null ? List.of() : plan.entries();
    }

    /** Runs one planned job immediately, e.g. from the dashboard. */
    public Optional<com.markushennig.homeguard.core.engine.RunResult> runNow(String jobId) {
        return entries().stream().filter(e -> e.jobId().equals(jobId)).findFirst().map(engine::execute);
    }
}
