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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import tools.jackson.databind.JsonNode;

/** {@code pc.os-patch}: the last Windows update is recent. */
@Singleton
public class OsPatchCheck extends PcCheck {

    /** Month first, as osquery reports it. */
    private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("M/d/yyyy");

    @Inject
    public OsPatchCheck(AgentReports reports) {
        super(reports, "pc.os-patch", Kind.POSTURE, Severity.MEDIUM);
    }

    @Override
    CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx) {
        LocalDate latest = null;
        for (JsonNode row : report.rows("patches")) {
            try {
                LocalDate installed = LocalDate.parse(row.path("installed_on").asString().trim(), US_DATE);
                latest = latest == null || installed.isAfter(latest) ? installed : latest;
            } catch (DateTimeParseException e) {
                // some updates have no or an unreadable date
            }
        }
        if (latest == null) {
            return CheckOutcome.posture(Status.UNKNOWN, "Windows reported no update with a date", null);
        }
        long days = ChronoUnit.DAYS.between(latest, LocalDate.ofInstant(ctx.clock().instant(), ZoneOffset.UTC));
        return days <= ctx.settings().intParam("max_age_days", 35)
                ? CheckOutcome.pass("Last Windows update on " + latest)
                : CheckOutcome.warn("Last Windows update " + days + " days ago (" + latest + ")",
                        "Settings > Windows Update > Check for updates.");
    }
}
