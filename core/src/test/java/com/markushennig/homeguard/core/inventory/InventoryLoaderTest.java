package com.markushennig.homeguard.core.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.markushennig.homeguard.core.check.Severity;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class InventoryLoaderTest {

    private final InventoryLoader loader = new InventoryLoader();

    private static final String MINIMAL = """
            version: 1
            owner: { timezone: Europe/Berlin }
            alerts:
              channels:
                - type: mail
                  smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                  to: you@example.com
            plugins:
              enabled: [website]
            """;

    @Test
    void loadsTheExampleInventory() {
        Inventory inventory = loader.load(Path.of("..", "config", "inventory.example.yaml"));

        assertThat(inventory.owner().timezone()).isEqualTo("Europe/Berlin");
        assertThat(inventory.websites()).extracting(Inventory.Website::domain).containsExactly("example.com", "example.org");
        assertThat(inventory.websites().get(0).paths()).containsExactly("/", "/about/");
        assertThat(inventory.websites().get(1).checks().get("web.content").severity()).contains(Severity.CRITICAL);
        assertThat(inventory.checks().get("dns.caa").enabled()).contains(false);
        assertThat(inventory.alerts().channels().get(0).smtp().password().name()).isEqualTo("SMTP_PASSWORD");
        assertThat(inventory.alerts().deliveryFor(Severity.CRITICAL)).isEqualTo(Delivery.IMMEDIATE);
        assertThat(inventory.sites().get(0).router().isFritzbox()).isTrue();
        assertThat(inventory.accounts().github().watchdog().repo()).isEqualTo("you/homeguard-watchdog");
        assertThat(inventory.pluginEnabled("website")).isTrue();
    }

    @Test
    void appliesDefaults() {
        Inventory inventory = loader.parse(MINIMAL, "test");

        assertThat(inventory.alerts().routing()).isEqualTo(Inventory.Alerts.DEFAULT_ROUTING);
        assertThat(inventory.alerts().schedules().daily()).isEqualTo("30 7 * * *");
        assertThat(inventory.alerts().channels().get(0).subjectPrefix()).isEqualTo("[homeguard]");
        assertThat(inventory.alerts().channels().get(0).smtp().starttls()).isTrue();
        assertThat(inventory.websites()).isEmpty();
    }

    @Test
    void wrongTypeNamesPathAndExpectedType() {
        String yaml = MINIMAL.replace("port: 587", "port: \"five-eight-seven\"");

        assertThatThrownBy(() -> loader.parse(yaml, "test"))
                .isInstanceOf(InventoryException.class)
                .hasMessageContaining("alerts.channels[0]")
                .hasMessageContaining("integer");
    }

    @Test
    void missingRequiredSectionIsReported() {
        String yaml = MINIMAL.replace("owner: { timezone: Europe/Berlin }\n", "");

        assertThatThrownBy(() -> loader.parse(yaml, "test"))
                .isInstanceOf(InventoryException.class)
                .hasMessageContaining("owner");
    }

    @Test
    void plainTextSecretIsRejectedWithoutEchoingIt() {
        String yaml = MINIMAL.replace("\"${SMTP_PASSWORD}\"", "hunter2-very-secret");

        assertThatThrownBy(() -> loader.parse(yaml, "test"))
                .isInstanceOf(InventoryException.class)
                .hasMessageContaining("alerts.channels[0].smtp.password: must be a secret reference")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("hunter2"));
    }

    @Test
    void plainTextSecretNestedAnywhereIsRejected() {
        String yaml = MINIMAL + """
                accounts:
                  github:
                    user: you
                    token: ghp_notareference
                """;

        assertThatThrownBy(() -> loader.parse(yaml, "test"))
                .hasMessageContaining("accounts.github.token: must be a secret reference")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("ghp_notareference"));
    }

    @Test
    void yamlSyntaxErrorReportsPositionOnly() {
        assertThatThrownBy(() -> loader.parse("version: 1\nowner: [unclosed\n  password: s3cr3t", "test"))
                .hasMessageContaining("YAML syntax error at line")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("s3cr3t"));
    }

    @Test
    void unknownSiteReferenceIsReported() {
        String yaml = MINIMAL + """
                nas:
                  - { name: nas, type: synology, site: nowhere }
                """;

        assertThatThrownBy(() -> loader.parse(yaml, "test")).hasMessageContaining("nas[0].site: unknown site 'nowhere'");
    }

    @Test
    void missingFileIsReportedClearly() {
        assertThatThrownBy(() -> loader.load(Path.of("does-not-exist.yaml")))
                .hasMessageContaining("does-not-exist.yaml")
                .hasMessageContaining("file not found");
    }
}
