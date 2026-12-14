package com.markushennig.homeguard.plugins.windows;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.markushennig.homeguard.core.agent.AgentReport;
import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretRef;
import com.markushennig.homeguard.core.testing.TestContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class PcChecksTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Asset LAPTOP = new Asset("pc:laptop", Area.PC, "windows", "laptop", Map.of(),
            new Inventory.Pc("laptop", "windows", List.of(), SecretRef.parse("${LAPTOP_HASH}"), null, null));

    private static AgentReports report(String query, String rows) {
        return report(NOW, "{\"results\":{\"" + query + "\":" + rows + "}}");
    }

    private static AgentReports report(Instant receivedAt, String body) {
        return device -> Optional.of(new AgentReport(device, receivedAt, JSON.readTree(body)));
    }

    private static CheckOutcome run(PcCheck check) {
        assertThat(check.appliesTo(LAPTOP)).isTrue();
        return check.run(LAPTOP, TestContext.of(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    private static Status status(PcCheck check) {
        return ((CheckOutcome.Posture) run(check)).status();
    }

    private static JsonNode snapshot(PcCheck check) {
        return ((CheckOutcome.Snapshot) run(check)).content();
    }

    @Test
    void newAdminChangesTheSnapshot() {
        String you = "{\"username\":\"you\",\"sid\":\"S-1-5-21-1\",\"type\":\"local\"}";
        JsonNode before = snapshot(new AdminsCheck(report("local_admins", "[" + you + "]")));
        JsonNode after = snapshot(new AdminsCheck(report("local_admins",
                "[" + you + ",{\"username\":\"evil\",\"sid\":\"S-1-5-21-2\"}]")));

        assertThat(before.get("local_admins").size()).isEqualTo(1);
        assertThat(after.get("local_admins").size()).isEqualTo(2);
        assertThat(after.toString()).contains("evil");
    }

    @Test
    void updatesAndLogonsDoNotChangeServices() {
        String rows = """
                [{"name":"CDPUserSvc_%s","path":"C:\\\\Windows\\\\svchost.exe -k x","module_path":"","user_account":""},
                 {"name":"WinDefend","path":"C:\\\\Defender\\\\Platform\\\\%s\\\\MsMpEng.exe","module_path":"",
                  "user_account":"LocalSystem"}]""";
        JsonNode first = snapshot(new ServicesCheck(report("services_auto", rows.formatted("3f2a1", "4.18.2511.3-0"))));

        assertThat(snapshot(new ServicesCheck(report("services_auto", rows.formatted("9bc04", "4.18.2512.1-0")))))
                .isEqualTo(first);
        assertThat(first.toString()).contains("\"CDPUserSvc\"", "<version>", "MsMpEng.exe");
    }

    @Test
    void dynamicPortsAreCollapsed() {
        JsonNode ports = snapshot(new ListeningPortsCheck(report("listening_ports", """
                [{"name":"a.exe","path":"a","port":"49664","protocol":"6","address":"0.0.0.0"},
                 {"name":"a.exe","path":"a","port":"50001","protocol":"6","address":"0.0.0.0"},
                 {"name":"b.exe","path":"b","port":"445","protocol":"6","address":"::"}]"""))).get("listening_ports");

        assertThat(ports.size()).isEqualTo(2);
        assertThat(ports.toString()).contains("dynamic", "445").doesNotContain("49664");
    }

    @Test
    void remainingSnapshotsKeepWhatMatters() {
        assertThat(snapshot(new AutostartCheck(report("startup_items",
                "[{\"name\":\"x\",\"path\":\"x.exe\",\"status\":\"enabled\"}]"))).toString()).contains("x.exe");
        assertThat(snapshot(new ScheduledTasksCheck(report("scheduled_tasks",
                "[{\"name\":\"t\",\"path\":\"\\\\t\",\"action\":\"cmd.exe\",\"enabled\":\"1\"}]"))).toString())
                .contains("cmd.exe");
        assertThat(snapshot(new ProgramsCheck(report("programs",
                "[{\"name\":\"Tool\",\"version\":\"1.2.3\",\"publisher\":\"P\"}]"))).toString())
                .contains("Tool").doesNotContain("1.2.3");
        assertThat(snapshot(new BrowserExtensionsCheck(report("browser_extensions",
                "[{\"username\":\"you\",\"name\":\"E\",\"identifier\":\"abc\",\"version\":\"9.9\",\"permissions\":\"tabs\"}]")))
                .toString()).contains("abc", "tabs", "you").doesNotContain("9.9");
    }

    @Test
    void bitlocker() {
        String rows = "[{\"drive_letter\":\"D:\",\"protection_status\":\"0\",\"conversion_status\":\"0\"},"
                + "{\"drive_letter\":\"C:\",\"protection_status\":\"%s\",\"conversion_status\":\"%s\"}]";
        assertThat(status(new BitlockerCheck(report("bitlocker", rows.formatted("1", "1"))))).isEqualTo(Status.PASS);
        assertThat(status(new BitlockerCheck(report("bitlocker", rows.formatted("0", "1"))))).isEqualTo(Status.FAIL);
        assertThat(status(new BitlockerCheck(report("bitlocker", rows.formatted("0", "0"))))).isEqualTo(Status.FAIL);
        assertThat(status(new BitlockerCheck(report("bitlocker", "[]")))).isEqualTo(Status.FAIL);
    }

    @Test
    void defender() {
        assertThat(status(new DefenderCheck(report("security_center",
                "[{\"antivirus\":\"Good\",\"firewall\":\"Good\"}]")))).isEqualTo(Status.PASS);
        var off = (CheckOutcome.Posture) run(new DefenderCheck(report("security_center",
                "[{\"antivirus\":\"Good\",\"firewall\":\"Poor\"}]")));
        assertThat(off.status()).isEqualTo(Status.FAIL);
        assertThat(off.message()).isEqualTo("firewall is \"Poor\"");
        assertThat(status(new DefenderCheck(report("security_center", "[]")))).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void dailyUser() {
        String body = "{\"results\":{\"local_admins\":[{\"username\":\"Admin\"}],\"logged_in_users\":[{\"user\":\"%s\"}]}}";
        assertThat(status(new DailyUserCheck(report(NOW, body.formatted("you"))))).isEqualTo(Status.PASS);
        assertThat(status(new DailyUserCheck(report(NOW, body.formatted("admin"))))).isEqualTo(Status.WARN);
        assertThat(status(new DailyUserCheck(report(NOW, body.formatted("PC\\\\admin"))))).isEqualTo(Status.WARN);
        assertThat(status(new DailyUserCheck(report(NOW, body.formatted(""))))).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void osPatchUsesTheLatestReadableDate() {
        assertThat(status(new OsPatchCheck(report("patches",
                "[{\"installed_on\":\"1/5/2026\"},{\"installed_on\":\"11/12/2026\"},{\"installed_on\":\"\"}]"))))
                .isEqualTo(Status.PASS);
        assertThat(status(new OsPatchCheck(report("patches", "[{\"installed_on\":\"10/1/2026\"}]")))).isEqualTo(Status.WARN);
        assertThat(status(new OsPatchCheck(report("patches", "[{\"installed_on\":\"?\"}]")))).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void tailscaleService() {
        assertThat(status(new TailscaleServiceCheck(report("tailscale_service", "[{\"status\":\"RUNNING\"}]"))))
                .isEqualTo(Status.PASS);
        assertThat(status(new TailscaleServiceCheck(report("tailscale_service", "[]")))).isEqualTo(Status.WARN);
    }

    @Test
    void freshness() {
        assertThat(status(new FreshnessCheck(report(NOW.minus(Duration.ofDays(6)), "{}")))).isEqualTo(Status.PASS);
        assertThat(status(new FreshnessCheck(report(NOW.minus(Duration.ofDays(8)), "{}")))).isEqualTo(Status.WARN);
    }

    @Test
    void missingReportOrFailedQueryIsNeverAnEmptyResult() {
        assertThat(status(new BitlockerCheck(device -> Optional.empty()))).isEqualTo(Status.UNKNOWN);
        assertThatThrownBy(() -> run(new AdminsCheck(device -> Optional.empty()))).hasMessageContaining("no report");
        assertThatThrownBy(() -> run(new AdminsCheck(report(NOW,
                "{\"results\":{},\"errors\":{\"local_admins\":\"exit code 1\"}}")))).hasMessageContaining("failed on the PC");
    }

    /** Guards against a renamed query or column in the agent's query pack. */
    @Test
    void queryPackDeliversWhatTheChecksRead() throws IOException {
        JsonNode queries = JSON.readTree(Files.readString(Path.of("..", "..", "agent", "queries.json"))).get("queries");
        Map.of("bitlocker", List.of("drive_letter", "protection_status", "conversion_status"),
                "security_center", List.of("antivirus", "firewall"),
                "local_admins", List.of("username", "AS sid"),
                "logged_in_users", List.of("user"),
                "startup_items", List.of("name", "path", "args", "source", "status", "username"),
                "services_auto", List.of("name", "path", "module_path", "user_account"),
                "scheduled_tasks", List.of("name", "path", "action", "enabled"),
                "listening_ports", List.of("name", "path", "port", "protocol"),
                "browser_extensions", List.of("username", "browser_type", "name", "identifier", "permissions"),
                "patches", List.of("installed_on"))
                .forEach((query, columns) -> assertThat(queries.path(query).asString()).as(query).contains(columns));
    }
}
