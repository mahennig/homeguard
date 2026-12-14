package com.markushennig.homeguard.core.secret;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Resolves a secret from an environment variable, falling back to a Docker secret file
 * {@code <secretsDir>/<NAME>}. Trailing line breaks in secret files are removed.
 */
public class EnvSecretResolver implements SecretResolver {

    public static final Path DOCKER_SECRETS = Path.of("/run/secrets");

    private final Map<String, String> env;
    private final Path secretsDir;

    public EnvSecretResolver() {
        this(System.getenv(), DOCKER_SECRETS);
    }

    public EnvSecretResolver(Map<String, String> env, Path secretsDir) {
        this.env = Map.copyOf(env);
        this.secretsDir = secretsDir;
    }

    @Override
    public String resolve(SecretRef ref) {
        String value = env.get(ref.name());
        if (value != null && !value.isEmpty()) {
            return value;
        }
        Path file = secretsDir.resolve(ref.name());
        if (Files.isRegularFile(file)) {
            try {
                String content = Files.readString(file, StandardCharsets.UTF_8).strip();
                if (!content.isEmpty()) {
                    return content;
                }
            } catch (IOException e) {
                throw new UncheckedIOException("cannot read Docker secret " + ref.name(), e);
            }
        }
        throw new SecretMissingException(ref);
    }
}
