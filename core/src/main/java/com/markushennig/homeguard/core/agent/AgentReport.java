package com.markushennig.homeguard.core.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * The latest report of a PC agent.
 *
 * @param receivedAt when the hub received it (the PC's own clock is not trusted)
 * @param body       the report as sent: {@code results} and {@code errors} by query name, see agent/queries.json
 */
public record AgentReport(String device, Instant receivedAt, JsonNode body) {

    /**
     * Rows of one query. A query that failed or is missing is an error: treating it as "no rows" would look like a
     * change, or like a passed check.
     */
    public List<JsonNode> rows(String query) {
        JsonNode rows = body.path("results").path(query);
        if (!rows.isArray()) {
            throw new IllegalStateException("the last report of " + device + " has no result for query " + query
                    + (body.path("errors").has(query) ? " (it failed on the PC, see agent.log)" : ""));
        }
        List<JsonNode> list = new ArrayList<>();
        rows.forEach(list::add);
        return list;
    }
}
