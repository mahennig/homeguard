package com.markushennig.homeguard.plugins.fritzbox;

import com.markushennig.homeguard.core.http.HttpFetcher;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal TR-064 client (SOAP over HTTP with digest authentication) for a FRITZ!Box. Only read actions are used;
 * the password is resolved by the caller and never logged.
 */
public class Tr064Client {

    public static final int DEFAULT_PORT = 49000;
    private static final Pattern PARAM = Pattern.compile("(\\w+)=(?:\"([^\"]*)\"|([^,\\s]+))");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final HttpFetcher http;
    private final URI base;
    private final String user;
    private final String password;

    /** @param host {@code fritz.box} or {@code host:port}; port 49000 if none is given */
    public Tr064Client(HttpFetcher http, String host, String user, String password) {
        this.http = http;
        this.base = URI.create("http://" + (host.contains(":") ? host : host + ":" + DEFAULT_PORT));
        this.user = user;
        this.password = password;
    }

    /**
     * Calls a SOAP action without arguments.
     *
     * @return the response's output arguments, e.g. {@code NewExternalIPAddress}
     */
    public Map<String, String> call(String controlPath, String serviceType, String action)
            throws IOException, InterruptedException {
        String body = """
                <?xml version="1.0" encoding="utf-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" \
                s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                <s:Body><u:%s xmlns:u="%s"/></s:Body></s:Envelope>""".formatted(action, serviceType);
        HttpFetcher.Request request = HttpFetcher.Request.get(base.resolve(controlPath)).noRedirects()
                .header("Content-Type", "text/xml; charset=\"utf-8\"")
                .header("SOAPAction", serviceType + "#" + action)
                .withBody("POST", body);

        HttpFetcher.Response response = http.send(request);
        if (response.status() == 401) {
            String challenge = response.header("WWW-Authenticate")
                    .orElseThrow(() -> new IOException("TR-064: 401 without digest challenge"));
            response = http.send(request.header("Authorization", authorization(challenge, "POST", controlPath)));
        }
        if (response.status() == 401) {
            throw new IOException("TR-064: authentication failed for user " + user);
        }
        if (!response.ok()) {
            throw new IOException("TR-064 " + action + " answered HTTP " + response.status());
        }
        return outputArguments(response.body());
    }

    String authorization(String challenge, String method, String uri) {
        Map<String, String> params = new HashMap<>();
        Matcher m = PARAM.matcher(challenge.replaceFirst("(?i)^\\s*Digest\\s+", ""));
        while (m.find()) {
            params.put(m.group(1).toLowerCase(java.util.Locale.ROOT), m.group(2) != null ? m.group(2) : m.group(3));
        }
        String realm = params.getOrDefault("realm", "");
        String nonce = params.getOrDefault("nonce", "");
        String qop = params.containsKey("qop") ? "auth" : null;
        String nc = "00000001";
        byte[] random = new byte[8];
        RANDOM.nextBytes(random);
        String cnonce = HexFormat.of().formatHex(random);

        String ha1 = md5(user + ":" + realm + ":" + password);
        String ha2 = md5(method + ":" + uri);
        String response = qop == null
                ? md5(ha1 + ":" + nonce + ":" + ha2)
                : md5(ha1 + ":" + nonce + ":" + nc + ":" + cnonce + ":" + qop + ":" + ha2);

        StringBuilder header = new StringBuilder("Digest username=\"").append(user)
                .append("\", realm=\"").append(realm)
                .append("\", nonce=\"").append(nonce)
                .append("\", uri=\"").append(uri)
                .append("\", response=\"").append(response).append('"');
        if (qop != null) {
            header.append(", qop=").append(qop).append(", nc=").append(nc).append(", cnonce=\"").append(cnonce).append('"');
        }
        if (params.containsKey("opaque")) {
            header.append(", opaque=\"").append(params.get("opaque")).append('"');
        }
        return header.append(", algorithm=MD5").toString();
    }

    static Map<String, String> outputArguments(String xml) {
        Map<String, String> out = new HashMap<>();
        Matcher m = Pattern.compile("<(New\\w+)>([^<]*)</\\1>").matcher(xml == null ? "" : xml);
        while (m.find()) {
            out.put(m.group(1), m.group(2).trim());
        }
        return out;
    }

    static String md5(String text) {
        try {
            // MD5 is mandated by HTTP digest authentication (RFC 7616 legacy), not used for integrity
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "TR-064 " + base.getHost();
    }
}
