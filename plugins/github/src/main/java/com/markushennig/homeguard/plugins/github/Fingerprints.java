package com.markushennig.homeguard.plugins.github;

import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** Identifies keys and URLs in snapshots without storing them. */
final class Fingerprints {

    private Fingerprints() {
    }

    /** Fingerprint as shown by GitHub and {@code ssh-keygen -l}: {@code SHA256:...} over the key blob. */
    static String ssh(String publicKey) {
        String[] parts = publicKey.trim().split("\\s+");
        if (parts.length < 2) {
            throw new IllegalArgumentException("not an SSH public key");
        }
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest(Base64.getDecoder().decode(parts[1])));
    }

    /** Host only; an unparsable URL must not end up in a message, as it may contain a secret. */
    static String host(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? "unknown" : host;
        } catch (IllegalArgumentException e) {
            return "unknown";
        }
    }

    private static byte[] digest(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
