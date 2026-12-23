package com.markushennig.homeguard.core.score;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.score.PostureScore.Item;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PostureScoreTest {

    @Test
    void weighsBySeverity() {
        assertThat(PostureScore.of(List.of(new Item(Severity.CRITICAL, Status.PASS), new Item(Severity.LOW, Status.FAIL))))
                .hasValue(88);
        assertThat(PostureScore.of(List.of(new Item(Severity.CRITICAL, Status.FAIL), new Item(Severity.LOW, Status.PASS))))
                .hasValue(11);
        assertThat(PostureScore.of(List.of(new Item(Severity.HIGH, Status.WARN)))).hasValue(50);
    }

    @Test
    void onlyAPerfectResultGives100() {
        var items = new ArrayList<Item>();
        for (int i = 0; i < 500; i++) {
            items.add(new Item(Severity.CRITICAL, Status.PASS));
        }
        assertThat(PostureScore.of(items)).hasValue(100);
        items.add(new Item(Severity.LOW, Status.WARN));
        assertThat(PostureScore.of(items)).hasValue(99);
    }

    @Test
    void unknownResultsDoNotCount() {
        assertThat(PostureScore.of(List.of())).isEmpty();
        assertThat(PostureScore.of(List.of(new Item(Severity.HIGH, Status.UNKNOWN)))).isEmpty();
        assertThat(PostureScore.of(List.of(new Item(Severity.HIGH, Status.UNKNOWN), new Item(Severity.LOW, Status.PASS))))
                .hasValue(100);
    }
}
