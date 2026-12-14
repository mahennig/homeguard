package com.markushennig.homeguard.app.engine;

import com.markushennig.homeguard.app.persistence.AssetEntity;
import com.markushennig.homeguard.app.persistence.CheckRunEntity;
import com.markushennig.homeguard.app.persistence.PostureResultEntity;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.engine.ResultSink;
import com.markushennig.homeguard.core.engine.RunResult;
import com.markushennig.homeguard.core.plan.CheckPlan;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

/** Persists check runs and posture results, then hands the result to the finding lifecycle. */
@ApplicationScoped
public class RunRecorder implements ResultSink {

    @Inject
    Instance<RunListener> listeners;

    @Override
    @Transactional
    public void accept(CheckPlan.Entry entry, RunResult result) {
        AssetEntity asset = AssetEntity.findByKey(entry.asset().key())
                .orElseThrow(() -> new IllegalStateException("asset not synchronized: " + entry.asset().key()));

        var run = new CheckRunEntity();
        run.checkId = entry.check().id();
        run.asset = asset;
        run.startedAt = result.startedAt();
        run.durationMs = result.durationMs();
        run.outcome = result.outcome();
        run.error = result.error();
        run.persist();

        if (result.result() instanceof CheckOutcome.Posture posture) {
            var pr = new PostureResultEntity();
            pr.checkRun = run;
            pr.status = posture.status();
            pr.message = posture.message();
            pr.fixHint = posture.fixHint();
            pr.persist();
        }
        for (RunListener listener : listeners) {
            listener.onRun(entry, result, asset, run);
        }
    }

    /** Hook for the finding lifecycle; called inside the recording transaction. */
    public interface RunListener {
        void onRun(CheckPlan.Entry entry, RunResult result, AssetEntity asset, CheckRunEntity run);
    }
}
