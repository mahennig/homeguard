package com.markushennig.homeguard.plugins.website;

import jakarta.inject.Singleton;

/** Base URLs of the public data sources. Tests point them to a mock server. */
@Singleton
public class Sources {

    private final String crtSh;
    private final String rdap;
    private final String github;

    public Sources() {
        this("https://crt.sh", "https://rdap.org", "https://api.github.com");
    }

    public Sources(String crtSh, String rdap) {
        this(crtSh, rdap, "https://api.github.com");
    }

    public Sources(String crtSh, String rdap, String github) {
        this.crtSh = crtSh;
        this.rdap = rdap;
        this.github = github;
    }

    public String github() {
        return github;
    }

    public String crtSh() {
        return crtSh;
    }

    public String rdap() {
        return rdap;
    }
}
