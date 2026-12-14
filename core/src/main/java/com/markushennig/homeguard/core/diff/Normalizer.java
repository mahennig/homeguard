package com.markushennig.homeguard.core.diff;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Normalizes snapshots so that diffs only show real changes (CLAUDE.md rule 7): object keys are sorted, arrays are
 * treated as sets and sorted by their canonical form, and volatile fields (timestamps and the like) are removed.
 */
public final class Normalizer {

    /** Field names removed at any depth. Checks should not produce them in the first place. */
    public static final Set<String> VOLATILE_FIELDS = Set.of(
            "timestamp", "fetchedAt", "fetched_at", "retrievedAt", "retrieved_at", "checkedAt", "checked_at", "date");

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private Normalizer() {
    }

    public static JsonNode normalize(JsonNode node) {
        return normalize(node, VOLATILE_FIELDS);
    }

    public static JsonNode normalize(JsonNode node, Set<String> volatileFields) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return NODES.nullNode();
        }
        if (node.isObject()) {
            var sorted = new TreeMap<String, JsonNode>();
            for (var field : node.properties()) {
                if (!volatileFields.contains(field.getKey())) {
                    sorted.put(field.getKey(), normalize(field.getValue(), volatileFields));
                }
            }
            ObjectNode out = NODES.objectNode();
            sorted.forEach(out::set);
            return out;
        }
        if (node.isArray()) {
            List<JsonNode> elements = new ArrayList<>();
            node.forEach(e -> elements.add(normalize(e, volatileFields)));
            elements.sort(Comparator.comparing(Normalizer::canonical));
            ArrayNode out = NODES.arrayNode();
            elements.stream().distinct().forEach(out::add);
            return out;
        }
        return node;
    }

    /** Compact JSON of an already normalized node; equal content gives an equal string. */
    public static String canonical(JsonNode normalized) {
        return MAPPER.writeValueAsString(normalized);
    }
}
