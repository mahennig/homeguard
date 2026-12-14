package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

final class WebsiteTestSupport {

    private WebsiteTestSupport() {
    }

    static Inventory.Website site(String domain, String hosting, String proxy, List<String> paths) {
        return new Inventory.Website(domain, true, hosting, proxy, null, null, null, null, paths, Map.of());
    }

    static Asset asset(Inventory.Website site) {
        return new Asset("website:" + site.domain(), Area.WEBSITE, "website", site.domain(), Map.of(), site);
    }

    static Asset asset(String domain) {
        return asset(site(domain, "other", "none", List.of("/")));
    }

    static HttpFetcher http() {
        return HttpFetcher.builder().sslContext(trustAll()).maxAttempts(1).requestTimeout(Duration.ofSeconds(5))
                .sleeper(d -> { }).build();
    }

    static SSLContext trustAll() {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] {new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, null);
            return context;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
