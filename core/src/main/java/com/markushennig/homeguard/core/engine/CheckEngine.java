package com.markushennig.homeguard.core.engine;

import com.markushennig.homeguard.core.plan.CheckPlan;
import org.jboss.logging.Logger;

/**
 * Executes plan entries. Each execution is isolated: a failing check, or a failure while recording its result,
 * is logged and never propagates to the caller, so one broken check cannot stop the others.
 */
public class CheckEngine {

    private static final Logger LOG = Logger.getLogger(CheckEngine.class);

    private final CheckRunner runner;
    private final ContextFactory contexts;
    private final ResultSink sink;

    public CheckEngine(CheckRunner runner, ContextFactory contexts, ResultSink sink) {
        this.runner = runner;
        this.contexts = contexts;
        this.sink = sink;
    }

    /** Runs one entry and hands the result to the sink. Returns null only if even the context could not be built. */
    public RunResult execute(CheckPlan.Entry entry) {
        RunResult result;
        try {
            result = runner.run(entry.check(), entry.asset(), contexts.create(entry));
        } catch (RuntimeException e) {
            LOG.errorf("%s: cannot prepare run: %s", entry.jobId(), CheckRunner.describe(e));
            return null;
        }
        if (result.outcome() == RunOutcome.ERROR) {
            LOG.warnf("%s: ERROR after %d ms: %s", entry.jobId(), result.durationMs(), result.error());
        } else {
            LOG.debugf("%s: OK after %d ms", entry.jobId(), result.durationMs());
        }
        try {
            sink.accept(entry, result);
        } catch (RuntimeException e) {
            LOG.errorf(e, "%s: cannot record result", entry.jobId());
        }
        return result;
    }
}
