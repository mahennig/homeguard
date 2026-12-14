package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.inventory.Inventory;

/** Base for all checks of the {@code website} plugin; they apply to every entry under {@code websites}. */
public abstract class WebsiteCheck implements Check {

    public static final String PLUGIN = "website";

    @Override
    public String plugin() {
        return PLUGIN;
    }

    @Override
    public Area area() {
        return Area.WEBSITE;
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.is(Inventory.Website.class);
    }

    protected static Inventory.Website website(Asset asset) {
        return asset.source(Inventory.Website.class);
    }
}
