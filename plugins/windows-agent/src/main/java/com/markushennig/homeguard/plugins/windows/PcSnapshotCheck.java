package com.markushennig.homeguard.plugins.windows;

import com.markushennig.homeguard.core.agent.AgentReport;
import com.markushennig.homeguard.core.agent.AgentReports;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.diff.Normalizer;
import com.markushennig.homeguard.core.inventory.Inventory;
import java.util.List;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** Snapshots selected columns of one osquery result. */
abstract class PcSnapshotCheck extends PcCheck {

    /** A path segment that is a version, e.g. 4.18.2511.3-0 in the path of Microsoft Defender. */
    private static final Pattern VERSION_SEGMENT = Pattern.compile("(?<=[\\\\/])\\d+(\\.\\d+){2,}(-\\d+)?(?=[\\\\/])");

    private final String query;
    private final List<String> columns;
    private final DiffMode diffMode;

    PcSnapshotCheck(AgentReports reports, String id, Severity severity, DiffMode diffMode, String query,
            String... columns) {
        super(reports, id, Kind.DETECT, severity);
        this.diffMode = diffMode;
        this.query = query;
        this.columns = List.of(columns);
    }

    @Override
    public DiffMode diffMode() {
        return diffMode;
    }

    @Override
    CheckOutcome evaluate(Inventory.Pc pc, AgentReport report, CheckContext ctx) {
        ArrayNode rows = JsonNodeFactory.instance.arrayNode();
        for (JsonNode row : report.rows(query)) {
            ObjectNode entry = JsonNodeFactory.instance.objectNode();
            for (String column : columns) {
                entry.put(column, value(column, row.path(column).asString()));
            }
            rows.add(entry);
        }
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.set(query, rows);
        return CheckOutcome.snapshot(Normalizer.normalize(root));
    }

    /** Removes what changes without a meaning. */
    String value(String column, String value) {
        return VERSION_SEGMENT.matcher(value).replaceAll("<version>");
    }
}
