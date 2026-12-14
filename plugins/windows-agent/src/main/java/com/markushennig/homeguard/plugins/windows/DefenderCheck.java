package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReport;
import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** {@code pc.defender}: antivirus and firewall are active according to Windows Security Center. */
@Singleton
public class DefenderCheck extends PcCheck {

    @Inject
    public DefenderCheck(AgentReports reports) {
        super(reports, "pc.defender", Kind.POSTURE, Severity.HIGH);
    }

    @Override
    CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx) {
        List<JsonNode> rows = report.rows("security_center");
        if (rows.isEmpty()) {
            return CheckOutcome.posture(Status.UNKNOWN, "The Windows Security Center reported nothing", null);
        }
        List<String> problems = new ArrayList<>();
        for (String product : List.of("antivirus", "firewall")) {
            String state = rows.get(0).path(product).asString();
            if (!"Good".equalsIgnoreCase(state)) {
                problems.add(product + " is \"" + state + "\"");
            }
        }
        return problems.isEmpty() ? CheckOutcome.pass("Antivirus and firewall are active")
                : CheckOutcome.fail(String.join(", ", problems), "Open Windows Security and turn on what is listed.");
    }
}
