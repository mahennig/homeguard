package com.markushennig.homeguard.plugins.tailscale;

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

/** {@code ts.devices}: devices in the tailnet, without addresses, client versions and "last seen". */
@Singleton
public class DevicesCheck extends TailscaleCheck {

    @Inject
    public DevicesCheck(TailscaleSource source) {
        super(source, "ts.devices", Kind.DETECT, Severity.CRITICAL, "*/15 * * * *");
    }

    @Override
    CheckOutcome run(Inventory.Vpn vpn, TailscaleApi api, CheckContext ctx) throws Exception {
        ArrayNode devices = JsonNodeFactory.instance.arrayNode();
        for (JsonNode device : api.devices()) {
            String name = name(device);
            ObjectNode entry = JsonNodeFactory.instance.objectNode()
                    .put("id", device.path("nodeId").asString())
                    .put("name", name)
                    .put("user", device.path("user").asString())
                    .put("os", device.path("os").asString())
                    .put("authorized", device.path("authorized").asBoolean(false))
                    .put("external", device.path("isExternal").asBoolean(false))
                    .put("expected", vpn.expectedDevices().contains(name));
            entry.set("tags", device.path("tags").isArray() ? device.path("tags") : JsonNodeFactory.instance.arrayNode());
            devices.add(entry);
        }
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.set("devices", devices);
        return CheckOutcome.snapshot(Normalizer.normalize(root));
    }
}
