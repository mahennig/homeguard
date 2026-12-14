package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.diff.Normalizer;
import com.markushennig.homeguard.core.inventory.Inventory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Snapshots a list per owned repository as one flat list. A repository without entries does not show up, so creating
 * one raises no finding. Any failing request fails the whole check.
 */
abstract class GithubDetectCheck extends GithubCheck {

    private final String listName;

    GithubDetectCheck(GithubSource source, String listName) {
        super(source);
        this.listName = listName;
    }

    @Override
    public Kind kind() {
        return Kind.DETECT;
    }

    @Override
    CheckOutcome run(Inventory.Github account, GithubApi api) throws Exception {
        ArrayNode entries = JsonNodeFactory.instance.arrayNode();
        collect(account, api, entries);
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.set(listName, entries);
        return CheckOutcome.snapshot(Normalizer.normalize(root));
    }

    void collect(Inventory.Github account, GithubApi api, ArrayNode entries) throws Exception {
        for (GithubApi.Repo repo : api.ownedRepos()) {
            for (JsonNode item : items(api, repo)) {
                ObjectNode entry = entry(account, item);
                if (entry != null) {
                    entries.add(entry.put("repo", repo.fullName()));
                }
            }
        }
    }

    Iterable<JsonNode> items(GithubApi api, GithubApi.Repo repo) throws Exception {
        throw new UnsupportedOperationException();
    }

    /** @return the stable fields of an entry, or null to leave it out */
    ObjectNode entry(Inventory.Github account, JsonNode item) throws Exception {
        throw new UnsupportedOperationException();
    }

    static ObjectNode object() {
        return JsonNodeFactory.instance.objectNode();
    }
}
