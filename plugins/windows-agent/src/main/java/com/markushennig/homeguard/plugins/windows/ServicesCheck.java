package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.services}: services that start automatically. */
@Singleton
public class ServicesCheck extends PcSnapshotCheck {

    @Inject
    public ServicesCheck(AgentReports reports) {
        super(reports, "pc.services", Severity.HIGH, DiffMode.ANY, "services_auto",
                "name", "path", "module_path", "user_account");
    }

    /** Per-user services get a new random suffix at every logon, e.g. {@code CDPUserSvc_3f2a1}. */
    @Override
    String value(String column, String value) {
        return super.value(column, "name".equals(column) ? value.replaceFirst("_[0-9a-f]{4,8}$", "") : value);
    }
}
