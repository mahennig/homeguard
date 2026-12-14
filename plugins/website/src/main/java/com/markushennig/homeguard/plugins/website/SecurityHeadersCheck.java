package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.http.HttpFetcher;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code web.headers}: HSTS, CSP, X-Content-Type-Options, Referrer-Policy, Permissions-Policy and X-Frame-Options (or
 * CSP {@code frame-ancestors}) on the first configured path. Missing HSTS is FAIL, anything else missing is WARN. The
 * fix hint depends on the hosting: CDN transform rule, {@code .htaccess} or server config.
 */
@Singleton
public class SecurityHeadersCheck extends WebsiteCheck {

    static final long MIN_HSTS_SECONDS = 15_552_000; // 180 days
    private static final Pattern MAX_AGE = Pattern.compile("max-age\\s*=\\s*\"?(\\d+)",Pattern.CASE_INSENSITIVE);

    private final Endpoints endpoints;

    @Inject
    public SecurityHeadersCheck(Endpoints endpoints) {
        this.endpoints = endpoints;
    }

    @Override
    public String id() {
        return "web.headers";
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "30 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.MEDIUM;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        String path = site.paths().get(0);
        HttpFetcher.Response response = ctx.http().get(endpoints.https(site.domain(), path));

        List<String> problems = new ArrayList<>();
        List<String> recommended = new ArrayList<>();
        boolean fail = false;

        Optional<String> hsts = response.header("Strict-Transport-Security");
        if (hsts.isEmpty()) {
            fail = true;
            problems.add("Strict-Transport-Security missing");
            recommended.add("Strict-Transport-Security: max-age=31536000; includeSubDomains");
        } else {
            Matcher m = MAX_AGE.matcher(hsts.get());
            long maxAge = m.find() ? Long.parseLong(m.group(1)) : 0;
            if (maxAge < MIN_HSTS_SECONDS) {
                problems.add("Strict-Transport-Security max-age " + maxAge + " is below 180 days");
                recommended.add("Strict-Transport-Security: max-age=31536000; includeSubDomains");
            }
        }
        Optional<String> csp = response.header("Content-Security-Policy");
        if (csp.isEmpty()) {
            problems.add("Content-Security-Policy missing"
                    + (response.header("Content-Security-Policy-Report-Only").isPresent() ? " (only Report-Only set)" : ""));
            recommended.add("Content-Security-Policy: default-src 'self'; object-src 'none'; base-uri 'self'; "
                    + "frame-ancestors 'self'");
        }
        if (!response.header("X-Content-Type-Options").map(v -> v.trim().equalsIgnoreCase("nosniff")).orElse(false)) {
            problems.add("X-Content-Type-Options: nosniff missing");
            recommended.add("X-Content-Type-Options: nosniff");
        }
        if (response.header("Referrer-Policy").isEmpty()) {
            problems.add("Referrer-Policy missing");
            recommended.add("Referrer-Policy: strict-origin-when-cross-origin");
        }
        if (response.header("Permissions-Policy").isEmpty()) {
            problems.add("Permissions-Policy missing");
            recommended.add("Permissions-Policy: camera=(), microphone=(), geolocation=()");
        }
        boolean frameAncestors = csp.map(v -> v.toLowerCase(Locale.ROOT).contains("frame-ancestors")).orElse(false);
        if (response.header("X-Frame-Options").isEmpty() && !frameAncestors) {
            problems.add("neither X-Frame-Options nor CSP frame-ancestors set");
            if (csp.isPresent()) {
                recommended.add("X-Frame-Options: SAMEORIGIN");
            }
        }

        if (problems.isEmpty()) {
            return CheckOutcome.pass("All security headers present on " + site.domain() + path);
        }
        String message = site.domain() + path + ": " + String.join(", ", problems);
        String hint = FixHints.headers(site, recommended);
        return fail ? CheckOutcome.fail(message, hint) : CheckOutcome.warn(message, hint);
    }
}
