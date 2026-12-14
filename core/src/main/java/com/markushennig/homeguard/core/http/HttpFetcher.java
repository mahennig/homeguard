package com.markushennig.homeguard.core.http;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jboss.logging.Logger;

/**
 * HTTP client for checks and channels: connect and request timeouts, retry with exponential backoff on network errors
 * and on 429/502/503/504, honours {@code Retry-After}, and keeps a minimum interval between requests per host (rate
 * limits of crt.sh, HIBP, GitHub). Log lines contain host and status only, never query strings or bodies.
 */
public class HttpFetcher {

    private static final Logger LOG = Logger.getLogger(HttpFetcher.class);
    private static final Set<Integer> RETRYABLE = Set.of(429, 502, 503, 504);
    public static final String USER_AGENT = "homeguard/0.1 (self-hosted security monitor)";

    /** Abstraction over {@link Thread#sleep} so tests do not wait. */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    public record Request(String method, URI uri, Map<String, String> headers, String body, boolean followRedirects,
            Duration timeout) {

        public static Request get(URI uri) {
            return new Request("GET", uri, Map.of(), null, true, null);
        }

        public Request header(String name, String value) {
            var copy = new LinkedHashMap<>(headers);
            copy.put(name, value);
            return new Request(method, uri, copy, body, followRedirects, timeout);
        }

        public Request noRedirects() {
            return new Request(method, uri, headers, body, false, timeout);
        }

        public Request withBody(String newMethod, String json) {
            return new Request(newMethod, uri, headers, json, followRedirects, timeout);
        }

        public Request withTimeout(Duration newTimeout) {
            return new Request(method, uri, headers, body, followRedirects, newTimeout);
        }
    }

    public record Response(int status, HttpHeaders headers, String body, URI uri) {

        public Optional<String> header(String name) {
            return headers.firstValue(name);
        }

        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    /** Thrown when all attempts failed. The message names host and cause, never credentials. */
    public static class FetchException extends IOException {
        public FetchException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final HttpClient following;
    private final HttpClient notFollowing;
    private final int maxAttempts;
    private final Duration initialBackoff;
    private final Duration maxBackoff;
    private final Duration requestTimeout;
    private final Map<String, Duration> hostIntervals;
    private final Sleeper sleeper;
    private final Clock clock;
    private final Map<String, Instant> nextAllowed = new HashMap<>();

    private HttpFetcher(Builder b) {
        this.following = client(b).followRedirects(HttpClient.Redirect.NORMAL).build();
        this.notFollowing = client(b).followRedirects(HttpClient.Redirect.NEVER).build();
        this.maxAttempts = b.maxAttempts;
        this.initialBackoff = b.initialBackoff;
        this.maxBackoff = b.maxBackoff;
        this.requestTimeout = b.requestTimeout;
        this.hostIntervals = Map.copyOf(b.hostIntervals);
        this.sleeper = b.sleeper;
        this.clock = b.clock;
    }

    private static HttpClient.Builder client(Builder b) {
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(b.connectTimeout);
        if (b.sslContext != null) {
            builder.sslContext(b.sslContext);
        }
        return builder;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Response get(URI uri) throws IOException, InterruptedException {
        return send(Request.get(uri));
    }

    public Response send(Request request) throws IOException, InterruptedException {
        String host = request.uri().getHost();
        IOException lastError = null;
        Response last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            awaitRateLimit(host);
            try {
                last = execute(request);
                if (!RETRYABLE.contains(last.status()) || attempt == maxAttempts) {
                    return last;
                }
                Duration wait = retryAfter(last).orElse(backoff(attempt));
                LOG.debugf("HTTP %d from %s, retry %d/%d in %s", last.status(), host, attempt, maxAttempts - 1, wait);
                sleeper.sleep(wait);
            } catch (IOException e) {
                lastError = e;
                if (attempt == maxAttempts) {
                    break;
                }
                Duration wait = backoff(attempt);
                LOG.debugf("%s from %s, retry %d/%d in %s", e.getClass().getSimpleName(), host, attempt,
                        maxAttempts - 1, wait);
                sleeper.sleep(wait);
            }
        }
        if (last != null) {
            return last;
        }
        throw new FetchException(request.method() + " " + host + " failed after " + maxAttempts + " attempts: "
                + describe(lastError), lastError);
    }

