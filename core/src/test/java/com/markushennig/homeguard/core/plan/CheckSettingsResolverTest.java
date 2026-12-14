package com.markushennig.homeguard.core.plan;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckSettings;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import com.markushennig.homeguard.core.testing.StubCheck;
import java.util.List;
import org.junit.jupiter.api.Test;

class CheckSettingsResolverTest {

    private static final String BASE = """
            version: 1
            owner: { timezone: UTC }
            alerts:
              channels:
                - type: mail
                  smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                  to: you@example.com
            plugins:
              enabled: [website]
            """;

    private static Inventory inventory(String extra) {
        return new InventoryLoader().parse(BASE + extra, "test");
    }

    private static CheckSettings settings(Inventory inventory, StubCheck check, String domain) {
        Asset asset = AssetCatalog.from(inventory).stream().filter(a -> a.name().equals(domain)).findFirst().orElseThrow();
        return new CheckSettingsResolver(inventory).resolve(check, asset);
    }

    private static final StubCheck HEADERS = StubCheck.website("web.headers", Severity.MEDIUM);
    private static final StubCheck TLS_EXPIRY = StubCheck.website("web.tls.expiry", Severity.HIGH);

    @Test
    void pluginDefaultsApplyWithoutOverrides() {
        var inv = inventory("""
                websites:
                  - { domain: example.com, hosting: other }
                """);

        CheckSettings s = settings(inv, HEADERS, "example.com");

        assertThat(s.enabled()).isTrue();
        assertThat(s.severity()).isEqualTo(Severity.MEDIUM);
        assertThat(s.schedule()).isEqualTo("0 * * * *");
    }

    @Test
    void precedenceAssetOverExactOverWildcardOverDefault() {
        var inv = inventory("""
                checks:
                  "web.*":           { severity: LOW, schedule: "5 * * * *", warn_days: 10 }
                  "web.tls.*":       { warn_days: 12 }
                  "web.tls.expiry":  { severity: CRITICAL }
                websites:
                  - domain: example.com
                    hosting: other
                    checks:
                      "web.tls.expiry": { warn_days: 21 }
                  - { domain: example.org, hosting: other }
                """);

        CheckSettings onCom = settings(inv, TLS_EXPIRY, "example.com");
        assertThat(onCom.severity()).as("exact global beats wildcard").isEqualTo(Severity.CRITICAL);
        assertThat(onCom.schedule()).as("wildcard beats default").isEqualTo("5 * * * *");
        assertThat(onCom.intParam("warn_days", 14)).as("asset beats everything").isEqualTo(21);

        CheckSettings onOrg = settings(inv, TLS_EXPIRY, "example.org");
        assertThat(onOrg.intParam("warn_days", 14)).as("longer wildcard wins").isEqualTo(12);

        CheckSettings headers = settings(inv, HEADERS, "example.org");
        assertThat(headers.severity()).isEqualTo(Severity.LOW);
        assertThat(headers.intParam("warn_days", 14)).isEqualTo(10);
    }

    @Test
    void assetOverrideCanReEnableAGloballyDisabledCheck() {
        var inv = inventory("""
                checks:
                  "web.*": { enabled: false }
                websites:
                  - domain: example.com
                    hosting: other
                    checks:
                      "web.headers": { enabled: true }
                  - { domain: example.org, hosting: other }
                """);

        assertThat(settings(inv, HEADERS, "example.com").enabled()).isTrue();
        assertThat(settings(inv, HEADERS, "example.org").enabled()).isFalse();
    }

    @Test
    void disabledCheckIsNeverPlanned() {
        var inv = inventory("""
                checks:
                  "web.headers": { enabled: false }
                websites:
                  - { domain: example.com, hosting: other }
                """);

        CheckPlan plan = CheckPlan.build(inv, List.of(HEADERS, TLS_EXPIRY));

        assertThat(plan.entries()).extracting(CheckPlan.Entry::jobId).containsExactly("web.tls.expiry@website:example.com");
    }

    @Test
    void checksOfADisabledPluginAreNeverPlanned() {
        var inv = new InventoryLoader().parse(BASE.replace("enabled: [website]", "enabled: []") + """
                websites:
                  - { domain: example.com, hosting: other }
                """, "test");

        assertThat(CheckPlan.build(inv, List.of(HEADERS, TLS_EXPIRY)).entries()).isEmpty();
    }

    @Test
    void disabledWebsiteIsNoAsset() {
        var inv = inventory("""
                websites:
                  - { domain: example.com, hosting: other, enabled: false }
                """);

        assertThat(AssetCatalog.from(inv)).isEmpty();
    }
}
