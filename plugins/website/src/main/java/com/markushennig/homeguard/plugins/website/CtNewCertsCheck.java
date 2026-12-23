package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.http.HttpFetcher;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code ct.new-certs}: unexpired certificates for the registrable domain and its subdomains in Certificate
 * Transparency logs (crt.sh). New certificates raise a finding; expired ones drop out silently. crt.sh is rate
 * limited (one request per 5 s) and often slow, so requests have a long timeout and are retried.
 */
@Singleton
public class CtNewCertsCheck extends WebsiteCheck {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Sources sources;

    @Inject
    public CtNewCertsCheck(Sources sources) {
        this.sources = sources;
    }

    @Override
    public String id() {
        return "ct.new-certs";
    }

    @Override
    public Kind kind() {
        return Kind.DETECT;
    }

    @Override
    public String defaultSchedule() {
        return "15 */6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    public DiffMode diffMode() {
        return DiffMode.ADDITIONS_ONLY;
    }

    /** Two queries of up to 90 s each, plus rate limit and one retry. */
    @Override
    public Optional<Duration> timeout() {
        return Optional.of(Duration.ofMinutes(5));
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        String domain = Domains.registrable(website(asset).domain());
        Map<String, ObjectNode> bySerial = new TreeMap<>();
        for (String query : new String[] {domain, "%." + domain}) {
            for (JsonNode entry : fetch(ctx.http(), query)) {
                String serial = entry.path("serial_number").asString().toLowerCase(Locale.ROOT);
                if (serial.isEmpty()) {
                    continue;
                }
                ObjectNode cert = bySerial.computeIfAbsent(serial, s -> {
                    ObjectNode node = JsonNodeFactory.instance.objectNode();
                    node.put("serial", s);
                    node.put("issuer", issuerName(entry.path("issuer_name").asString()));
                    node.put("notBefore", entry.path("not_before").asString());
                    node.putArray("names");
                    return node;
                });
                var names = new TreeSet<String>();
                cert.get("names").forEach(n -> names.add(n.asString()));
                Arrays.stream(entry.path("name_value").asString().split("\\s+"))
                        .map(n -> n.toLowerCase(Locale.ROOT).trim()).filter(n -> !n.isEmpty()).forEach(names::add);
                var array = cert.putArray("names");
                names.forEach(array::add);
            }
        }
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        var certs = snapshot.putArray("certificates");
        bySerial.values().forEach(certs::add);
        return CheckOutcome.snapshot(snapshot);
    }

    private JsonNode fetch(HttpFetcher http, String query) throws IOException, InterruptedException {
        URI uri = URI.create(sources.crtSh() + "/?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&output=json&exclude=expired&deduplicate=Y");
        HttpFetcher.Response response = http.send(HttpFetcher.Request.get(uri).withTimeout(Duration.ofSeconds(90)));
        if (!response.ok()) {
            throw new IOException("crt.sh answered HTTP " + response.status());
        }
        JsonNode root = JSON.readTree(response.body().isBlank() ? "[]" : response.body());
        if (!root.isArray()) {
            throw new IOException("crt.sh returned no JSON array");
        }
        return root;
    }

    /** The CN or O of the issuer DN, e.g. {@code R11} from {@code C=US, O=Let's Encrypt, CN=R11}. */
    static String issuerName(String dn) {
        String org = null;
        String cn = null;
        for (String part : dn.split(",\\s*")) {
            if (part.startsWith("CN=")) {
                cn = part.substring(3);
            } else if (part.startsWith("O=")) {
                org = part.substring(2).replace("\"", "");
            }
        }
        if (org != null && cn != null) {
            return org + " " + cn;
        }
        return cn != null ? cn : dn;
    }
}
