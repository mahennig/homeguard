package com.markushennig.homeguard.app.alert;

import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.core.alert.Alert;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import io.quarkus.qute.Location;
import io.quarkus.qute.Template;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Renders immediate alerts, daily digests and weekly reports from the Qute templates in {@code templates/mail}. */
@ApplicationScoped
public class AlertComposer {

    @Inject
    Inventory inventory;

    @ConfigProperty(name = "homeguard.dashboard.url", defaultValue = "http://127.0.0.1:8080")
    String dashboardUrl;

    @Location("mail/immediate.txt")
    Template immediateText;
    @Location("mail/immediate.html")
    Template immediateHtml;
    @Location("mail/daily.txt")
    Template dailyText;
    @Location("mail/daily.html")
    Template dailyHtml;
    @Location("mail/weekly.txt")
    Template weeklyText;
    @Location("mail/weekly.html")
    Template weeklyHtml;

    /** Requires the finding's asset to be loaded. */
    public Alert immediate(FindingEntity finding) {
        Views.FindingView view = Views.of(finding, inventory.owner().zone());
        String subject = "[" + finding.severity + "] " + finding.title;
        return new Alert(Alert.Kind.IMMEDIATE, finding.severity, subject,
                immediateText.data("finding", view).data("dashboardUrl", dashboardUrl).render(),
                immediateHtml.data("finding", view).data("dashboardUrl", dashboardUrl).render());
    }

    public Alert daily(List<Views.FindingView> findings) {
        Severity highest = highest(findings.stream());
        String subject = "[digest] " + findings.size() + " new finding(s), highest " + highest;
        return new Alert(Alert.Kind.DAILY_DIGEST, highest, subject,
                dailyText.data("findings", findings).data("dashboardUrl", dashboardUrl).render(),
                dailyHtml.data("findings", findings).data("dashboardUrl", dashboardUrl).render());
    }

    public Alert weekly(String period, List<Views.AreaGroup> areas, List<Views.FindingView> expected,
            List<Views.FailedCheck> failed) {
        int open = areas.stream().mapToInt(a -> a.findings().size()).sum();
        Severity highest = highest(areas.stream().flatMap(a -> a.findings().stream()));
        String subject = "[report] weekly report: " + open + " open finding(s), " + failed.size() + " failed check(s)";
        return new Alert(Alert.Kind.WEEKLY_REPORT, highest, subject,
                weeklyText.data("period", period).data("areas", areas).data("openCount", open)
                        .data("expected", expected).data("failed", failed).data("dashboardUrl", dashboardUrl).render(),
                weeklyHtml.data("period", period).data("areas", areas).data("openCount", open)
                        .data("expected", expected).data("failed", failed).data("dashboardUrl", dashboardUrl).render());
    }

    private static Severity highest(Stream<Views.FindingView> findings) {
        return findings.map(f -> Severity.valueOf(f.severity())).min(Comparator.naturalOrder()).orElse(Severity.LOW);
    }
}
