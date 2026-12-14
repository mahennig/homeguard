package com.markushennig.homeguard.plugins.website;

import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.List;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * TLS handshakes against a website, read-only: it only connects and reads the certificate chain, it sends no data.
 * {@link #inspect} accepts any certificate so that expiry can be read even from an invalid chain;
 * {@link #validate} uses the trust store and checks the hostname, as a browser would.
 */
@Singleton
public class TlsProbe {

    static final int TIMEOUT_MS = 10_000;

    /** Leaf first. */
    public record Inspection(List<X509Certificate> chain, String protocol, String cipherSuite) {
        public X509Certificate leaf() {
            return chain.get(0);
        }
    }

    public record Validation(boolean valid, String protocol, String error) {
    }

    private final X509TrustManager trustManager;

    public TlsProbe() {
        this(systemTrustManager());
    }

    public TlsProbe(X509TrustManager trustManager) {
        this.trustManager = trustManager;
    }

    public Inspection inspect(String host, int port, String serverName) throws IOException, GeneralSecurityException {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[] {new AcceptAll()}, null);
        try (SSLSocket socket = connect(context, host, port, serverName, false)) {
            socket.startHandshake();
            var session = socket.getSession();
            Certificate[] peer = session.getPeerCertificates();
            List<X509Certificate> chain = Arrays.stream(peer).map(X509Certificate.class::cast).toList();
            return new Inspection(chain, session.getProtocol(), session.getCipherSuite());
        }
    }

    public Validation validate(String host, int port, String serverName) throws IOException, GeneralSecurityException {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[] {trustManager}, null);
        try (SSLSocket socket = connect(context, host, port, serverName, true)) {
            socket.startHandshake();
            return new Validation(true, socket.getSession().getProtocol(), null);
        } catch (SSLException e) {
            return new Validation(false, null, rootMessage(e));
        }
    }

    private static SSLSocket connect(SSLContext context, String host, int port, String serverName,
            boolean verifyHostname) throws IOException {
        var plain = new java.net.Socket();
        plain.connect(new InetSocketAddress(host, port), TIMEOUT_MS);
        plain.setSoTimeout(TIMEOUT_MS);
        SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket(plain, serverName, port, true);
        SSLParameters params = socket.getSSLParameters();
        params.setServerNames(List.of(new SNIHostName(serverName)));
        if (verifyHostname) {
            params.setEndpointIdentificationAlgorithm("HTTPS");
        }
        socket.setSSLParameters(params);
        return socket;
    }

    private static String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }

    static X509TrustManager systemTrustManager() {
        try {
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init((KeyStore) null);
            return Arrays.stream(factory.getTrustManagers()).filter(X509TrustManager.class::isInstance)
                    .map(X509TrustManager.class::cast).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no X509 trust manager"));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Used only for {@link #inspect}: reading a certificate must work even if it is invalid. */
    private static final class AcceptAll implements X509TrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) {
            // not used: this side is the client
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) {
            // accept: inspection only, no data is exchanged
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
