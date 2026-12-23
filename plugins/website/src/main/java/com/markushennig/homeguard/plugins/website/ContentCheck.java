package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.diff.Hashing;
import com.markushennig.homeguard.core.http.HttpFetcher;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Set;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code web.content}: SHA-256 of the HTML of each configured path and of the same-origin JavaScript and CSS it
 * loads. Volatile parts are removed before hashing (nonces, CSRF tokens, Cloudflare email obfuscation and beacon).
 */
@Singleton
public class ContentCheck extends WebsiteCheck {

    static final int MAX_ASSETS_PER_PAGE = 50;

    private final Endpoints endpoints;

    @Inject
    public ContentCheck(Endpoints endpoints) {
        this.endpoints = endpoints;
    }

    @Override
    public String id() {
        return "web.content";
    }

    @Override
    public Kind kind() {
        return Kind.DETECT;
    }

    @Override
    public String defaultSchedule() {
        return "*/30 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.CRITICAL;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        ObjectNode pages = JsonNodeFactory.instance.objectNode();
        for (String path : site.paths()) {
            var page = PageFetcher.fetch(ctx.http(), endpoints, site.domain(), path);
            ObjectNode node = pages.putObject(path);
            node.put("status", page.status());
            node.put("html", Hashing.sha256(normalizedHtml(page.document())));
            ObjectNode assets = node.putObject("assets");
            for (String url : sameOriginAssets(page.document(), site.domain())) {
                assets.put(pathOf(url), hashAsset(ctx.http(), url));
            }
        }
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        snapshot.set("pages", pages);
        return CheckOutcome.snapshot(snapshot);
    }

    /** HTML with per-request values removed, so that only real changes alter the hash. */
    static String normalizedHtml(Document original) {
        Document doc = original.clone();
        doc.select("[nonce]").removeAttr("nonce");
        doc.select("input[name~=(?i)(csrf|xsrf|_token|authenticity_token|__requestverificationtoken)]").removeAttr("value");
        doc.select("meta[name~=(?i)(csrf-token|csrf-param)]").removeAttr("content");
        doc.select("[data-cfemail]").removeAttr("data-cfemail");
        doc.select("script[src*=/cdn-cgi/], script[data-cf-beacon]").remove();
        doc.select("a[href*=/cdn-cgi/l/email-protection]").removeAttr("href");
        return doc.outerHtml();
    }

    private Set<String> sameOriginAssets(Document doc, String domain) {
        Set<String> urls = new LinkedHashSet<>();
        for (Element e : doc.select("script[src], link[rel~=(?i)stylesheet][href], link[rel~=(?i)modulepreload][href]")) {
            String url = e.hasAttr("src") ? e.absUrl("src") : e.absUrl("href");
            if (!url.isEmpty() && url.startsWith("https://")
                    && PageFetcher.isFirstParty(PageFetcher.host(url), domain, endpoints) && !url.contains("/cdn-cgi/")) {
                urls.add(url);
            }
            if (urls.size() == MAX_ASSETS_PER_PAGE) {
                break;
            }
        }
        return urls;
    }

    /** A missing asset (e.g. 404) is part of the snapshot, a temporary failure aborts the run. */
    private static String hashAsset(HttpFetcher http, String url) throws IOException, InterruptedException {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return "invalid-url";
        }
        HttpFetcher.Response response = http.get(uri);
        PageFetcher.requireNoTemporaryFailure(response);
        return response.ok() ? Hashing.sha256(response.body()) : "http-" + response.status();
    }

    private static String pathOf(String url) {
        URI uri = URI.create(url);
        return uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
    }
}
