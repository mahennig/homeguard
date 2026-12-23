package com.markushennig.homeguard.app.engine;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.enterprise.context.ApplicationScoped;

/** Check beans that only exist in tests; they apply to the test inventory's site. */
public final class TestChecks {

    private TestChecks() {
    }

    abstract static class SiteCheck implements Check {
        @Override
        public String plugin() {
            return "website";
        }

        @Override
        public Area area() {
            return Area.NETWORK;
        }

        @Override
        public Kind kind() {
            return Kind.POSTURE;
        }

        @Override
        public String defaultSchedule() {
            return "0 0 1 1 *";
        }

        @Override
        public Severity defaultSeverity() {
            return Severity.HIGH;
        }

        @Override
        public boolean appliesTo(Asset asset) {
            return asset.area() == Area.NETWORK;
        }
    }

    @ApplicationScoped
    public static class Passing extends SiteCheck {
        @Override
        public String id() {
            return "test.passing";
        }

        @Override
        public CheckOutcome run(Asset asset, CheckContext ctx) {
            return CheckOutcome.pass("all good");
        }
    }

    /** DETECT check whose snapshot the test controls. */
    @ApplicationScoped
    public static class Detecting extends SiteCheck {
        public static volatile String content = "{\"devices\":[\"aa:bb\"]}";
        private static final tools.jackson.databind.json.JsonMapper JSON =
                tools.jackson.databind.json.JsonMapper.builder().build();

        @Override
        public String id() {
            return "test.detecting";
        }

        @Override
        public Kind kind() {
            return Kind.DETECT;
        }

        @Override
        public Severity defaultSeverity() {
            return Severity.CRITICAL;
        }

        @Override
        public CheckOutcome run(Asset asset, CheckContext ctx) {
            return CheckOutcome.snapshot(JSON.readTree(content));
        }
    }

    /** Second DETECT check, so that the dashboard test does not disturb the lifecycle test. */
    @ApplicationScoped
    public static class Changing extends SiteCheck {
        public static volatile String device = "aa:bb";

        @Override
        public String id() {
            return "test.changing";
        }

        @Override
        public Kind kind() {
            return Kind.DETECT;
        }

        @Override
        public CheckOutcome run(Asset asset, CheckContext ctx) {
            return CheckOutcome.snapshot(tools.jackson.databind.node.JsonNodeFactory.instance.objectNode()
                    .put("device", device));
        }
    }

    @ApplicationScoped
    public static class Broken extends SiteCheck {
        @Override
        public String id() {
            return "test.broken";
        }

        @Override
        public CheckOutcome run(Asset asset, CheckContext ctx) {
            throw new IllegalStateException("deliberately broken");
        }
    }
}
