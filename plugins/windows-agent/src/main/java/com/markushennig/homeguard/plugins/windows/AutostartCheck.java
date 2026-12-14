package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.autostart}: autostart entries. */
@Singleton
public class AutostartCheck extends PcSnapshotCheck {

    @Inject
    public AutostartCheck(AgentReports reports) {
        super(reports, "pc.autostart", Severity.HIGH, DiffMode.ANY, "startup_items",
                "name", "path", "args", "source", "status", "username");
    }
}
