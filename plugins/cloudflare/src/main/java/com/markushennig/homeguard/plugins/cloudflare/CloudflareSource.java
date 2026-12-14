package com.markushennig.homeguard.plugins.cloudflare;

import jakarta.inject.Singleton;

/** Base URL of the Cloudflare API; tests point it to a mock server. */
@Singleton
public class CloudflareSource {

    private final String api;

    public CloudflareSource() {
        this("https://api.cloudflare.com/client/v4");
    }

    public CloudflareSource(String api) {
        this.api = api;
    }

    public String api() {
        return api;
    }
}
