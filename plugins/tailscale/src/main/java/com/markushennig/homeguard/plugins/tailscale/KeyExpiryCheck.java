package com.markushennig.homeguard.plugins.tailscale;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** {@code ts.key-expiry}: node keys do not expire soon, and only servers have key expiry disabled. */
@Singleton
public class KeyExpiryCheck extends TailscaleCheck {

    @Inject
    public KeyExpiryCheck(TailscaleSource source) {
        super(source, "ts.key-expiry", Kind.POSTURE, Severity.MEDIUM, "45 6 * * *");
    }

    @Override
    CheckOutcome run(Inventory.Vpn vpn, TailscaleApi api, CheckContext ctx) throws Exception {
        Instant now = ctx.clock().instant();
        Duration warn = Duration.ofDays(ctx.settings().intParam("warn_days", 14));
        Set<String> servers = new HashSet<>(ctx.settings().listParam("servers", List.of()));
        ctx.inventory().nas().forEach(nas -> servers.add(nas.name()));

        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (JsonNode device : api.devices()) {
            if (device.path("isExternal").asBoolean(false)) {
                continue;
            }
            checked++;
            String name = name(device);
            if (device.path("keyExpiryDisabled").asBoolean(false)) {
                if (device.path("tags").isEmpty() && !servers.contains(name)) {
                    problems.add(name + ": key expiry is disabled");
                }
                continue;
            }
            String expires = device.path("expires").asString();
            if (expires.isEmpty()) {
                continue;
            }
            Duration left = Duration.between(now, Instant.parse(expires));
            if (left.isNegative()) {
                problems.add(name + ": key has expired");
            } else if (left.compareTo(warn) < 0) {
                problems.add(name + ": key expires on " + expires.substring(0, 10));
            }
        }
        problems.sort(null);
        return problems.isEmpty()
                ? CheckOutcome.pass("Node keys of " + checked + " devices are fine")
                : CheckOutcome.warn(String.join("; ", problems),
                        "Sign in again on devices whose key expires, remove devices you no longer use, and enable key "
                                + "expiry in the Tailscale admin console for everything that is not a server.");
    }
}
