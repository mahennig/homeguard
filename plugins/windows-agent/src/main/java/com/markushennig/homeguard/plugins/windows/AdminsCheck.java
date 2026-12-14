package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.admins}: members of the local Administrators group. */
@Singleton
public class AdminsCheck extends PcSnapshotCheck {

    @Inject
    public AdminsCheck(AgentReports reports) {
        super(reports, "pc.admins", Severity.CRITICAL, DiffMode.ANY, "local_admins",
                "username", "sid");
    }
}
