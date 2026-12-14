package com.markushennig.homeguard.core.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EnvSecretResolverTest {

    @TempDir
    Path secrets;

    @Test
    void prefersEnvironmentVariable() {
        var resolver = new EnvSecretResolver(Map.of("SMTP_PASSWORD", "from-env"), secrets);
        assertThat(resolver.resolve(SecretRef.parse("${SMTP_PASSWORD}"))).isEqualTo("from-env");
    }

    @Test
    void fallsBackToDockerSecretFile() throws Exception {
        Files.writeString(secrets.resolve("SMTP_PASSWORD"), "from-file\n");
        var resolver = new EnvSecretResolver(Map.of(), secrets);
        assertThat(resolver.resolve(SecretRef.parse("${SMTP_PASSWORD}"))).isEqualTo("from-file");
    }

    @Test
    void missingSecretNamesOnlyTheReference() {
        var resolver = new EnvSecretResolver(Map.of(), secrets);
        assertThatThrownBy(() -> resolver.resolve(SecretRef.parse("${SMTP_PASSWORD}")))
                .isInstanceOf(SecretMissingException.class)
                .hasMessageContaining("SMTP_PASSWORD");
    }

    @Test
    void referenceToStringNeverContainsAValue() {
        assertThat(SecretRef.parse("${HIBP_API_KEY}").toString()).isEqualTo("${HIBP_API_KEY}");
        assertThatThrownBy(() -> SecretRef.parse("plain-secret"))
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("plain-secret"));
    }
}
