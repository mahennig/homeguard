package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Set;

/**
 * {@code web.tls.config}: the chain is valid against the JDK trust store, the hostname matches, and TLS 1.2 or newer
 * is negotiated. Limitation: the JVM refuses TLS 1.0/1.1 itself, so whether a server still accepts them is not probed.
 */
@Singleton
public class TlsConfigCheck extends WebsiteCheck {

    private static final Set<String> MODERN = Set.of("TLSv1.2", "TLSv1.3");

    private final Endpoints endpoints;
    private final TlsProbe probe;

    @Inject
    public TlsConfigCheck(Endpoints endpoints, TlsProbe probe) {
        this.endpoints = endpoints;
        this.probe = probe;
    }

    @Override
    public String id() {
        return "web.tls.config";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "10 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.MEDIUM;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        var result = probe.validate(endpoints.host(site.domain()), endpoints.httpsPort(), site.domain());
        if (!result.valid()) {
            return CheckOutcome.fail("TLS of " + site.domain() + " is not valid: " + result.error(),
                    "Serve the full certificate chain (leaf and intermediates) for " + site.domain()
                            + " from a public CA, with the domain in the subject alternative names. "
                            + FixHints.certificateRenewal(site));
        }
        if (!MODERN.contains(result.protocol())) {
            return CheckOutcome.fail(site.domain() + " negotiated " + result.protocol(),
                    "Allow only TLS 1.2 and 1.3 in the server or CDN settings.");
        }
        return CheckOutcome.pass("Valid chain, hostname matches, " + result.protocol());
    }
}
