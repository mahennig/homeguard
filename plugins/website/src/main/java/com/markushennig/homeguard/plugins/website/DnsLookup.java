package com.markushennig.homeguard.plugins.website;

import java.io.IOException;
import java.util.List;

/** DNS queries through a given resolver. */
public interface DnsLookup {

    List<String> DEFAULT_RESOLVERS = List.of("1.1.1.1", "9.9.9.9");

    /**
     * @param type     record type, e.g. {@code A}, {@code TXT}
     * @param resolver IP address of the resolver
     * @return record data as text, empty if the name or type does not exist; TXT strings are concatenated
     * @throws IOException if the resolver gives no usable answer
     */
    List<String> query(String name, String type, String resolver) throws IOException;

    /**
     * Union of the answers of all resolvers; a failing resolver is ignored as long as another one answers.
     *
     * @throws IOException if no resolver answers
     */
    default List<String> queryAll(String name, String type, List<String> resolvers) throws IOException {
        var result = new java.util.TreeSet<String>();
        IOException last = null;
        int answered = 0;
        for (String resolver : resolvers) {
            try {
                result.addAll(query(name, type, resolver));
                answered++;
            } catch (IOException e) {
                last = e;
            }
        }
        if (answered == 0) {
            throw last != null ? last : new IOException("no resolver configured");
        }
        return List.copyOf(result);
    }
}
