package com.markushennig.homeguard.plugins.cloudflare;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.diff.Normalizer;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** {@code cf.dns}: the zone's records as configured, including origins hidden behind the proxy. */
@Singleton
public class CloudflareDnsCheck extends CloudflareCheck {

    @Inject
    public CloudflareDnsCheck(CloudflareSource source) {
        super(source, "cf.dns", Kind.DETECT, Severity.CRITICAL, "*/15 * * * *");
    }

    @Override
    CheckOutcome run(Inventory.Cloudflare account, CloudflareApi api, CheckContext ctx) throws Exception {
        ArrayNode records = JsonNodeFactory.instance.arrayNode();
        for (String name : account.zones()) {
            CloudflareApi.Zone zone = api.zone(name);
            for (JsonNode r : api.list("/zones/" + zone.id() + "/dns_records", 100)) {
                ObjectNode record = JsonNodeFactory.instance.objectNode()
                        .put("zone", name)
                        .put("type", r.path("type").asString())
                        .put("name", r.path("name").asString())
                        .put("content", r.path("content").asString())
                        .put("proxied", r.path("proxied").asBoolean(false))
                        .put("ttl", r.path("ttl").asInt(0));
                if (r.path("priority").isNumber()) {
                    record.put("priority", r.path("priority").asInt());
                }
                records.add(record);
            }
        }
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.set("records", records);
        return CheckOutcome.snapshot(Normalizer.normalize(root));
    }
}
