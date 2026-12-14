package com.markushennig.homeguard.plugins.tailscale;

import com.markushennig.homeguard.core.http.HttpFetcher;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Read-only Tailscale API client. The only POST is the OAuth token request; the short-lived access token is used for
 * one check run and never stored or logged.
 */
public class TailscaleApi {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpFetcher http;
    private final String base;
    private final String accessToken;

    private TailscaleApi(HttpFetcher http, String base, String accessToken) {
        this.http = http;
        this.base = base;
        this.accessToken = accessToken;
    }

    public static TailscaleApi connect(HttpFetcher http, String base, String clientId, String clientSecret)
            throws IOException, InterruptedException {
        String form = "client_id=" + encode(clientId) + "&client_secret=" + encode(clientSecret);
        HttpFetcher.Response response = http.send(HttpFetcher.Request.get(URI.create(base + "/api/v2/oauth/token"))
                .noRedirects().header("Content-Type", "application/x-www-form-urlencoded").withBody("POST", form));
        if (!response.ok()) {
            throw new IOException("Tailscale rejected the OAuth client (HTTP " + response.status() + ")");
        }
        String token = JSON.readTree(response.body()).path("access_token").asString();
        if (token.isEmpty()) {
            throw new IOException("Tailscale sent no access token");
        }
        return new TailscaleApi(http, base, token);
    }

    /** @param path below the tailnet, e.g. {@code /devices}; "-" is the tailnet of the OAuth client */
    public JsonNode tailnet(String path) throws IOException, InterruptedException {
        HttpFetcher.Response response = http.send(HttpFetcher.Request.get(URI.create(base + "/api/v2/tailnet/-" + path))
                .header("Accept", "application/json").header("Authorization", "Bearer " + accessToken));
        if (!response.ok()) {
            throw new IOException("Tailscale answered HTTP " + response.status() + " for " + path
                    + (response.status() == 403 ? " (is a read scope missing on the OAuth client?)" : ""));
        }
        return JSON.readTree(response.body());
    }

    public JsonNode devices() throws IOException, InterruptedException {
        JsonNode devices = tailnet("/devices").path("devices");
        if (!devices.isArray()) {
            throw new IOException("Tailscale sent an unexpected answer for /devices");
        }
        return devices;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
