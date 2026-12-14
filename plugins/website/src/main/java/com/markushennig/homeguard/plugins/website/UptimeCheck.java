package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.http.HttpFetcher;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;

/** {@code web.uptime}: {@code https://<domain>/} is reachable and answers 200 (after redirects). */
@Singleton
public class UptimeCheck extends WebsiteCheck {

    private final Endpoints endpoints;

    @Inject
    public UptimeCheck(Endpoints endpoints) {
        this.endpoints = endpoints;
    }

    @Override
    public String id() {
        return "web.uptime";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "*/15 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        String path = site.paths().get(0);
        HttpFetcher.Response response;
        try {
            response = ctx.http().get(endpoints.https(site.domain(), path));
        } catch (IOException e) {
            return CheckOutcome.fail(site.domain() + " is unreachable: " + e.getMessage(),
                    "Check DNS, the hosting status and the certificate of " + site.domain() + ".");
        }
        if (response.status() == 200) {
            return CheckOutcome.pass(site.domain() + path + " answers 200");
        }
        return CheckOutcome.fail(site.domain() + path + " answers HTTP " + response.status(),
                "Check the hosting status and the latest deploy of " + site.domain() + ".");
    }
}
