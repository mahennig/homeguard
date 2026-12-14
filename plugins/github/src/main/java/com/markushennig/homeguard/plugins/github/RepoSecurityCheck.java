package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * {@code gh.repo-security}: Dependabot alerts are on and, for public repositories, secret scanning and push
 * protection too (for private ones they need a paid plan). Archived repositories and forks are skipped.
 */
@Singleton
public class RepoSecurityCheck extends GithubCheck {

    @Inject
    public RepoSecurityCheck(GithubSource source) {
        super(source);
    }

    @Override
    public String id() {
        return "gh.repo-security";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "40 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.MEDIUM;
    }

    @Override
    CheckOutcome run(Inventory.Github account, GithubApi api) throws Exception {
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (GithubApi.Repo repo : api.ownedRepos()) {
            if (repo.archived() || repo.fork()) {
                continue;
            }
            checked++;
            List<String> missing = missing(api, repo);
            if (!missing.isEmpty()) {
                problems.add(repo.fullName() + " (" + String.join(", ", missing) + ")");
            }
        }
        if (problems.isEmpty()) {
            return CheckOutcome.pass("Security features enabled in " + checked + " repositories");
        }
        return CheckOutcome.warn("Security features off: " + String.join("; ", problems),
                "Repository settings > Advanced Security: enable the features listed.");
    }

    private static List<String> missing(GithubApi api, GithubApi.Repo repo) throws IOException, InterruptedException {
        List<String> missing = new ArrayList<>();
        String path = "/repos/" + repo.fullName();
        if (!repo.isPrivate()) {
            JsonNode features = api.json(path).path("security_and_analysis");
            if (!features.isObject()) {
                throw new IOException("GitHub does not show the security settings of " + repo.fullName()
                        + " (the token needs Administration: read)");
            }
            if (!enabled(features, "secret_scanning")) {
                missing.add("secret scanning");
            }
            if (!enabled(features, "secret_scanning_push_protection")) {
                missing.add("push protection");
            }
        }
        HttpFetcher.Response alerts = api.get(path + "/vulnerability-alerts");
        if (alerts.status() == 404) {
            missing.add("Dependabot alerts");
        } else if (!alerts.ok()) {
            throw GithubApi.failure(path + "/vulnerability-alerts", alerts.status());
        }
        return missing;
    }

    private static boolean enabled(JsonNode features, String name) {
        return "enabled".equals(features.path(name).path("status").asString());
    }
}
