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
import tools.jackson.databind.JsonNode;

/** {@code pc.bitlocker}: the system drive is fully encrypted and protection is on. */
@Singleton
public class BitlockerCheck extends PcCheck {

    @Inject
    public BitlockerCheck(AgentReports reports) {
        super(reports, "pc.bitlocker", Kind.POSTURE, Severity.HIGH);
    }

    @Override
    CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx) {
        String drive = ctx.settings().stringParam("drive", "C:");
        String hint = "Settings > Privacy & security > Device encryption (or BitLocker).";
        for (JsonNode row : report.rows("bitlocker")) {
            if (!drive.equalsIgnoreCase(row.path("drive_letter").asString())) {
                continue;
            }
            boolean encrypted = "1".equals(row.path("conversion_status").asString());
            boolean protectionOn = "1".equals(row.path("protection_status").asString());
            if (encrypted && protectionOn) {
                return CheckOutcome.pass(drive + " is encrypted and protected");
            }
            return CheckOutcome.fail(drive + (encrypted ? " is encrypted, but protection is off or suspended"
                    : " is not fully encrypted"), hint);
        }
        return CheckOutcome.fail("No BitLocker information for " + drive + "; it is probably not encrypted", hint);
    }
}