    private Response execute(Request request) throws IOException, InterruptedException {
        HttpRequest.BodyPublisher publisher = request.body() == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(request.body());
        HttpRequest.Builder builder = HttpRequest.newBuilder(request.uri())
                .timeout(request.timeout() != null ? request.timeout() : requestTimeout)
                .header("User-Agent", USER_AGENT)
                .method(request.method(), publisher);
        request.headers().forEach(builder::header);
        HttpClient client = request.followRedirects() ? following : notFollowing;
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new Response(response.statusCode(), response.headers(), response.body(), response.uri());
    }

    private void awaitRateLimit(String host) throws InterruptedException {
        Duration interval = hostIntervals.get(host);
        if (interval == null) {
            return;
        }
        Duration wait;
        synchronized (nextAllowed) {
            Instant now = clock.instant();
            Instant allowed = nextAllowed.getOrDefault(host, now);
            Instant slot = allowed.isAfter(now) ? allowed : now;
            nextAllowed.put(host, slot.plus(interval));
            wait = Duration.between(now, slot);
        }
        if (!wait.isZero() && !wait.isNegative()) {
            sleeper.sleep(wait);
        }
    }

    Duration backoff(int attempt) {
        long millis = initialBackoff.toMillis() * (1L << Math.min(attempt - 1, 16));
        return Duration.ofMillis(Math.min(millis, maxBackoff.toMillis()));
    }

    private Optional<Duration> retryAfter(Response response) {
        return response.header("Retry-After").flatMap(value -> {
            try {
                long seconds = Long.parseLong(value.trim());
                return Optional.of(Duration.ofSeconds(Math.min(Math.max(seconds, 0), maxBackoff.toSeconds())));
            } catch (NumberFormatException e) {
                return Optional.empty(); // HTTP-date form: fall back to the regular backoff
            }
        });
    }

    private static String describe(IOException e) {
        if (e == null) {
            return "unknown error";
        }
        // java.net.http exception messages do not contain the URI; keep only class and message
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")");
    }

    public static final class Builder {
        private Duration connectTimeout = Duration.ofSeconds(10);
        private Duration requestTimeout = Duration.ofSeconds(30);
        private int maxAttempts = 3;
        private Duration initialBackoff = Duration.ofSeconds(2);
        private Duration maxBackoff = Duration.ofSeconds(60);
        private final Map<String, Duration> hostIntervals = new HashMap<>();
        private Sleeper sleeper = d -> Thread.sleep(d.toMillis());
        private Clock clock = Clock.systemUTC();
        private javax.net.ssl.SSLContext sslContext;

        public Builder connectTimeout(Duration v) {
            connectTimeout = v;
            return this;
        }

        public Builder requestTimeout(Duration v) {
            requestTimeout = v;
            return this;
        }

        public Builder maxAttempts(int v) {
            maxAttempts = v;
            return this;
        }

        public Builder initialBackoff(Duration v) {
            initialBackoff = v;
            return this;
        }

        public Builder maxBackoff(Duration v) {
            maxBackoff = v;
            return this;
        }

        /** Minimum interval between two requests to the given host. */
        public Builder rateLimit(String host, Duration minInterval) {
            hostIntervals.put(host, minInterval);
            return this;
        }

        public Builder sleeper(Sleeper v) {
            sleeper = v;
            return this;
        }

        /** Only for tests against local mock servers; production uses the JDK trust store. */
        public Builder sslContext(javax.net.ssl.SSLContext v) {
            sslContext = v;
            return this;
        }

        public Builder clock(Clock v) {
            clock = v;
            return this;
        }

        public HttpFetcher build() {
            return new HttpFetcher(this);
        }
    }
}
