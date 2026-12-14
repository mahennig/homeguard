package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.http.HttpFetcher;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Read-only GitHub REST client (GET requests only). A list is returned completely or not at all: a partial answer
 * would look like a change in the snapshot.
 */
public class GithubApi {

    static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 50;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** A repository owned by the account. */
    public record Repo(String fullName, String defaultBranch, boolean isPrivate, boolean archived, boolean fork) {
    }

    private final HttpFetcher http;
    private final String base;
    private final String token;

    public GithubApi(HttpFetcher http, String base, String token) {
        this.http = http;
        this.base = base;
        this.token = token;
    }

    /** @param path path and query; the caller decides what a non-2xx status means */
    public HttpFetcher.Response get(String path) throws IOException, InterruptedException {
        return http.send(HttpFetcher.Request.get(URI.create(base + path))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("Authorization", "Bearer " + token));
    }

    public JsonNode json(String path) throws IOException, InterruptedException {
        HttpFetcher.Response response = get(path);
        if (!response.ok()) {
            throw failure(path, response.status());
        }
        return JSON.readTree(response.body());
    }

    static JsonNode parse(HttpFetcher.Response response) {
        return JSON.readTree(response.body());
    }

    static IOException failure(String path, int status) {
        String hint = status == 401 ? " (token invalid or expired)"
                : status == 403 || status == 404 ? " (is a read permission missing on the token?)" : "";
        return new IOException("GitHub answered HTTP " + status + " for " + path.replaceFirst("\\?.*", "") + hint);
    }

    /**
     * All pages of a list.
     *
     * @param field name of the array in the response, or null if the response itself is the array
     */
    public List<JsonNode> list(String path, String field) throws IOException, InterruptedException {
        List<JsonNode> all = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonNode root = json(path + (path.contains("?") ? "&" : "?") + "per_page=" + PAGE_SIZE + "&page=" + page);
            JsonNode items = field == null ? root : root.path(field);
            if (!items.isArray()) {
                throw new IOException("GitHub sent an unexpected answer for " + path.replaceFirst("\\?.*", ""));
            }
            items.forEach(all::add);
            if (items.size() < PAGE_SIZE) {
                return all;
            }
        }
        throw new IOException("GitHub list " + path.replaceFirst("\\?.*", "") + " has more than " + MAX_PAGES + " pages");
    }

    /** Repositories owned by the token's account, sorted by name. */
    public List<Repo> ownedRepos() throws IOException, InterruptedException {
        return list("/user/repos?affiliation=owner", null).stream()
                .map(r -> new Repo(r.path("full_name").asString(), r.path("default_branch").asString(),
                        r.path("private").asBoolean(), r.path("archived").asBoolean(), r.path("fork").asBoolean()))
                .sorted(Comparator.comparing(Repo::fullName))
                .toList();
    }
}
