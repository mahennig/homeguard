package com.markushennig.homeguard.app.alert;

import com.markushennig.homeguard.app.persistence.FindingEntity;
import io.quarkus.qute.TemplateData;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Template views; times are formatted in the owner's time zone. */
public final class Views {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_CHANGES = 50;

    private Views() {
    }

    @TemplateData
    public record FindingView(long id, String severity, String title, String checkId, String asset, String area,
            String firstSeen, String lastSeen, String fixHint, List<String> changes, String correlation) {
    }

    @TemplateData
    public record AreaGroup(String area, List<FindingView> findings) {
    }

    @TemplateData
    public record FailedCheck(String checkId, String asset, long count, String lastError, String lastRun) {
    }

    public static String time(Instant instant, ZoneId zone) {
        return instant == null ? "" : FORMAT.withZone(zone).format(instant);
    }

    /** Requires the finding's asset to be loaded. */
    public static FindingView of(FindingEntity f, ZoneId zone) {
        JsonNode details = JSON.readTree(f.details);
        List<String> changes = new ArrayList<>();
        JsonNode diff = details.get("diff");
        if (diff != null && diff.isArray()) {
            for (JsonNode c : diff) {
                if (changes.size() == MAX_CHANGES) {
                    changes.add("… " + (diff.size() - MAX_CHANGES) + " more");
                    break;
                }
                changes.add(describe(c));
            }
        }
        JsonNode correlation = details.get("correlation");
        return new FindingView(f.id, f.severity.name(), f.title, f.checkId, f.asset.name, f.asset.area.name(),
                time(f.firstSeen, zone), time(f.lastSeen, zone), f.fixHint, changes,
                correlation == null ? null : correlation.asString());
    }

    private static String describe(JsonNode change) {
        String op = change.path("op").asString();
        String path = change.path("path").asString();
        return switch (op) {
            case "ADDED" -> "+ " + path + ": " + JSON.writeValueAsString(change.get("after"));
            case "REMOVED" -> "- " + path + ": " + JSON.writeValueAsString(change.get("before"));
            default -> "~ " + path + ": " + JSON.writeValueAsString(change.get("before")) + " -> "
                    + JSON.writeValueAsString(change.get("after"));
        };
    }
}
