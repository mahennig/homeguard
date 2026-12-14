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
import java.util.Set;
import java.util.TreeSet;

/** {@code pc.daily-user-not-admin}: nobody who is logged in is a local administrator. */
@Singleton
public class DailyUserCheck extends PcCheck {

    @Inject
    public DailyUserCheck(AgentReports reports) {
        super(reports, "pc.daily-user-not-admin", Kind.POSTURE, Severity.MEDIUM);
    }

    @Override
    CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx) {
        Set<String> admins = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        report.rows("local_admins").forEach(row -> admins.add(row.path("username").asString()));
        Set<String> loggedIn = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        // the name may have a domain prefix, separated by a backslash
        report.rows("logged_in_users").forEach(row ->
                loggedIn.add(row.path("user").asString().replaceFirst("^.*\\\\", "")));
        loggedIn.remove("");
        if (loggedIn.isEmpty()) {
            return CheckOutcome.posture(Status.UNKNOWN, "Nobody was logged in at the time of the report", null);
        }
        loggedIn.retainAll(admins);
        return loggedIn.isEmpty() ? CheckOutcome.pass("No logged-in user is an administrator")
                : CheckOutcome.warn("Logged in with administrator rights: " + String.join(", ", loggedIn),
                        "Use a standard account for everyday work and a separate administrator account for changes.");
    }
}
