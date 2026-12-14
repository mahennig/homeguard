package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;

/** {@code gh.ssh-keys}: SSH authentication and signing keys of the account, by fingerprint. The lists are public. */
@Singleton
public class SshKeysCheck extends GithubDetectCheck {

    @Inject
    public SshKeysCheck(GithubSource source) {
        super(source, "keys");
    }

    @Override
    public String id() {
        return "gh.ssh-keys";
    }

    @Override
    public String defaultSchedule() {
        return "5 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.CRITICAL;
    }

    @Override
    void collect(Inventory.Github account, GithubApi api, ArrayNode entries) throws Exception {
        for (JsonNode key : api.list("/users/" + account.user() + "/keys", null)) {
            entries.add(object().put("type", "authentication").put("fingerprint",
                    Fingerprints.ssh(key.path("key").asString())));
        }
        for (JsonNode key : api.list("/users/" + account.user() + "/ssh_signing_keys", null)) {
            entries.add(object().put("type", "signing").put("title", key.path("title").asString())
                    .put("fingerprint", Fingerprints.ssh(key.path("key").asString())));
        }
    }
}
