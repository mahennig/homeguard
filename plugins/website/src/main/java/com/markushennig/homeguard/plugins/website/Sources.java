package com.markushennig.homeguard.plugins.website;

import jakarta.inject.Singleton;

/** Base URLs of the public data sources. Tests point them to a mock server. */
@Singleton
public class Sources {

    private final String crtSh;
    private final String rdap;

    public Sources() {
        this("https://crt.sh", "https://rdap.org");
    }

    public Sources(String crtSh, String rdap) {
        this.crtSh = crtSh;
        this.rdap = rdap;
    }

    public String crtSh() {
        return crtSh;
    }

    public String rdap() {
        return rdap;
    }
}
