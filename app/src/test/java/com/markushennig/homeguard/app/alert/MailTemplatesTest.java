package com.markushennig.homeguard.app.alert;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.qute.Engine;
import io.quarkus.qute.ReflectionValueResolver;
import io.quarkus.qute.Template;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Renders the mail templates with a standalone Qute engine (no application start needed). */
class MailTemplatesTest {

    private static final Engine ENGINE = Engine.builder().addDefaults().addValueResolver(new ReflectionValueResolver())
            .build();

    private static Template template(String name) throws IOException {
        return ENGINE.parse(Files.readString(Path.of("src/main/resources/templates/mail", name), StandardCharsets.UTF_8));
    }

    private static final Views.FindingView FINDING = new Views.FindingView(7, "CRITICAL",
            "web.script-sources changed on example.test (1 added, 0 removed, 0 changed)", "web.script-sources",
            "example.test", "WEBSITE", "2026-12-01 10:00", "2026-12-01 11:00", null,
            List.of("+ /.scripts[]: \"evil.example\""), null);

    @Test
    void immediateShowsCheckAssetAndChanges() throws IOException {
        String text = template("immediate.txt").data("finding", FINDING).data("dashboardUrl", "https://hg").render();

        assertThat(text).startsWith("CRITICAL: web.script-sources changed")
                .contains("Asset:      example.test")
                .contains("+ /.scripts[]: \"evil.example\"")
                .contains("https://hg/findings/7");
    }

    @Test
    void htmlTemplatesRender() throws IOException {
        assertThat(template("immediate.html").data("finding", FINDING).data("dashboardUrl", "https://hg").render())
                .contains("<h2");
        assertThat(template("daily.html").data("findings", List.of(FINDING)).data("dashboardUrl", "x").render())
                .contains("Daily digest: 1 new finding(s)");
    }

    @Test
    void weeklyListsOpenFindingsPerAreaExpectedChangesAndFailedChecks() throws IOException {
        var expected = new Views.FindingView(8, "CRITICAL", "web.content changed on example.test", "web.content",
                "example.test", "WEBSITE", "", "", null, List.of(), "deploy run 42 succeeded");
        var failed = new Views.FailedCheck("dns.records", "example.test", 3, "FetchException: timeout", "2026-12-07 03:00");

        String text = template("weekly.txt").data("period", "2026-12-01 – 2026-12-07")
                .data("areas", List.of(new Views.AreaGroup("WEBSITE", List.of(FINDING)))).data("openCount", 1)
                .data("expected", List.of(expected)).data("failed", List.of(failed)).data("dashboardUrl", "x").render();

        assertThat(text).contains("OPEN FINDINGS (1)").contains("WEBSITE")
                .contains("EXPECTED CHANGES (1)").contains("deploy run 42 succeeded")
                .contains("FAILED CHECKS (1)").contains("dns.records on example.test: 3 error(s)");
    }

    @Test
    void weeklyWithoutContentSaysNone() throws IOException {
        String text = template("weekly.txt").data("period", "p").data("areas", List.of()).data("openCount", 0)
                .data("expected", List.of()).data("failed", List.of()).data("dashboardUrl", "x").render();

        assertThat(text).contains("OPEN FINDINGS (0)").contains("none");
    }
}
