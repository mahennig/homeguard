package com.markushennig.homeguard.plugins.website;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** In-memory DNS per resolver; a resolver in {@link #down} fails. */
final class FakeDns implements DnsLookup {

    final Map<String, List<String>> records = new HashMap<>();
    final Map<String, List<String>> perResolver = new HashMap<>();
    final Set<String> down = new HashSet<>();

    FakeDns add(String name, String type, String... values) {
        records.put(name + "|" + type, List.of(values));
        return this;
    }

    FakeDns addOnly(String resolver, String name, String type, String... values) {
        perResolver.put(resolver + "|" + name + "|" + type, List.of(values));
        return this;
    }

    @Override
    public List<String> query(String name, String type, String resolver) throws IOException {
        if (down.contains(resolver)) {
            throw new IOException("resolver " + resolver + " down");
        }
        List<String> specific = perResolver.get(resolver + "|" + name + "|" + type);
        if (specific != null) {
            return specific;
        }
        return records.getOrDefault(name + "|" + type, List.of());
    }
}
