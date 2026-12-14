package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.programs}: installed programs, without versions. */
@Singleton
public class ProgramsCheck extends PcSnapshotCheck {

    @Inject
    public ProgramsCheck(AgentReports reports) {
        super(reports, "pc.programs", Severity.LOW, DiffMode.ADDITIONS_ONLY, "programs",
                "name", "publisher");
    }
}
