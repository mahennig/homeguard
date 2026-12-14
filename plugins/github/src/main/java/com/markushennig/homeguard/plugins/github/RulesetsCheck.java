package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * {@code gh.rulesets}: the default branch requires a pull request or a status check, through a ruleset or classic
 * branch protection. Archived repositories and forks are skipped, as are private repositories whose plan has no
 * branch protection.
 */
@Singleton
public class RulesetsCheck extends GithubCheck {

    @Inject
    public RulesetsCheck(GithubSource source) {
        super(source);
    }

    @Override
    public String id() {
        return "gh.rulesets";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "35 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.MEDIUM;
    }

    @Override
    CheckOutcome run(Inventory.Github account, GithubApi api) throws Exception {
        List<String> unprotected = new ArrayList<>();
        int checked = 0;
        int notAvailable = 0;
        for (GithubApi.Repo repo : api.ownedRepos()) {
            if (repo.archived() || repo.fork()) {
                continue;
            }
            Boolean isProtected = isProtected(api, repo);
            if (isProtected == null) {
                notAvailable++;
                continue;
            }
            checked++;
            if (!isProtected) {
                unprotected.add(repo.fullName());
            }
        }
        String skipped = notAvailable == 0 ? "" : "; " + notAvailable + " private without branch protection in the plan";
        if (unprotected.isEmpty()) {
            return CheckOutcome.pass("Default branch protected in " + checked + " repositories" + skipped);
        }
        return CheckOutcome.warn("Default branch not protected in " + String.join(", ", unprotected) + skipped,
                "Repository settings > Rules > Rulesets: add a branch ruleset for the default branch that requires a "
                        + "pull request or status checks.");
    }

    /** @return null if the plan offers no branch protection for this repository */
    private static Boolean isProtected(GithubApi api, GithubApi.Repo repo) throws IOException, InterruptedException {
        String branch = URLEncoder.encode(repo.defaultBranch(), StandardCharsets.UTF_8).replace("+", "%20");
        String rulesPath = "/repos/" + repo.fullName() + "/rules/branches/" + branch;
        HttpFetcher.Response rules = api.get(rulesPath + "?per_page=100");
        if (planLacksFeature(repo, rules)) {
            return null;
        }
        if (!rules.ok()) {
            throw GithubApi.failure(rulesPath, rules.status());
        }
        for (JsonNode rule : GithubApi.parse(rules)) {
            String type = rule.path("type").asString();
            if ("pull_request".equals(type) || "required_status_checks".equals(type)) {
                return true;
            }
        }
        String protectionPath = "/repos/" + repo.fullName() + "/branches/" + branch + "/protection";
        HttpFetcher.Response classic = api.get(protectionPath);
        if (classic.status() == 404) {
            return false; // "Branch not protected"
        }
        if (planLacksFeature(repo, classic)) {
            return null;
        }
        if (!classic.ok()) {
            throw GithubApi.failure(protectionPath, classic.status());
        }
        JsonNode protection = GithubApi.parse(classic);
        return protection.has("required_pull_request_reviews") || protection.has("required_status_checks");
    }

    private static boolean planLacksFeature(GithubApi.Repo repo, HttpFetcher.Response response) {
        return repo.isPrivate() && response.status() == 403 && response.body().contains("Upgrade to");
    }
}
