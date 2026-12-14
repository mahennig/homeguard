package com.markushennig.homeguard.core.testing;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import java.util.function.BiFunction;

/** Configurable check for tests. */
public record StubCheck(String id, String plugin, Area area, Kind kind, Severity defaultSeverity,
        BiFunction<Asset, CheckContext, CheckOutcome> body) implements Check {

    public static StubCheck website(String id, Severity severity) {
        return new StubCheck(id, "website", Area.WEBSITE, Kind.POSTURE, severity, (a, c) -> CheckOutcome.pass("ok"));
    }

    @Override
    public String defaultSchedule() {
        return "0 * * * *";
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.area() == area;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) {
        return body.apply(asset, ctx);
    }
}
