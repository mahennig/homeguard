package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReport;
import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.inventory.Inventory;
import java.util.Optional;

/** Base of all checks on the latest agent report of a Windows PC. */
abstract class PcCheck implements Check {

    private final AgentReports reports;
    private final String id;
    private final Kind kind;
    private final Severity severity;

    PcCheck(AgentReports reports, String id, Kind kind, Severity severity) {
        this.reports = reports;
        this.id = id;
        this.kind = kind;
        this.severity = severity;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String plugin() {
        return "windows-agent";
    }

    @Override
    public Area area() {
        return Area.PC;
    }

    @Override
    public Kind kind() {
        return kind;
    }

    @Override
    public String defaultSchedule() {
        return "*/15 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return severity;
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.is(Inventory.Pc.class) && "windows".equals(asset.source(Inventory.Pc.class).os());
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) {
        Inventory.Pc pc = asset.source(Inventory.Pc.class);
        Optional<AgentReport> report = reports.latest(pc.name());
        if (report.isPresent()) {
            return evaluate(pc, report.get(), ctx);
        }
        if (kind == Kind.POSTURE) {
            return CheckOutcome.posture(Status.UNKNOWN, "No report from " + pc.name() + " yet",
                    "Install the agent on the PC (agent/install.ps1).");
        }
        throw new IllegalStateException("no report from " + pc.name() + " yet");
    }

    abstract CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx);
}
