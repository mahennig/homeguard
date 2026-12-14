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
import java.time.Duration;

/** {@code pc.agent-freshness}: the PC reported within {@code max_report_age_days}. */
@Singleton
public class FreshnessCheck extends PcCheck {

    @Inject
    public FreshnessCheck(AgentReports reports) {
        super(reports, "pc.agent-freshness", Kind.POSTURE, Severity.LOW);
    }

    @Override
    CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx) {
        Duration age = Duration.between(report.receivedAt(), ctx.clock().instant());
        return age.compareTo(Duration.ofDays(pc.maxReportAgeDays())) <= 0
                ? CheckOutcome.pass("Last report " + age.toHours() + " h ago")
                : CheckOutcome.warn("Last report " + age.toDays() + " days ago",
                        "Switch the PC on with the VPN connected, then check agent.log in the homeguard folder under "
                                + "ProgramData.");
    }
}
