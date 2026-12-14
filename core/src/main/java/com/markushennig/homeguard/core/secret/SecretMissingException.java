package com.markushennig.homeguard.core.secret;

/** Thrown when a referenced secret is not set. The message contains only the name. */
public class SecretMissingException extends RuntimeException {

    public SecretMissingException(SecretRef ref) {
        super("secret " + ref.name() + " is not set (environment variable or Docker secret)");
    }
}
