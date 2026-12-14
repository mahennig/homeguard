package com.markushennig.homeguard.plugins.tailscale;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import tools.jackson.databind.JsonNode;

/** Base of all checks on the tailnet ({@code vpn} with type {@code tailscale}). */
abstract class TailscaleCheck implements Check {

    private final TailscaleSource source;
    private final String id;
    private final Kind kind;
    private final Severity severity;
    private final String schedule;

    TailscaleCheck(TailscaleSource source, String id, Kind kind, Severity severity, String schedule) {
        this.source = source;
        this.id = id;
        this.kind = kind;
        this.severity = severity;
        this.schedule = schedule;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String plugin() {
        return "tailscale";
    }

    @Override
    public Area area() {
        return Area.ACCOUNT;
    }

    @Override
    public Kind kind() {
        return kind;
    }

    @Override
    public String defaultSchedule() {
        return schedule;
    }

    @Override
    public Severity defaultSeverity() {
        return severity;
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.is(Inventory.Vpn.class) && asset.source(Inventory.Vpn.class).isTailscale();
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        Inventory.Vpn vpn = asset.source(Inventory.Vpn.class);
        if (vpn.clientId() == null || vpn.clientSecret() == null) {
            throw new IllegalStateException("vpn.client_id and vpn.client_secret are not configured");
        }
        return run(vpn, TailscaleApi.connect(ctx.http(), source.api(), ctx.secrets().resolve(vpn.clientId()),
                ctx.secrets().resolve(vpn.clientSecret())), ctx);
    }

    abstract CheckOutcome run(Inventory.Vpn vpn, TailscaleApi api, CheckContext ctx) throws Exception;

    /** Machine name: the first label of {@code nas.example-tailnet.ts.net}. */
    static String name(JsonNode device) {
        String name = device.path("name").asString();
        return name.isEmpty() ? device.path("hostname").asString() : name.replaceFirst("\\..*", "");
    }
}
