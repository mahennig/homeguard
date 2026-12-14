package com.markushennig.homeguard.app.finding;

import com.markushennig.homeguard.app.engine.RunRecorder;
import com.markushennig.homeguard.app.persistence.AssetEntity;
import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.CheckSettings;
import com.markushennig.homeguard.core.engine.RunOutcome;
import com.markushennig.homeguard.core.engine.RunResult;
import com.markushennig.homeguard.core.finding.Correlator;
import com.markushennig.homeguard.core.finding.FindingLifecycle;
import com.markushennig.homeguard.core.finding.LifecycleEvent;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.plan.CheckPlan;
import com.markushennig.homeguard.core.secret.SecretResolver;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.time.Clock;
import org.jboss.logging.Logger;

/** Applies the finding lifecycle to every successful run and raises alerts after commit. */
@ApplicationScoped
public class FindingProcessor implements RunRecorder.RunListener {

    private static final Logger LOG = Logger.getLogger(FindingProcessor.class);

    @Inject
    Instance<Correlator> correlators;
    @Inject
    Event<FindingAlert> alerts;
    @Inject
    Clock clock;
    @Inject
    SecretResolver secrets;
    @Inject
    HttpFetcher http;
    @Inject
    Inventory inventory;

    private FindingLifecycle lifecycle;

    @PostConstruct
    void init() {
        lifecycle = new FindingLifecycle(correlators.stream().toList());
    }

    @Override
    public void onRun(CheckPlan.Entry entry, RunResult result, AssetEntity asset, CheckRunEntity run) {
        if (result.outcome() != RunOutcome.OK) {
            return;
        }
        var store = new JpaLifecycleStore(run);
        var severity = entry.settings().severity();
        LifecycleEvent event = switch (result.result()) {
            case CheckOutcome.Snapshot s -> lifecycle.onSnapshot(store, entry.check(), entry.asset(), severity, s,
                    context(entry.settings()), clock.instant());
            case CheckOutcome.Posture p -> lifecycle.onPosture(store, entry.check(), entry.asset(), severity, p,
                    clock.instant());
        };
        if (event.type() != LifecycleEvent.Type.NONE) {
            LOG.infof("%s: %s", entry.jobId(), event.type());
        }
        if (event.alert()) {
            alerts.fire(new FindingAlert(event.finding().id));
        }
    }

    private CheckContext context(CheckSettings settings) {
        Logger log = Logger.getLogger("homeguard.correlation");
        return new CheckContext() {
            @Override
            public CheckSettings settings() {
                return settings;
            }

            @Override
            public SecretResolver secrets() {
                return secrets;
            }

            @Override
            public HttpFetcher http() {
                return http;
            }

            @Override
            public Clock clock() {
                return clock;
            }

            @Override
            public Inventory inventory() {
                return inventory;
            }

            @Override
            public Logger log() {
                return log;
            }
        };
    }
}
