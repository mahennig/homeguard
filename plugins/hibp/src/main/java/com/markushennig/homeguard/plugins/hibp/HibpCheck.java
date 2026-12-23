package com.markushennig.homeguard.plugins.hibp;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.diff.Normalizer;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** {@code acc.hibp}: breaches listed by Have I Been Pwned for the email addresses in the inventory. */
@Singleton
public class HibpCheck implements Check {

    /** Slightly less than a day, so that a daily schedule always gets fresh data. */
    static final Duration CACHE = Duration.ofHours(20);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String api;
    private JsonNode cached;
    private Instant cachedAt;

    public HibpCheck() {
        this("https://haveibeenpwned.com");
    }

    public HibpCheck(String api) {
        this.api = api;
    }

    @Override
    public String id() {
        return "acc.hibp";
    }

    @Override
    public String plugin() {
        return "hibp";
    }

    @Override
    public Area area() {
        return Area.ACCOUNT;
    }

    @Override
    public Kind kind() {
        return Kind.DETECT;
    }

    @Override
    public DiffMode diffMode() {
        return DiffMode.ADDITIONS_ONLY;
    }

    @Override
    public String defaultSchedule() {
        return "20 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.is(Inventory.Hibp.class);
    }

    /** One request every 7 s: enough for about 40 addresses. */
    @Override
    public Optional<Duration> timeout() {
        return Optional.of(Duration.ofMinutes(5));
    }

    @Override
    public synchronized CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        Instant now = ctx.clock().instant();
        if (cached == null || !now.isBefore(cachedAt.plus(CACHE))) {
            cached = fetch(asset.source(Inventory.Hibp.class), ctx);
            cachedAt = now;
        }
        return CheckOutcome.snapshot(cached);
    }

    private JsonNode fetch(Inventory.Hibp config, CheckContext ctx) throws IOException, InterruptedException {
        String key = ctx.secrets().resolve(config.apiKey());
        ArrayNode breaches = JsonNodeFactory.instance.arrayNode();
        for (String email : config.emails()) {
            HttpFetcher.Response response = ctx.http().send(HttpFetcher.Request.get(URI.create(
                    api + "/api/v3/breachedaccount/" + URLEncoder.encode(email, StandardCharsets.UTF_8).replace("+", "%20")
                            + "?truncateResponse=false")).header("hibp-api-key", key));
            if (response.status() == 404) {
                continue; // in no breach
            }
            if (!response.ok()) {
                throw new IOException("Have I Been Pwned answered HTTP " + response.status()
                        + (response.status() == 401 ? " (API key invalid or expired)" : ""));
            }
            for (JsonNode breach : JSON.readTree(response.body())) {
                // not named "date": the normalizer removes such fields
                ObjectNode entry = JsonNodeFactory.instance.objectNode()
                        .put("email", email)
                        .put("breach", breach.path("Name").asString())
                        .put("domain", breach.path("Domain").asString())
                        .put("breached_on", breach.path("BreachDate").asString())
                        .put("verified", breach.path("IsVerified").asBoolean(false));
                entry.set("data", breach.path("DataClasses").isArray() ? breach.path("DataClasses")
                        : JsonNodeFactory.instance.arrayNode());
                breaches.add(entry);
            }
        }
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.set("breaches", breaches);
        return Normalizer.normalize(root);
    }
}
