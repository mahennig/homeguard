package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.inventory.Inventory;
import java.util.List;
import java.util.stream.Collectors;

/** Fix hints that depend on how the site is hosted (CDN transform rule vs. .htaccess etc.). */
final class FixHints {

    private FixHints() {
    }

    static boolean behindCloudflare(Inventory.Website site) {
        return "cloudflare".equals(site.proxy());
    }

    static String certificateRenewal(Inventory.Website site) {
        if (behindCloudflare(site)) {
            return "Cloudflare serves the edge certificate: check SSL/TLS > Edge Certificates for " + site.domain()
                    + ". If the origin certificate is the problem, renew it on the origin.";
        }
        return switch (site.hosting()) {
            case "github-pages" -> "GitHub Pages renews automatically: in the repository settings, Pages, remove and "
                    + "re-add the custom domain and check 'Enforce HTTPS'; make sure DNS still points to GitHub.";
            case "shared-hosting" -> "Renew the certificate in the hosting control panel (Let's Encrypt / AutoSSL) "
                    + "and check that auto-renewal is enabled.";
            default -> "Renew the certificate and check the ACME auto-renewal job (e.g. certbot timer, Caddy, Traefik).";
        };
    }

    static String httpsRedirect(Inventory.Website site) {
        if (behindCloudflare(site)) {
            return "Cloudflare: enable SSL/TLS > Edge Certificates > 'Always Use HTTPS'.";
        }
        return switch (site.hosting()) {
            case "github-pages" -> "GitHub Pages: enable 'Enforce HTTPS' in the repository settings under Pages.";
            case "shared-hosting" -> "Add to .htaccess: RewriteEngine On / RewriteCond %{HTTPS} off / "
                    + "RewriteRule ^ https://%{HTTP_HOST}%{REQUEST_URI} [L,R=301]";
            default -> "Redirect all HTTP requests with 301 to https:// in the web server configuration.";
        };
    }

    /** How to add missing response headers, given as {@code Name: value} lines. */
    static String headers(Inventory.Website site, List<String> headerLines) {
        String lines = String.join("; ", headerLines);
        if (behindCloudflare(site)) {
            return "Cloudflare: Rules > Transform Rules > Modify Response Header, add for " + site.domain() + ": "
                    + lines;
        }
        return switch (site.hosting()) {
            case "github-pages" -> "GitHub Pages cannot set response headers. Put a CDN in front (e.g. Cloudflare "
                    + "with a response header transform rule) and add: " + lines
                    + ". A CSP can partly be set with <meta http-equiv=\"Content-Security-Policy\">.";
            case "shared-hosting" -> "Add to .htaccess (mod_headers): " + headerLines.stream()
                    .map(l -> "Header always set " + l.replaceFirst(": ", " \"") + "\"")
                    .collect(Collectors.joining(" / "));
            default -> "Add these response headers in the web server or reverse proxy configuration: " + lines;
        };
    }
}
