package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * {@code domain.lock}: transfers are blocked by the registrar ({@code clientTransferProhibited}) or by the registry
 * ({@code serverTransferProhibited}).
 */
@Singleton
public class DomainLockCheck extends WebsiteCheck {

    private final RdapClient rdap;

    @Inject
    public DomainLockCheck(RdapClient rdap) {
        this.rdap = rdap;
    }

    @Override
    public String id() {
        return "domain.lock";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "55 6 * * *";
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
            return CheckOutcome.posture(Status.UNKNOWN, e.getMessage(),
                    "Check the transfer lock (or AuthInfo protection) at the registrar.");
        }
        if (registration.status().contains("client transfer prohibited")) {
            return CheckOutcome.pass(domain + " is transfer locked");
        }
        if (registration.status().contains("server transfer prohibited")) {
            return CheckOutcome.pass(domain + " is transfer locked by the registry");
        }
        return CheckOutcome.fail(domain + " is not transfer locked (status: " + String.join(", ", registration.status()) + ")",
                "Enable the transfer lock (clientTransferProhibited) for " + domain
                        + (site.registrar() == null ? "" : " at " + site.registrar()) + ".");
    }
}
