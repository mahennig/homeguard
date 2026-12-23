package com.markushennig.homeguard.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.CheckSettings;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.plan.CheckPlan;
import com.markushennig.homeguard.core.testing.StubCheck;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.JsonNodeFactory;

class CheckEngineTest {

    private static final Asset ASSET = new Asset("website:example.test", Area.WEBSITE, "website", "example.test", Map.of(), null);
    private static final CheckSettings SETTINGS = new CheckSettings(true, Severity.HIGH, "0 * * * *", Map.of());

    private final CheckRunner runner = new CheckRunner(Duration.ofMillis(300), Clock.systemUTC());
    private final Map<String, RunResult> recorded = new LinkedHashMap<>();
    private final CheckEngine engine = new CheckEngine(runner, e -> TestContext.of(Clock.systemUTC()),
            (entry, result) -> recorded.put(entry.check().id(), result));

    @AfterEach
    void close() {
        runner.close();
    }

    private static CheckPlan.Entry entry(StubCheck check) {
        return new CheckPlan.Entry(check, ASSET, SETTINGS);
    }

    private static StubCheck posture(String id, java.util.function.Supplier<CheckOutcome> body) {
        return new StubCheck(id, "website", Area.WEBSITE, Kind.POSTURE, Severity.HIGH, (a, c) -> body.get());
    }

    @Test
    void brokenCheckIsRecordedAsErrorWhileOthersKeepRunning() {
        var plan = List.of(
                entry(posture("a.ok", () -> CheckOutcome.pass("fine"))),
                entry(posture("b.broken", () -> {
                    throw new IllegalStateException("boom");
                })),
                entry(posture("c.ok", () -> CheckOutcome.fail("bad", "fix it"))));

        plan.forEach(engine::execute);

        assertThat(recorded).containsOnlyKeys("a.ok", "b.broken", "c.ok");
        assertThat(recorded.get("a.ok").outcome()).isEqualTo(RunOutcome.OK);
        assertThat(recorded.get("b.broken").outcome()).isEqualTo(RunOutcome.ERROR);
        assertThat(recorded.get("b.broken").error()).isEqualTo("IllegalStateException: boom");
        assertThat(recorded.get("c.ok").outcome()).isEqualTo(RunOutcome.OK);
    }

    @Test
    void aCheckCanHaveALongerTimeoutThanTheEngine() {
        var slow = new Check() {
            @Override public String id() { return "slow.source"; }
            @Override public String plugin() { return "website"; }
            @Override public Area area() { return Area.WEBSITE; }
            @Override public Kind kind() { return Kind.POSTURE; }
            @Override public String defaultSchedule() { return "0 * * * *"; }
            @Override public Severity defaultSeverity() { return Severity.HIGH; }
            @Override public boolean appliesTo(Asset asset) { return true; }
            @Override public Optional<Duration> timeout() { return Optional.of(Duration.ofSeconds(30)); }
            @Override public CheckOutcome run(Asset asset, CheckContext ctx) throws InterruptedException {
                Thread.sleep(700);
                return CheckOutcome.pass("done");
            }
        };

        assertThat(engine.execute(new CheckPlan.Entry(slow, ASSET, SETTINGS)).outcome()).isEqualTo(RunOutcome.OK);
    }

    @Test
    void hangingCheckTimesOut() {
        RunResult result = engine.execute(entry(posture("slow", () -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return CheckOutcome.pass("late");
        })));

        assertThat(result.outcome()).isEqualTo(RunOutcome.ERROR);
        assertThat(result.error()).startsWith("timed out");
        assertThat(result.durationMs()).isLessThan(5_000);
    }

    @Test
    void resultOfWrongKindIsAnError() {
        RunResult result = engine.execute(entry(posture("wrong",
                () -> CheckOutcome.snapshot(JsonNodeFactory.instance.objectNode()))));

        assertThat(result.outcome()).isEqualTo(RunOutcome.ERROR);
        assertThat(result.error()).contains("POSTURE check returned Snapshot");
    }

    @Test
    void failingSinkDoesNotPropagate() {
        var failingEngine = new CheckEngine(runner, e -> TestContext.of(Clock.systemUTC()), (entry, result) -> {
            throw new IllegalStateException("db down");
        });

        RunResult result = failingEngine.execute(entry(posture("a.ok", () -> CheckOutcome.pass("fine"))));

        assertThat(result.outcome()).isEqualTo(RunOutcome.OK);
    }
}
