package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.browser-extensions}: Chrome and Edge extensions of all users and their permissions. */
@Singleton
public class BrowserExtensionsCheck extends PcSnapshotCheck {

    @Inject
    public BrowserExtensionsCheck(AgentReports reports) {
        super(reports, "pc.browser-extensions", Severity.HIGH, DiffMode.ADDITIONS_ONLY, "browser_extensions",
                "username", "browser_type", "name", "identifier", "permissions");
    }
}
