package com.markushennig.homeguard.core.plan;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.inventory.Inventory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Derives the assets from the inventory. Keys are stable across restarts. */
public final class AssetCatalog {

    private AssetCatalog() {
    }

    public static List<Asset> from(Inventory inventory) {
        List<Asset> assets = new ArrayList<>();
        for (var site : inventory.sites()) {
            assets.add(new Asset("site:" + site.id(), Area.NETWORK, site.router().type(), site.id(), Map.of(), site));
        }
        for (var nas : inventory.nas()) {
            assets.add(new Asset("nas:" + nas.name(), Area.NAS, nas.type(), nas.name(), nas.checks(), nas));
        }
        for (var pc : inventory.pcs()) {
            assets.add(new Asset("pc:" + pc.name(), Area.PC, pc.os(), pc.name(), pc.checks(), pc));
        }
        for (var website : inventory.websites()) {
            if (website.enabled()) {
                assets.add(new Asset("website:" + website.domain(), Area.WEBSITE, "website", website.domain(),
                        website.checks(), website));
            }
        }
        inventory.accounts().githubAccount().ifPresent(github ->
                assets.add(new Asset("account:github", Area.ACCOUNT, "github", github.user(), Map.of(), github)));
        if (inventory.accounts().hibp() != null) {
            assets.add(new Asset("account:hibp", Area.ACCOUNT, "hibp", "Email addresses", Map.of(),
                    inventory.accounts().hibp()));
        }
        if (inventory.accounts().cloudflare() != null) {
            assets.add(new Asset("account:cloudflare", Area.ACCOUNT, "cloudflare", "Cloudflare", Map.of(),
                    inventory.accounts().cloudflare()));
        }
        if (inventory.vpn() != null) {
            var vpn = inventory.vpn();
            assets.add(new Asset("account:" + vpn.type(), Area.ACCOUNT, vpn.type(),
                    vpn.tailnet() == null ? vpn.type() : vpn.tailnet(), Map.of(), vpn));
        }
        return List.copyOf(assets);
    }
}
