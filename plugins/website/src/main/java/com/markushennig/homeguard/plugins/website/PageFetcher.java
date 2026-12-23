package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.http.HttpFetcher;
import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/** Fetches a page over HTTPS and parses it; also decides what counts as first party. */
final class PageFetcher {

    record Page(String path, URI uri, int status, String body, Document document) {
    }

    private PageFetcher() {
    }

    /**
     * Fetches a page for a snapshot. A temporary failure is an {@link IOException}, so the run is recorded as ERROR and
     * neither raises a finding nor changes the baseline; {@code web.uptime} reports the outage.
     */
    static Page fetch(HttpFetcher http, Endpoints endpoints, String domain, String path)
            throws IOException, InterruptedException {
        URI uri = endpoints.https(domain, path);
        HttpFetcher.Response response = http.get(uri);
        requireNoTemporaryFailure(response);
        String body = response.body() == null ? "" : response.body();
        Document document = Jsoup.parse(body, response.uri().toString());
        return new Page(path, response.uri(), response.status(), body, document);
    }

    /** Server errors, rate limits and bot challenges say nothing about the content of the site. */
    static void requireNoTemporaryFailure(HttpFetcher.Response response) throws IOException {
        if (response.status() >= 500 || response.status() == 429 || response.status() == 408
                || response.header("cf-mitigated").isPresent()) {
            throw new IOException(response.uri().getHost() + response.uri().getPath() + " answered HTTP "
                    + response.status() + ", no snapshot taken");
        }
    }

    /** The site's own host, its subdomains, and (in tests) the endpoint override count as first party. */
    static boolean isFirstParty(String host, String domain, Endpoints endpoints) {
        if (host == null || host.isEmpty()) {
            return true;
        }
        String h = host.toLowerCase(Locale.ROOT);
        String d = domain.toLowerCase(Locale.ROOT);
        String apex = d.startsWith("www.") ? d.substring(4) : d;
        return h.equals(apex) || h.endsWith("." + apex) || h.equals(endpoints.host(domain).toLowerCase(Locale.ROOT));
    }

    static String host(String absoluteUrl) {
        try {
            URI uri = URI.create(absoluteUrl.trim());
            return uri.getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
