package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.scheduled-tasks}: scheduled tasks outside Microsoft's default paths. */
@Singleton
public class ScheduledTasksCheck extends PcSnapshotCheck {

    @Inject
    public ScheduledTasksCheck(AgentReports reports) {
        super(reports, "pc.scheduled-tasks", Severity.HIGH, DiffMode.ANY, "scheduled_tasks",
                "name", "path", "action", "enabled");
    }
}
