package com.markushennig.homeguard.core.plan;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckSettings;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.CheckOverride;
import com.markushennig.homeguard.core.inventory.Inventory;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes the effective settings of a check on an asset. Precedence, from highest to lowest (CONFIGURATION.md):
 * <ol>
 * <li>override on the asset (exact ID before wildcard)</li>
 * <li>global override with the exact ID</li>
 * <li>global override with a wildcard; a longer (more specific) wildcard wins</li>
 * <li>plugin default</li>
 * </ol>
 * A check of a plugin that is not listed under {@code plugins.enabled} is always disabled.
 */
public class CheckSettingsResolver {

    private final Inventory inventory;

    public CheckSettingsResolver(Inventory inventory) {
        this.inventory = inventory;
    }

    public CheckSettings resolve(Check check, Asset asset) {
        var merged = new Merged(true, check.defaultSeverity(), check.defaultSchedule(), new HashMap<>());
        apply(merged, inventory.checks(), check.id());
        apply(merged, asset.overrides(), check.id());
        boolean enabled = merged.enabled && inventory.pluginEnabled(check.plugin());
        return new CheckSettings(enabled, merged.severity, merged.schedule, merged.params);
    }

    /** Applies wildcards from least to most specific, then the exact ID. */
    private static void apply(Merged merged, Map<String, CheckOverride> overrides, String checkId) {
        List<Map.Entry<String, CheckOverride>> wildcards = overrides.entrySet().stream()
                .filter(e -> isWildcard(e.getKey()) && matches(e.getKey(), checkId))
                .sorted(Comparator.comparingInt(e -> e.getKey().length()))
                .toList();
        wildcards.forEach(e -> merged.apply(e.getValue()));
        CheckOverride exact = overrides.get(checkId);
        if (exact != null) {
            merged.apply(exact);
        }
    }

    static boolean isWildcard(String pattern) {
        return pattern.endsWith(".*");
    }

    static boolean matches(String wildcard, String checkId) {
        String prefix = wildcard.substring(0, wildcard.length() - 1); // keep the trailing dot
        return checkId.startsWith(prefix);
    }

    private static final class Merged {
        boolean enabled;
        Severity severity;
        String schedule;
        final Map<String, Object> params;

        Merged(boolean enabled, Severity severity, String schedule, Map<String, Object> params) {
            this.enabled = enabled;
            this.severity = severity;
            this.schedule = schedule;
            this.params = params;
        }

        void apply(CheckOverride o) {
            o.enabled().ifPresent(v -> enabled = v);
            o.severity().ifPresent(v -> severity = v);
            o.schedule().ifPresent(v -> schedule = v);
            params.putAll(o.params());
        }
    }
}
