package com.markushennig.homeguard.plugins.tailscale;

import jakarta.inject.Singleton;

/** Base URL of the Tailscale API; tests point it to a mock server. */
@Singleton
public class TailscaleSource {

    private final String api;

    public TailscaleSource() {
        this("https://api.tailscale.com");
    }

    public TailscaleSource(String api) {
        this.api = api;
    }

    public String api() {
        return api;
    }
}
