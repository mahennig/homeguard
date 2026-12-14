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
import java.net.URI;
import java.util.Set;

/** {@code web.https-redirect}: {@code http://<domain>/} answers with a permanent or temporary redirect to HTTPS. */
@Singleton
public class HttpsRedirectCheck extends WebsiteCheck {

    private static final Set<Integer> REDIRECTS = Set.of(301, 302, 303, 307, 308);

    private final Endpoints endpoints;

    @Inject
    public HttpsRedirectCheck(Endpoints endpoints) {
        this.endpoints = endpoints;
    }

    @Override
    public String id() {
        return "web.https-redirect";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "20 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.MEDIUM;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        HttpFetcher.Response response;
        try {
            response = ctx.http().send(HttpFetcher.Request.get(endpoints.http(site.domain(), "/")).noRedirects());
        } catch (IOException e) {
            // nothing listening on port 80 is fine: nobody can be served over plain HTTP
            return CheckOutcome.pass("Port 80 of " + site.domain() + " does not answer (" + e.getClass().getSimpleName() + ")");
        }
        if (!REDIRECTS.contains(response.status())) {
            return CheckOutcome.fail("http://" + site.domain() + "/ answers with HTTP " + response.status()
                    + " instead of a redirect to HTTPS", FixHints.httpsRedirect(site));
        }
        String location = response.header("Location").orElse("");
        URI target = response.uri().resolve(location);
        if (endpoints.isHttpsOf(target, site.domain())) {
            return CheckOutcome.pass("HTTP redirects with " + response.status() + " to " + target);
        }
        if ("https".equalsIgnoreCase(target.getScheme())) {
            return CheckOutcome.warn("HTTP redirects to another host: " + target,
                    "Check that the redirect target is intended. " + FixHints.httpsRedirect(site));
        }
        return CheckOutcome.fail("HTTP redirects to " + target + ", not to HTTPS", FixHints.httpsRedirect(site));
    }
}
