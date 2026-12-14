package com.markushennig.homeguard.core.plan;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckSettings;
import com.markushennig.homeguard.core.inventory.Inventory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** All (check, asset) pairs that will be scheduled. Disabled checks are not part of the plan. */
public record CheckPlan(List<Entry> entries) {

    public record Entry(Check check, Asset asset, CheckSettings settings) {
        public String jobId() {
            return check.id() + "@" + asset.key();
        }
    }

    public static CheckPlan build(Inventory inventory, Collection<? extends Check> checks) {
        var resolver = new CheckSettingsResolver(inventory);
        List<Entry> entries = new ArrayList<>();
        for (Asset asset : AssetCatalog.from(inventory)) {
            for (Check check : checks) {
                if (!check.appliesTo(asset)) {
                    continue;
                }
                CheckSettings settings = resolver.resolve(check, asset);
                if (settings.enabled()) {
                    entries.add(new Entry(check, asset, settings));
                }
            }
        }
        entries.sort(Comparator.comparing(Entry::jobId));
        return new CheckPlan(List.copyOf(entries));
    }
}
