package com.markushennig.homeguard.plugins.cloudflare;

import com.markushennig.homeguard.core.http.HttpFetcher;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Read-only Cloudflare API client (GET requests only). Lists are returned completely or not at all. */
public class CloudflareApi {

    private static final int MAX_PAGES = 100;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Zone(String id, String name, String accountId) {
    }

    private final HttpFetcher http;
    private final String base;
    private final String token;

    public CloudflareApi(HttpFetcher http, String base, String token) {
        this.http = http;
        this.base = base;
        this.token = token;
    }

    /** @return the {@code result}, or empty on 404 */
    public Optional<JsonNode> find(String path) throws IOException, InterruptedException {
        HttpFetcher.Response response = send(path);
        return response.status() == 404 ? Optional.empty() : Optional.of(body(path, response).path("result"));
    }

    public JsonNode result(String path) throws IOException, InterruptedException {
        return body(path, send(path)).path("result");
    }

    /** All pages of a list; the last page is the first one with fewer than {@code pageSize} entries. */
    public List<JsonNode> list(String path, int pageSize) throws IOException, InterruptedException {
        List<JsonNode> all = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonNode result = result(path + (path.contains("?") ? "&" : "?") + "per_page=" + pageSize + "&page=" + page);
            if (!result.isArray()) {
                throw new IOException("Cloudflare sent an unexpected answer for " + strip(path));
            }
            result.forEach(all::add);
            if (result.size() < pageSize) {
                return all;
            }
        }
        throw new IOException("Cloudflare list " + strip(path) + " has more than " + MAX_PAGES + " pages");
    }

    public Zone zone(String name) throws IOException, InterruptedException {
        for (JsonNode zone : result("/zones?name=" + name)) {
            if (name.equals(zone.path("name").asString())) {
                return new Zone(zone.path("id").asString(), name, zone.path("account").path("id").asString());
            }
        }
        throw new IOException("Cloudflare zone " + name + " not found (does the token cover it?)");
    }

    private HttpFetcher.Response send(String path) throws IOException, InterruptedException {
        return http.send(HttpFetcher.Request.get(URI.create(base + path)).header("Accept", "application/json")
                .header("Authorization", "Bearer " + token));
    }

    private static JsonNode body(String path, HttpFetcher.Response response) throws IOException {
        if (!response.ok()) {
            throw new IOException("Cloudflare answered HTTP " + response.status() + " for " + strip(path)
                    + (response.status() == 403 ? " (is a read permission missing on the token?)" : ""));
        }
        JsonNode root = JSON.readTree(response.body());
        if (!root.path("success").asBoolean(false)) {
            throw new IOException("Cloudflare reported an error for " + strip(path));
        }
        return root;
    }

    private static String strip(String path) {
        return path.replaceFirst("\\?.*", "");
    }
}
