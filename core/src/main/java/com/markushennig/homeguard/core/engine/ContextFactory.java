package com.markushennig.homeguard.core.engine;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.plan.CheckPlan;

@FunctionalInterface
public interface ContextFactory {
    CheckContext create(CheckPlan.Entry entry);
}
