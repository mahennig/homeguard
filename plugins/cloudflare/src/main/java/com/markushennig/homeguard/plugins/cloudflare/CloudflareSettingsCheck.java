package com.markushennig.homeguard.plugins.cloudflare;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** {@code cf.settings}: SSL mode, HTTPS redirect, HSTS and security headers of every zone. */
@Singleton
public class CloudflareSettingsCheck extends CloudflareCheck {

    static final long MIN_HSTS_SECONDS = 180L * 24 * 3600;
    private static final String HSTS_HEADER = "Strict-Transport-Security";

    @Inject
    public CloudflareSettingsCheck(CloudflareSource source) {
        super(source, "cf.settings", Kind.POSTURE, Severity.MEDIUM, "55 6 * * *");
    }

    @Override
    CheckOutcome run(Inventory.Cloudflare account, CloudflareApi api, CheckContext ctx) throws Exception {
        List<String> problems = new ArrayList<>();
        boolean unencrypted = false;
        for (String name : account.zones()) {
            String zone = "/zones/" + api.zone(name).id();

            String ssl = api.result(zone + "/settings/ssl").path("value").asString();
            if (!"strict".equals(ssl)) {
                problems.add(name + ": SSL mode is \"" + ssl + "\" instead of \"strict\"");
                unencrypted |= Set.of("off", "flexible").contains(ssl);
            }
            if (!"on".equals(api.result(zone + "/settings/always_use_https").path("value").asString())) {
                problems.add(name + ": Always Use HTTPS is off");
            }

            // 404: the zone has no rules of this kind yet
            JsonNode rules = api.find(zone + "/rulesets/phases/http_response_headers_transform/entrypoint")
                    .map(r -> r.path("rules")).orElse(null);
            boolean headerRule = false;
            boolean hstsRule = false;
            if (rules != null) {
                for (JsonNode rule : rules) {
                    if (rule.path("enabled").asBoolean(true)) {
                        headerRule = true;
                        hstsRule |= setsHsts(rule.path("action_parameters").path("headers"));
                    }
                }
            }
            if (!headerRule) {
                problems.add(name + ": no response header transform rule");
            }
            JsonNode hsts = api.result(zone + "/settings/security_header").path("value")
                    .path("strict_transport_security");
            boolean hstsSetting = hsts.path("enabled").asBoolean(false)
                    && hsts.path("max_age").asLong(0) >= MIN_HSTS_SECONDS;
            if (!hstsSetting && !hstsRule) {
                problems.add(name + ": HSTS is off or shorter than 180 days");
            }
        }
        if (problems.isEmpty()) {
            return CheckOutcome.pass("Cloudflare settings are fine for " + String.join(", ", account.zones()));
        }
        String message = String.join("; ", problems);
        String hint = "Cloudflare dashboard: SSL/TLS > Overview (Full strict), SSL/TLS > Edge Certificates (Always Use "
                + "HTTPS, HSTS), Rules > Transform Rules (response headers).";
        return unencrypted ? CheckOutcome.fail(message, hint) : CheckOutcome.warn(message, hint);
    }

    private static boolean setsHsts(JsonNode headers) {
        for (var header : headers.properties()) {
            if (HSTS_HEADER.equalsIgnoreCase(header.getKey())
                    && !"remove".equals(header.getValue().path("operation").asString())) {
                return true;
            }
        }
        return false;
    }
}
