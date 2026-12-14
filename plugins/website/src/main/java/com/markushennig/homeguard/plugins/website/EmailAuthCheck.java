package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * {@code dns.email-auth}: SPF present (exactly one, no {@code +all}), DMARC with {@code p=quarantine} or
 * {@code p=reject}. A domain whose SPF is {@code v=spf1 -all} sends no mail and needs DMARC {@code p=reject}.
 */
@Singleton
public class EmailAuthCheck extends WebsiteCheck {

    private final DnsLookup dns;

    @Inject
    public EmailAuthCheck(DnsLookup dns) {
        this.dns = dns;
    }

    @Override
    public String id() {
        return "dns.email-auth";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "40 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.MEDIUM;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        String domain = website(asset).domain();
        List<String> resolvers = ctx.settings().listParam("resolvers", DnsLookup.DEFAULT_RESOLVERS);
        List<String> spf = dns.queryAll(domain, "TXT", resolvers).stream()
                .filter(t -> t.toLowerCase(Locale.ROOT).startsWith("v=spf1")).toList();
        List<String> dmarc = dns.queryAll("_dmarc." + domain, "TXT", resolvers).stream()
                .filter(t -> t.toLowerCase(Locale.ROOT).startsWith("v=dmarc1")).toList();
        boolean hasMx = !dns.queryAll(domain, "MX", resolvers).isEmpty();

        List<String> fails = new ArrayList<>();
        List<String> warns = new ArrayList<>();
        List<String> hints = new ArrayList<>();
        boolean noMail = false;

        if (spf.isEmpty()) {
            fails.add("no SPF record");
            hints.add(hasMx ? "Publish an SPF record listing your mail senders, e.g. TXT \"v=spf1 include:<provider> -all\"."
                    : "The domain has no MX: publish TXT \"v=spf1 -all\" (sends no mail).");
        } else if (spf.size() > 1) {
            fails.add(spf.size() + " SPF records (only one is allowed)");
            hints.add("Merge the SPF records into one.");
        } else {
            String record = spf.get(0).toLowerCase(Locale.ROOT).trim();
            noMail = record.equals("v=spf1 -all");
            if (record.endsWith("+all")) {
                fails.add("SPF allows every sender (+all)");
                hints.add("End the SPF record with -all.");
            } else if (record.endsWith("?all")) {
                warns.add("SPF ends with ?all (neutral)");
                hints.add("End the SPF record with -all (or ~all while testing).");
            }
        }

        Optional<String> policy = dmarc.size() == 1 ? tag(dmarc.get(0), "p") : Optional.empty();
        if (dmarc.isEmpty()) {
            fails.add("no DMARC record");
            hints.add("Publish TXT at _dmarc." + domain + ": \"v=DMARC1; p=" + (noMail ? "reject" : "quarantine")
                    + "; rua=mailto:<report address>\".");
        } else if (dmarc.size() > 1) {
            fails.add(dmarc.size() + " DMARC records (only one is allowed)");
            hints.add("Keep exactly one TXT record at _dmarc." + domain + ".");
        } else if (policy.isEmpty() || policy.get().equals("none")) {
            warns.add("DMARC policy is " + policy.orElse("missing") + " (monitoring only)");
            hints.add("Set p=quarantine or p=reject in the DMARC record once reports look clean.");
        } else if (noMail && !policy.get().equals("reject")) {
            warns.add("domain sends no mail but DMARC policy is " + policy.get());
            hints.add("Set p=reject for a domain that sends no mail.");
        }

        String hint = String.join(" ", hints);
        if (!fails.isEmpty()) {
            fails.addAll(warns);
            return CheckOutcome.fail(domain + ": " + String.join(", ", fails), hint);
        }
        if (!warns.isEmpty()) {
            return CheckOutcome.warn(domain + ": " + String.join(", ", warns), hint);
        }
        return CheckOutcome.pass(domain + ": SPF and DMARC (p=" + policy.orElse("?") + ") in place"
                + (noMail ? ", domain marked as sending no mail" : ""));
    }

    static Optional<String> tag(String record, String name) {
        for (String part : record.split(";")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2 && kv[0].trim().equalsIgnoreCase(name)) {
                return Optional.of(kv[1].trim().toLowerCase(Locale.ROOT));
            }
        }
        return Optional.empty();
    }
}
