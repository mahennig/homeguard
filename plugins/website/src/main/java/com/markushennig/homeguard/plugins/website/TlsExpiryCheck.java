package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * {@code web.tls.expiry}: the certificate served on port 443 expires in less than {@code warn_days} (default 14,
 * WARN) or {@code fail_days} (default 3, FAIL) days.
 */
@Singleton
public class TlsExpiryCheck extends WebsiteCheck {

    private final Endpoints endpoints;
    private final TlsProbe probe;

    @Inject
    public TlsExpiryCheck(Endpoints endpoints, TlsProbe probe) {
        this.endpoints = endpoints;
        this.probe = probe;
    }

    @Override
    public String id() {
        return "web.tls.expiry";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "0 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        var inspection = probe.inspect(endpoints.host(site.domain()), endpoints.httpsPort(), site.domain());
        Instant notAfter = inspection.leaf().getNotAfter().toInstant();
        Instant now = ctx.clock().instant();
        long days = Duration.between(now, notAfter).toDays();
        int warnDays = ctx.settings().intParam("warn_days", 14);
        int failDays = ctx.settings().intParam("fail_days", 3);
        String date = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC).format(notAfter);

        if (!notAfter.isAfter(now)) {
            return CheckOutcome.fail("Certificate of " + site.domain() + " expired on " + date,
                    FixHints.certificateRenewal(site));
        }
        String message = "Certificate of " + site.domain() + " expires on " + date + " (in " + days + " days)";
        if (days < failDays) {
            return CheckOutcome.fail(message, FixHints.certificateRenewal(site));
        }
        if (days < warnDays) {
            return CheckOutcome.warn(message, FixHints.certificateRenewal(site));
        }
        return CheckOutcome.pass(message);
    }
}
