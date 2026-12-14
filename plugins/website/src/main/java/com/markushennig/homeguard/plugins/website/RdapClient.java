package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.http.HttpFetcher;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads registration data via RDAP (rdap.org redirects to the registry's RDAP service). */
@Singleton
public class RdapClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Registration(Optional<Instant> expiration, List<String> status, List<String> nameservers) {
    }

    /** Thrown when the TLD has no RDAP service or the domain is unknown to it. */
    public static class NotAvailableException extends IOException {
        public NotAvailableException(String message) {
            super(message);
        }
    }

    private final Sources sources;

    @Inject
    public RdapClient(Sources sources) {
        this.sources = sources;
    }

    public Registration lookup(HttpFetcher http, String registrableDomain) throws IOException, InterruptedException {
        URI uri = URI.create(sources.rdap() + "/domain/" + registrableDomain);
        HttpFetcher.Response response = http.send(HttpFetcher.Request.get(uri)
                .header("Accept", "application/rdap+json, application/json"));
        if (response.status() == 404) {
            throw new NotAvailableException("no RDAP data for " + registrableDomain + " (TLD without RDAP service?)");
        }
        if (!response.ok()) {
            throw new IOException("RDAP answered HTTP " + response.status() + " for " + registrableDomain);
        }
        JsonNode root = JSON.readTree(response.body());

        Optional<Instant> expiration = Optional.empty();
        for (JsonNode event : root.path("events")) {
            if ("expiration".equalsIgnoreCase(event.path("eventAction").asString())) {
                expiration = Optional.of(Instant.parse(event.path("eventDate").asString()));
            }
        }
        var status = new TreeSet<String>();
        root.path("status").forEach(s -> status.add(s.asString().toLowerCase(Locale.ROOT)));
        var nameservers = new TreeSet<String>();
        root.path("nameservers").forEach(ns -> nameservers.add(Domains.stripDot(ns.path("ldhName").asString())));
        nameservers.remove("");
        return new Registration(expiration, List.copyOf(status), List.copyOf(nameservers));
    }
}
