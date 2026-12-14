package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.List;

/** {@code dns.caa}: a CAA record with an {@code issue} tag restricts which certificate authorities may issue. */
@Singleton
public class CaaCheck extends WebsiteCheck {

    private final DnsLookup dns;

    @Inject
    public CaaCheck(DnsLookup dns) {
        this.dns = dns;
    }

    @Override
    public String id() {
        return "dns.caa";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "45 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.LOW;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        List<String> caa = dns.queryAll(site.domain(), "CAA",
                ctx.settings().listParam("resolvers", DnsLookup.DEFAULT_RESOLVERS));
        boolean restricts = caa.stream().anyMatch(r -> r.contains(" issue ") || r.contains(" issuewild "));
        if (restricts) {
            return CheckOutcome.pass(site.domain() + " restricts issuers: " + String.join(", ", caa));
        }
        String hint = FixHints.behindCloudflare(site)
                ? "Add CAA records for the CAs Cloudflare uses (letsencrypt.org, pki.goog, ssl.com, sectigo.com, "
                        + "digicert.com) plus your own, e.g. 0 issue \"letsencrypt.org\"."
                : "Add a CAA record for the CA you use, e.g. 0 issue \"letsencrypt.org\", and 0 iodef \"mailto:<you>\".";
        return CheckOutcome.warn(site.domain() + " has no CAA record; any CA may issue certificates", hint);
    }
}
