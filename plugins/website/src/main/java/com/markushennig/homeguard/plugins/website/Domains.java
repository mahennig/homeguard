package com.markushennig.homeguard.plugins.website;

import com.google.common.net.InternetDomainName;
import java.util.Locale;

final class Domains {

    private Domains() {
    }

    /**
     * The registrable domain per the public suffix list, e.g. {@code www.example.co.uk} to {@code example.co.uk}.
     * Names under no known public suffix are returned unchanged.
     */
    static String registrable(String domain) {
        String d = domain.toLowerCase(Locale.ROOT);
        try {
            InternetDomainName name = InternetDomainName.from(d);
            return name.isUnderPublicSuffix() ? name.topPrivateDomain().toString() : d;
        } catch (IllegalArgumentException | IllegalStateException e) {
            return d;
        }
    }

    static String stripDot(String name) {
        String n = name.toLowerCase(Locale.ROOT).trim();
        return n.endsWith(".") ? n.substring(0, n.length() - 1) : n;
    }
}
