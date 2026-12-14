package com.markushennig.homeguard.plugins.website;

import jakarta.inject.Singleton;
import java.net.URI;

/**
 * Where a website is reached. In production: {@code https://<domain>} and {@code http://<domain>} on the standard
 * ports. Tests point it to a local mock server.
 */
@Singleton
public class Endpoints {

    private final String hostOverride;
    private final int httpPort;
    private final int httpsPort;

    public Endpoints() {
        this(null, 80, 443);
    }

    private Endpoints(String hostOverride, int httpPort, int httpsPort) {
        this.hostOverride = hostOverride;
        this.httpPort = httpPort;
        this.httpsPort = httpsPort;
    }

    /** All domains resolve to {@code host} with the given ports. For tests only. */
    public static Endpoints local(String host, int httpPort, int httpsPort) {
        return new Endpoints(host, httpPort, httpsPort);
    }

    public String host(String domain) {
        return hostOverride == null ? domain : hostOverride;
    }

    public int httpsPort() {
        return httpsPort;
    }

    public URI https(String domain, String path) {
        return URI.create("https://" + host(domain) + (httpsPort == 443 ? "" : ":" + httpsPort) + path);
    }

    public URI http(String domain, String path) {
        return URI.create("http://" + host(domain) + (httpPort == 80 ? "" : ":" + httpPort) + path);
    }

    /** True if {@code uri} points to the given domain (or its test override) over HTTPS. */
    public boolean isHttpsOf(URI uri, String domain) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            return false;
        }
        String host = uri.getHost().toLowerCase(java.util.Locale.ROOT);
        String expected = host(domain).toLowerCase(java.util.Locale.ROOT);
        return host.equals(expected) || host.equals("www." + expected) || ("www." + host).equals(expected);
    }
}
