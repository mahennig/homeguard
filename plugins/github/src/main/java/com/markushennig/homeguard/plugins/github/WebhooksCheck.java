package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.diff.Hashing;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code gh.webhooks}: webhooks of every owned repository. Webhook URLs often contain a secret (Slack, Discord), so
 * only host and hash are kept.
 */
@Singleton
public class WebhooksCheck extends GithubDetectCheck {

    @Inject
    public WebhooksCheck(GithubSource source) {
        super(source, "webhooks");
    }

    @Override
    public String id() {
        return "gh.webhooks";
    }

    @Override
    public String defaultSchedule() {
        return "15 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.CRITICAL;
    }

    @Override
    Iterable<JsonNode> items(GithubApi api, GithubApi.Repo repo) throws Exception {
        return api.list("/repos/" + repo.fullName() + "/hooks", null);
    }

    @Override
    ObjectNode entry(Inventory.Github account, JsonNode hook) {
        String url = hook.path("config").path("url").asString();
        ObjectNode entry = object().put("id", hook.path("id").asLong())
                .put("host", Fingerprints.host(url))
                .put("url_sha256", Hashing.sha256(url))
                .put("active", hook.path("active").asBoolean())
                .put("insecure_ssl", "1".equals(hook.path("config").path("insecure_ssl").asString()));
        entry.set("events", hook.path("events"));
        return entry;
    }
}
