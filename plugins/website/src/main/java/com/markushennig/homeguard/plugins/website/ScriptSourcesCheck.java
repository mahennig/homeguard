package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.DiffMode;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.Locale;
import java.util.TreeSet;
import org.jsoup.nodes.Element;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code web.script-sources}: third-party hosts of all {@code <script src>} and {@code <iframe src>} on the configured
 * paths. A new host raises a finding; removed hosts are accepted silently (additions only).
 */
@Singleton
public class ScriptSourcesCheck extends WebsiteCheck {

    private final Endpoints endpoints;

    @Inject
    public ScriptSourcesCheck(Endpoints endpoints) {
        this.endpoints = endpoints;
    }

    @Override
    public String id() {
        return "web.script-sources";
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
    public DiffMode diffMode() {
        return DiffMode.ADDITIONS_ONLY;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        var site = website(asset);
        var scripts = new TreeSet<String>();
        var iframes = new TreeSet<String>();
        for (String path : site.paths()) {
            var page = PageFetcher.fetch(ctx.http(), endpoints, site.domain(), path);
            if (page.status() >= 400) {
                // an error page has no scripts: accepting that as baseline would report all known hosts as new later
                throw new IOException(path + " answered HTTP " + page.status() + ", no snapshot taken");
            }
            for (Element e : page.document().select("script[src]")) {
                thirdParty(e.absUrl("src"), site.domain(), scripts);
            }
            for (Element e : page.document().select("iframe[src], frame[src]")) {
                thirdParty(e.absUrl("src"), site.domain(), iframes);
            }
        }
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        scripts.forEach(snapshot.putArray("scripts")::add);
        iframes.forEach(snapshot.putArray("iframes")::add);
        return CheckOutcome.snapshot(snapshot);
    }

    private void thirdParty(String url, String domain, TreeSet<String> into) {
        String host = PageFetcher.host(url);
        if (host != null && !PageFetcher.isFirstParty(host, domain, endpoints)) {
            into.add(host.toLowerCase(Locale.ROOT));
        }
    }
}
