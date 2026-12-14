package com.markushennig.homeguard.plugins.github;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.inventory.Inventory;

/** Base of all checks on the GitHub account ({@code accounts.github}). */
abstract class GithubCheck implements Check {

    private final GithubSource source;

    GithubCheck(GithubSource source) {
        this.source = source;
    }

    @Override
    public String plugin() {
        return "github";
    }

    @Override
    public Area area() {
        return Area.ACCOUNT;
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.is(Inventory.Github.class);
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        Inventory.Github account = asset.source(Inventory.Github.class);
        return run(account, new GithubApi(ctx.http(), source.api(), ctx.secrets().resolve(account.token())));
    }

    abstract CheckOutcome run(Inventory.Github account, GithubApi api) throws Exception;
}
