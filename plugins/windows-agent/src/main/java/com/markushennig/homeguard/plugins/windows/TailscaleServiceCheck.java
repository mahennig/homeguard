package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReport;
import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/** {@code pc.tailscale}: the Tailscale service is running. */
@Singleton
public class TailscaleServiceCheck extends PcCheck {

    @Inject
    public TailscaleServiceCheck(AgentReports reports) {
        super(reports, "pc.tailscale", Kind.POSTURE, Severity.MEDIUM);
    }

    @Override
    CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx) {
        boolean running = report.rows("tailscale_service").stream()
                .anyMatch(row -> "RUNNING".equalsIgnoreCase(row.path("status").asString()));
        return running ? CheckOutcome.pass("Tailscale is running")
                : CheckOutcome.warn("The Tailscale service is not installed or not running", "Start Tailscale on the PC.");
    }
}
