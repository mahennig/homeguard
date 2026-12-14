package com.markushennig.homeguard.plugins.website;

import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.xbill.DNS.Cache;
import org.xbill.DNS.Lookup;
import org.xbill.DNS.Name;
import org.xbill.DNS.Record;
import org.xbill.DNS.SimpleResolver;
import org.xbill.DNS.TXTRecord;
import org.xbill.DNS.TextParseException;
import org.xbill.DNS.Type;

/** {@link DnsLookup} with dnsjava: no cache, 5 s timeout, up to 3 attempts with backoff on TRY_AGAIN. */
@Singleton
public class DnsJavaLookup implements DnsLookup {

    private static final int ATTEMPTS = 3;

    @Override
    public List<String> query(String name, String type, String resolverIp) throws IOException {
        int typeCode = Type.value(type);
        if (typeCode < 0) {
            throw new IllegalArgumentException("unknown record type " + type);
        }
        Name absolute;
        try {
            absolute = Name.fromString(name.endsWith(".") ? name : name + ".");
        } catch (TextParseException e) {
            throw new IOException("invalid name " + name, e);
        }
        SimpleResolver resolver = new SimpleResolver(resolverIp);
        resolver.setTimeout(Duration.ofSeconds(5));
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            Lookup lookup = new Lookup(absolute, typeCode);
            lookup.setResolver(resolver);
            lookup.setCache(new Cache());
            Record[] records = lookup.run();
            switch (lookup.getResult()) {
                case Lookup.SUCCESSFUL -> {
                    return text(records, typeCode);
                }
                case Lookup.HOST_NOT_FOUND, Lookup.TYPE_NOT_FOUND -> {
                    return List.of();
                }
                default -> backoff(attempt);
            }
        }
        throw new IOException("resolver " + resolverIp + " gave no answer for " + name + " " + type);
    }

    private static List<String> text(Record[] records, int typeCode) {
        List<String> out = new ArrayList<>();
        if (records == null) {
            return out;
        }
        for (Record r : records) {
            if (r.getType() != typeCode) {
                continue; // e.g. CNAME in an A answer
            }
            if (r instanceof TXTRecord txt) {
                out.add(String.join("", txt.getStrings()));
            } else {
                out.add(r.rdataToString().toLowerCase(java.util.Locale.ROOT));
            }
        }
        return out;
    }

    private static void backoff(int attempt) throws IOException {
        if (attempt == ATTEMPTS) {
            return;
        }
        try {
            Thread.sleep(500L * (1L << (attempt - 1)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }
}
