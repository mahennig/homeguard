package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** {@code gh.collaborators}: people other than the owner with access to an owned repository, and their role. */
@Singleton
public class CollaboratorsCheck extends GithubDetectCheck {

    @Inject
    public CollaboratorsCheck(GithubSource source) {
        super(source, "collaborators");
    }

    @Override
    public String id() {
        return "gh.collaborators";
    }

    @Override
    public String defaultSchedule() {
        return "20 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.CRITICAL;
    }

    @Override
    Iterable<JsonNode> items(GithubApi api, GithubApi.Repo repo) throws Exception {
        return api.list("/repos/" + repo.fullName() + "/collaborators", null);
    }

    @Override
    ObjectNode entry(Inventory.Github account, JsonNode person) {
        String login = person.path("login").asString();
        if (login.equalsIgnoreCase(account.user())) {
            return null;
        }
        return object().put("login", login).put("role", person.path("role_name").asString());
    }
}
