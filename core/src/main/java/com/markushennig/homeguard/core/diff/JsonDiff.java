package com.markushennig.homeguard.core.diff;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Structured diff of two normalized snapshots. Objects are compared key by key; arrays are compared as sets, so a new
 * element is reported as ADDED rather than shifting every index.
 */
public final class JsonDiff {

    private JsonDiff() {
    }

    public static List<Change> diff(JsonNode before, JsonNode after) {
        List<Change> changes = new ArrayList<>();
        compare("", before, after, changes);
        return List.copyOf(changes);
    }

    private static void compare(String path, JsonNode before, JsonNode after, List<Change> out) {
        if (before.equals(after)) {
            return;
        }
        if (before.isObject() && after.isObject()) {
            Set<String> keys = new TreeSet<>();
            before.propertyNames().forEach(keys::add);
            after.propertyNames().forEach(keys::add);
            for (String key : keys) {
                String child = path.isEmpty() ? key : path + "." + key;
                JsonNode b = before.get(key);
                JsonNode a = after.get(key);
                if (b == null) {
                    out.add(new Change(Change.Op.ADDED, child, null, a));
                } else if (a == null) {
                    out.add(new Change(Change.Op.REMOVED, child, b, null));
                } else {
                    compare(child, b, a, out);
                }
            }
            return;
        }
        if (before.isArray() && after.isArray()) {
            Set<JsonNode> b = new LinkedHashSet<>();
            before.forEach(b::add);
            Set<JsonNode> a = new LinkedHashSet<>();
            after.forEach(a::add);
            String child = path + "[]";
            for (JsonNode element : a) {
                if (!b.contains(element)) {
                    out.add(new Change(Change.Op.ADDED, child, null, element));
                }
            }
            for (JsonNode element : b) {
                if (!a.contains(element)) {
                    out.add(new Change(Change.Op.REMOVED, child, element, null));
                }
            }
            return;
        }
        out.add(new Change(Change.Op.CHANGED, path.isEmpty() ? "<root>" : path, before, after));
    }

    /** JSON form for storing in {@code Finding.details}. */
    public static ArrayNode toJson(List<Change> changes) {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        for (Change c : changes) {
            ObjectNode node = array.addObject();
            node.put("op", c.op().name());
            node.put("path", c.path());
            if (c.before() != null) {
                node.set("before", c.before());
            }
            if (c.after() != null) {
                node.set("after", c.after());
            }
        }
        return array;
    }

    public static String summary(List<Change> changes) {
        long added = changes.stream().filter(c -> c.op() == Change.Op.ADDED).count();
        long removed = changes.stream().filter(c -> c.op() == Change.Op.REMOVED).count();
        long changed = changes.stream().filter(c -> c.op() == Change.Op.CHANGED).count();
        return added + " added, " + removed + " removed, " + changed + " changed";
    }
}
