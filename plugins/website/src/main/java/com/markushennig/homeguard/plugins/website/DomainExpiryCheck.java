package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** {@code domain.expiry}: the registration expires in less than {@code warn_days} (30, WARN) or {@code fail_days} (7). */
@Singleton
public class DomainExpiryCheck extends WebsiteCheck {

    private final RdapClient rdap;

    @Inject
    public DomainExpiryCheck(RdapClient rdap) {
        this.rdap = rdap;
    }

    @Override
    public String id() {
        return "domain.expiry";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "50 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        String domain = Domains.registrable(site.domain());
        RdapClient.Registration registration;
        try {
            registration = rdap.lookup(ctx.http(), domain);
        } catch (RdapClient.NotAvailableException e) {
            return CheckOutcome.posture(Status.UNKNOWN, e.getMessage(), "Check the expiry date at the registrar.");
        }
        if (registration.expiration().isEmpty()) {
            return CheckOutcome.posture(Status.UNKNOWN, "The registry publishes no expiry date for " + domain,
                    "Check the expiry date and auto-renewal at the registrar.");
        }
        Instant expires = registration.expiration().get();
        long days = Duration.between(ctx.clock().instant(), expires).toDays();
        String message = domain + " expires on " + DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC).format(expires)
                + " (in " + days + " days)";
        String hint = "Renew " + domain + (site.registrar() == null ? "" : " at " + site.registrar())
                + " and enable auto-renewal with a valid payment method.";
        if (days < ctx.settings().intParam("fail_days", 7)) {
            return CheckOutcome.fail(message, hint);
        }
        if (days < ctx.settings().intParam("warn_days", 30)) {
            return CheckOutcome.warn(message, hint);
        }
        return CheckOutcome.pass(message);
    }
}
