package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.listening-ports}: programs reachable from other devices. */
@Singleton
public class ListeningPortsCheck extends PcSnapshotCheck {

    @Inject
    public ListeningPortsCheck(AgentReports reports) {
        super(reports, "pc.listening-ports", Severity.MEDIUM, DiffMode.ADDITIONS_ONLY, "listening_ports",
                "name", "path", "port", "protocol");
    }

    /** Dynamic ports (RFC 6335) differ after every start of a program. */
    @Override
    String value(String column, String value) {
        if ("port".equals(column) && value.matches("\\d{5}") && Integer.parseInt(value) >= 49152) {
            return "dynamic";
        }
        return super.value(column, value);
    }
}
