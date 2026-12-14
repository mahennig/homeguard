package com.markushennig.homeguard.plugins.cloudflare;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;

/** Base of all checks on the Cloudflare account ({@code accounts.cloudflare}). */
abstract class CloudflareCheck implements Check {

    private final CloudflareSource source;
    private final String id;
    private final Kind kind;
    private final Severity severity;
    private final String schedule;

    CloudflareCheck(CloudflareSource source, String id, Kind kind, Severity severity, String schedule) {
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
        return "cloudflare";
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
        return asset.is(Inventory.Cloudflare.class);
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        Inventory.Cloudflare account = asset.source(Inventory.Cloudflare.class);
        return run(account, new CloudflareApi(ctx.http(), source.api(), ctx.secrets().resolve(account.token())), ctx);
    }

    abstract CheckOutcome run(Inventory.Cloudflare account, CloudflareApi api, CheckContext ctx) throws Exception;
}
