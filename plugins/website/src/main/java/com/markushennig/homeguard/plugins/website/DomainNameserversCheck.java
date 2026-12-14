package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.TreeSet;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code domain.nameservers}: delegated nameservers from RDAP (the registry's view) and NS records from DNS. A change
 * in either can indicate domain hijacking. Without RDAP for the TLD only the DNS view is used.
 */
@Singleton
public class DomainNameserversCheck extends WebsiteCheck {

    private final RdapClient rdap;
    private final DnsLookup dns;

    @Inject
    public DomainNameserversCheck(RdapClient rdap, DnsLookup dns) {
        this.rdap = rdap;
        this.dns = dns;
    }

    @Override
    public String id() {
        return "domain.nameservers";
    }

    @Override
    public Kind kind() {
        return Kind.DETECT;
    }

    @Override
    public String defaultSchedule() {
        return "25 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.CRITICAL;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        String domain = Domains.registrable(website(asset).domain());
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        try {
            rdap.lookup(ctx.http(), domain).nameservers().forEach(snapshot.putArray("registry")::add);
        } catch (RdapClient.NotAvailableException e) {
            ctx.log().debugf("%s: %s", id(), e.getMessage());
        }
        var ns = new TreeSet<String>();
        dns.queryAll(domain, "NS", ctx.settings().listParam("resolvers", DnsLookup.DEFAULT_RESOLVERS))
                .forEach(n -> ns.add(Domains.stripDot(n)));
        ns.forEach(snapshot.putArray("dns")::add);
        return CheckOutcome.snapshot(snapshot);
    }
}
