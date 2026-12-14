package com.markushennig.homeguard.plugins.tailscale;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.diff.Normalizer;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** {@code ts.acl}: the tailnet policy file. Nothing in it is volatile, so no field is dropped. */
@Singleton
public class AclCheck extends TailscaleCheck {

    @Inject
    public AclCheck(TailscaleSource source) {
        super(source, "ts.acl", Kind.DETECT, Severity.HIGH, "30 * * * *");
    }

    @Override
    CheckOutcome run(Inventory.Vpn vpn, TailscaleApi api, CheckContext ctx) throws Exception {
        JsonNode policy = api.tailnet("/acl");
        if (!policy.isObject()) {
            throw new java.io.IOException("Tailscale sent an unexpected answer for /acl");
        }
        return CheckOutcome.snapshot(Normalizer.normalize(policy, Set.of()));
    }
}
