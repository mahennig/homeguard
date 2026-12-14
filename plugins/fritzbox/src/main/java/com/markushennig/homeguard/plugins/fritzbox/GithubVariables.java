package com.markushennig.homeguard.plugins.fritzbox;

import com.markushennig.homeguard.core.http.HttpFetcher;
import java.io.IOException;
import java.net.URI;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * Reads and writes one Actions variable of one repository. This is the only write access in homeguard (ADR-1): the
 * token needs "Variables: write" on the private watchdog repo and nothing else.
 */
public class GithubVariables {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpFetcher http;
    private final String apiBase;
    private final String repo;
    private final String token;

    public GithubVariables(HttpFetcher http, String apiBase, String repo, String token) {
        this.http = http;
        this.apiBase = apiBase;
        this.repo = repo;
        this.token = token;
    }

    private HttpFetcher.Request request(String path) {
        return HttpFetcher.Request.get(URI.create(apiBase + "/repos/" + repo + "/actions/variables" + path))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("Authorization", "Bearer " + token);
    }

    public Optional<String> get(String name) throws IOException, InterruptedException {
        HttpFetcher.Response response = http.send(request("/" + name));
        if (response.status() == 404) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw new IOException("GitHub answered HTTP " + response.status() + " reading variable " + name);
        }
        return Optional.of(JSON.readTree(response.body()).path("value").asString());
    }

    /** Creates or updates the variable. */
    public void set(String name, String value, boolean exists) throws IOException, InterruptedException {
        var body = JsonNodeFactory.instance.objectNode().put("name", name).put("value", value);
        HttpFetcher.Response response = exists
                ? http.send(request("/" + name).withBody("PATCH", JSON.writeValueAsString(body))
                        .header("Content-Type", "application/json"))
                : http.send(request("").withBody("POST", JSON.writeValueAsString(body))
                        .header("Content-Type", "application/json"));
        if (!response.ok()) {
            throw new IOException("GitHub answered HTTP " + response.status() + " writing variable " + name);
        }
    }
}
