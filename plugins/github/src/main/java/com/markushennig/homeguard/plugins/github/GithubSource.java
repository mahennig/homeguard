package com.markushennig.homeguard.plugins.github;

import jakarta.inject.Singleton;

/** Base URL of the GitHub API; tests point it to a mock server. */
@Singleton
public class GithubSource {

    private final String api;

    public GithubSource() {
        this("https://api.github.com");
    }

    public GithubSource(String api) {
        this.api = api;
    }

    public String api() {
        return api;
    }
}
