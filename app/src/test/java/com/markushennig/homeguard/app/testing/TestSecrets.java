package com.markushennig.homeguard.app.testing;

import com.markushennig.homeguard.core.secret.SecretResolver;
import io.quarkus.test.Mock;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import java.util.Map;

/** Fixed test secrets instead of environment variables. */
@Singleton
public class TestSecrets {

    public static final Map<String, String> VALUES = Map.of(
            "TEST_SMTP_PASSWORD", "test-password",
            // SHA-256 of "test-device-token"
            "TEST_AGENT_TOKEN_HASH", com.markushennig.homeguard.core.diff.Hashing.sha256("test-device-token"));

    @Produces
    @Mock
    @Singleton
    SecretResolver secretResolver() {
        return ref -> {
            String value = VALUES.get(ref.name());
            if (value == null) {
                throw new com.markushennig.homeguard.core.secret.SecretMissingException(ref);
            }
            return value;
        };
    }
}
