package com.markushennig.homeguard.core.engine;

import com.markushennig.homeguard.core.plan.CheckPlan;

/** Persists a run and acts on its result (findings, alerts). */
@FunctionalInterface
public interface ResultSink {
    void accept(CheckPlan.Entry entry, RunResult result);
}
