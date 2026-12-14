package com.markushennig.homeguard.core.check;

import com.markushennig.homeguard.core.inventory.CheckOverride;
import java.util.Map;
import java.util.Objects;

/**
 * Something a check runs against, derived from the inventory.
 *
 * @param key       stable unique key, e.g. {@code website:example.com}
 * @param area      area the asset belongs to
 * @param type      asset type, e.g. {@code website}, {@code fritzbox}, {@code synology}
 * @param name      human readable name
 * @param overrides check overrides set on the asset itself
 * @param source    the inventory entry, e.g. an {@code Inventory.Website}
 */
public record Asset(String key, Area area, String type, String name, Map<String, CheckOverride> overrides, Object source) {

    public Asset {
        Objects.requireNonNull(key);
        overrides = overrides == null ? Map.of() : Map.copyOf(overrides);
    }

    public <T> T source(Class<T> type) {
        return type.cast(source);
    }

    public boolean is(Class<?> sourceType) {
        return sourceType.isInstance(source);
    }
}
