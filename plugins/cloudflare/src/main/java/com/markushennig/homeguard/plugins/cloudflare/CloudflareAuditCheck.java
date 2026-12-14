package com.markushennig.homeguard.plugins.cloudflare;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.diff.Normalizer;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code cf.audit}: audit log entries of the last 30 days by anyone but the owner. Only new entries raise a finding;
 * old ones leave the window silently.
 */
@Singleton
public class CloudflareAuditCheck extends CloudflareCheck {

    static final Duration WINDOW = Duration.ofDays(30);

    @Inject
    public CloudflareAuditCheck(CloudflareSource source) {
        super(source, "cf.audit", Kind.DETECT, Severity.CRITICAL, "35 * * * *");
    }

    @Override
    public DiffMode diffMode() {
        return DiffMode.ADDITIONS_ONLY;
    }

    @Override
    CheckOutcome run(Inventory.Cloudflare account, CloudflareApi api, CheckContext ctx) throws Exception {
        if (account.user() == null) {
            throw new IllegalStateException("accounts.cloudflare.user is not configured (your own Cloudflare login)");
        }
        Set<String> accountIds = new TreeSet<>();
        for (String name : account.zones()) {
            accountIds.add(api.zone(name).accountId());
        }
        String since = ctx.clock().instant().minus(WINDOW).truncatedTo(ChronoUnit.SECONDS).toString();
        ArrayNode entries = JsonNodeFactory.instance.arrayNode();
        for (String accountId : accountIds) {
            for (JsonNode e : api.list("/accounts/" + accountId + "/audit_logs?since=" + since, 1000)) {
                String actor = e.path("actor").path("email").asString();
                if (actor.equalsIgnoreCase(account.user())) {
                    continue;
                }
                entries.add(JsonNodeFactory.instance.objectNode()
                        .put("id", e.path("id").asString())
                        .put("when", e.path("when").asString())
                        .put("actor", actor.isEmpty() ? e.path("actor").path("type").asString() : actor)
                        .put("action", e.path("action").path("type").asString())
                        .put("resource", e.path("resource").path("type").asString()));
            }
        }
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.set("entries", entries);
        return CheckOutcome.snapshot(Normalizer.normalize(root));
    }
}
