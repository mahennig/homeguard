package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** {@code gh.actions-secrets}: names of the Actions secrets of every owned repository. GitHub never returns their values. */
@Singleton
public class ActionsSecretsCheck extends GithubDetectCheck {

    @Inject
    public ActionsSecretsCheck(GithubSource source) {
        super(source, "secrets");
    }

    @Override
    public String id() {
        return "gh.actions-secrets";
    }

    @Override
    public String defaultSchedule() {
        return "25 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    Iterable<JsonNode> items(GithubApi api, GithubApi.Repo repo) throws Exception {
        return api.list("/repos/" + repo.fullName() + "/actions/secrets", "secrets");
    }

    @Override
    ObjectNode entry(Inventory.Github account, JsonNode secret) {
        return object().put("name", secret.path("name").asString());
    }
}
