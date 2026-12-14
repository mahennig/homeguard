package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** {@code gh.deploy-keys}: deploy keys of every owned repository, by fingerprint. */
@Singleton
public class DeployKeysCheck extends GithubDetectCheck {

    @Inject
    public DeployKeysCheck(GithubSource source) {
        super(source, "deploy_keys");
    }

    @Override
    public String id() {
        return "gh.deploy-keys";
    }

    @Override
    public String defaultSchedule() {
        return "10 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.CRITICAL;
    }

    @Override
    Iterable<JsonNode> items(GithubApi api, GithubApi.Repo repo) throws Exception {
        return api.list("/repos/" + repo.fullName() + "/keys", null);
    }

    @Override
    ObjectNode entry(Inventory.Github account, JsonNode key) {
        return object().put("title", key.path("title").asString())
                .put("read_only", key.path("read_only").asBoolean())
                .put("fingerprint", Fingerprints.ssh(key.path("key").asString()));
    }
}
