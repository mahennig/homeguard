package com.markushennig.homeguard.core.secret;

/** Resolves secret references at runtime. Implementations must never log the resolved value. */
public interface SecretResolver {

    /**
     * @return the secret value
     * @throws SecretMissingException if the secret is not set
     */
    String resolve(SecretRef ref);
}
