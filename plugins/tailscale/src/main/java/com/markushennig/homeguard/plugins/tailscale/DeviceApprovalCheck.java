package com.markushennig.homeguard.plugins.tailscale;

import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import tools.jackson.databind.JsonNode;

/** {@code ts.device-approval}: new devices need approval before they can join the tailnet. */
@Singleton
public class DeviceApprovalCheck extends TailscaleCheck {

    @Inject
    public DeviceApprovalCheck(TailscaleSource source) {
        super(source, "ts.device-approval", Kind.POSTURE, Severity.HIGH, "50 6 * * *");
    }

    @Override
    CheckOutcome run(Inventory.Vpn vpn, TailscaleApi api, CheckContext ctx) throws Exception {
        JsonNode approval = api.tailnet("/settings").path("devicesApprovalOn");
        if (!approval.isBoolean()) {
            throw new IOException("Tailscale does not show the device approval setting "
                    + "(the OAuth client needs feature_settings:read)");
        }
        return approval.asBoolean()
                ? CheckOutcome.pass("Device approval is enabled")
                : CheckOutcome.fail("New devices join the tailnet without approval",
                        "Tailscale admin console > Settings > Device management: enable device approval.");
    }
}
