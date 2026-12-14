package com.markushennig.homeguard.core.diff;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NormalizerAndDiffTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode json(String text) {
        return Normalizer.normalize(JSON.readTree(text));
    }

    @Test
    void keyOrderArrayOrderAndVolatileFieldsDoNotChangeTheHash() {
        JsonNode a = json("{\"b\":[\"y\",\"x\"],\"a\":1,\"timestamp\":\"2026-01-01T00:00:00Z\"}");
        JsonNode b = json("{\"a\":1,\"b\":[\"x\",\"y\",\"x\"],\"timestamp\":\"2026-12-31T23:59:59Z\"}");

        assertThat(Normalizer.canonical(a)).isEqualTo("{\"a\":1,\"b\":[\"x\",\"y\"]}");
        assertThat(Hashing.hash(a)).isEqualTo(Hashing.hash(b)).hasSize(64);
    }

    @Test
    void diffReportsSetAdditionsRemovalsAndScalarChanges() {
        JsonNode before = json("{\"records\":{\"A\":[\"1.1.1.1\"],\"MX\":[\"mx1\"]},\"ttl\":300}");
        JsonNode after = json("{\"records\":{\"A\":[\"1.1.1.1\",\"6.6.6.6\"]},\"ttl\":60}");

        List<Change> changes = JsonDiff.diff(before, after);

        assertThat(changes).extracting(Change::describe).containsExactly(
                "+ records.A[]: \"6.6.6.6\"",
                "- records.MX: [\"mx1\"]",
                "~ ttl: 300 -> 60");
        assertThat(JsonDiff.summary(changes)).isEqualTo("1 added, 1 removed, 1 changed");
    }

    @Test
    void identicalSnapshotsHaveNoDiff() {
        assertThat(JsonDiff.diff(json("{\"a\":[1,2]}"), json("{\"a\":[2,1]}"))).isEmpty();
    }
}
