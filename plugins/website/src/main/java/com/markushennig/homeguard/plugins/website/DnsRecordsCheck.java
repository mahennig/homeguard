package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.List;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code dns.records}: A, AAAA, CNAME, MX, NS, TXT and CAA of the domain, as the union of the answers of several
 * public resolvers ({@code resolvers}, default 1.1.1.1 and 9.9.9.9). TTLs are not part of the snapshot.
 */
@Singleton
public class DnsRecordsCheck extends WebsiteCheck {

    static final List<String> TYPES = List.of("A", "AAAA", "CNAME", "MX", "NS", "TXT", "CAA");

    private final DnsLookup dns;

    @Inject
    public DnsRecordsCheck(DnsLookup dns) {
        this.dns = dns;
    }

    @Override
    public String id() {
        return "dns.records";
    }

    @Override
    public Kind kind() {
        return Kind.DETECT;
    }

    @Override
    public String defaultSchedule() {
        return "5 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.CRITICAL;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        String domain = website(asset).domain();
        List<String> resolvers = ctx.settings().listParam("resolvers", DnsLookup.DEFAULT_RESOLVERS);
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        for (String type : TYPES) {
            List<String> values = dns.queryAll(domain, type, resolvers);
            if (!values.isEmpty()) {
                values.forEach(snapshot.putArray(type)::add);
            }
        }
        return CheckOutcome.snapshot(snapshot);
    }
}
